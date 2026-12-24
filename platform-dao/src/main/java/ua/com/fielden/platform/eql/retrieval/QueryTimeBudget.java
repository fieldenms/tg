package ua.com.fielden.platform.eql.retrieval;

import org.hibernate.query.Query;
import ua.com.fielden.platform.eql.retrieval.exceptions.QueryTimeBudgetExceededException;

import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.time.Duration;
import java.util.function.Function;
import java.util.function.Supplier;

import static com.google.common.base.Throwables.getCausalChain;
import static java.util.concurrent.TimeUnit.SECONDS;

/// A budget for the time that the EQL queries of a block of code may take, so that slow queries do not hold a database connection for longer than the caller is prepared to wait.
///
/// All queries of the block share the budget, including those that retrieve sub-entities.
/// Each query is executed with the time that remains as its JDBC statement time-out, upon which the database cancels the query.
/// A query that is cancelled, or is about to be executed with no time left, fails with [QueryTimeBudgetExceededException].
/// The time of queries that are executed outside such blocks is not limited.
///
/// JDBC time-outs are in whole seconds, so the remaining time is rounded up, and a block may take up to a second longer than its budget.
/// A JDBC driver times a query until its first results arrive.
/// With PostgreSQL, these are all rows of a list, and the first batch of a stream.
/// With SQL Server, whose responses are buffered adaptively by default, this is the first packet of the response.
/// Hence, a count, or another query that yields a single row of aggregates, is timed to its end, as the database computes the row before it responds.
/// The budget does not cover the time spent outside of the execution of queries, e.g., waiting for a database connection, which is limited by the connection pool.
///
public final class QueryTimeBudget {

    public static final String ERR_TIME_BUDGET_EXCEEDED = "The time budget for executing queries has been exceeded.";

    /// The state of a statement cancelled upon a time-out in PostgreSQL, whose driver does not use [SQLTimeoutException].
    ///
    private static final String SQL_STATE_QUERY_CANCELED = "57014";

    /// The value of [System#nanoTime()] at which the time of the current block runs out.
    ///
    private static final ScopedValue<Long> DEADLINE = ScopedValue.newInstance();

    private QueryTimeBudget() {}

    /// Executes `op`, whose queries together may take as much time as `budget`.
    /// If called within another block with a budget, the earlier of the two deadlines applies.
    ///
    /// The budget is bound to the current thread, so `op` should not execute queries in other threads.
    ///
    public static <R> R callWithin(final Duration budget, final Supplier<R> op) {
        final long now = System.nanoTime();
        final long remaining = DEADLINE.isBound() ? Math.min(budget.toNanos(), DEADLINE.get() - now) : budget.toNanos();
        return ScopedValue.where(DEADLINE, now + remaining).call(op::get);
    }

    /// Executes `query` with `execution`, subject to the budget of the current block, if there is one.
    ///
    static <Q extends Query<?>, R> R execute(final Q query, final Function<Q, R> execution) {
        if (!DEADLINE.isBound()) {
            return execution.apply(query);
        }
        final long remaining = DEADLINE.get() - System.nanoTime();
        // Time-out 0 would mean that there is no limit.
        if (remaining <= 0) {
            throw new QueryTimeBudgetExceededException(ERR_TIME_BUDGET_EXCEEDED);
        }
        query.setTimeout((int) Math.ceilDiv(remaining, SECONDS.toNanos(1)));
        try {
            return execution.apply(query);
        } catch (final RuntimeException ex) {
            throw isCausedByTimeout(ex) ? new QueryTimeBudgetExceededException(ERR_TIME_BUDGET_EXCEEDED, ex) : ex;
        }
    }

    private static boolean isCausedByTimeout(final Throwable ex) {
        return getCausalChain(ex).stream()
                .anyMatch(cause -> cause instanceof SQLTimeoutException || cause instanceof SQLException sqlEx && SQL_STATE_QUERY_CANCELED.equals(sqlEx.getSQLState()));
    }

}
