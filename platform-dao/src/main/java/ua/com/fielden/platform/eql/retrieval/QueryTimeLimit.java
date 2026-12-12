package ua.com.fielden.platform.eql.retrieval;

import org.hibernate.query.Query;
import ua.com.fielden.platform.eql.retrieval.exceptions.QueryTimeLimitExceededException;

import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.time.Duration;
import java.util.function.Function;
import java.util.function.Supplier;

import static com.google.common.base.Throwables.getCausalChain;
import static java.util.concurrent.TimeUnit.SECONDS;

/// Limits the time for the EQL queries that are executed within a block of code, so that a slow query does not hold a database connection for longer than the caller is prepared to wait.
///
/// The limit applies to all queries of the block together, including those that retrieve sub-entities.
/// Each query is executed with the time that remains as its JDBC statement time-out, upon which the database cancels the query.
/// A query that is cancelled, or is about to be executed with no time left, fails with [QueryTimeLimitExceededException].
/// Queries that are executed outside such blocks are not limited.
///
/// JDBC time-outs are in whole seconds, so the remaining time is rounded up, and a block may take up to a second longer than its limit.
/// The limit does not cover the time spent outside of the execution of queries, e.g., waiting for a database connection, which is limited by the connection pool.
///
public final class QueryTimeLimit {

    public static final String ERR_TIME_LIMIT_EXCEEDED = "The time limit for executing queries has been exceeded.";

    /// The state of a statement cancelled upon a time-out in PostgreSQL, whose driver does not use [SQLTimeoutException].
    ///
    private static final String SQL_STATE_QUERY_CANCELED = "57014";

    /// The value of [System#nanoTime()] at which the time of the current block runs out.
    ///
    private static final ScopedValue<Long> DEADLINE = ScopedValue.newInstance();

    private QueryTimeLimit() {}

    /// Executes `op`, limiting the time for all of its queries by `limit`.
    /// If called within another limited block, the earlier of the two deadlines applies.
    ///
    /// The limit is bound to the current thread, so `op` should not execute queries in other threads.
    ///
    public static <R> R callWithin(final Duration limit, final Supplier<R> op) {
        final long now = System.nanoTime();
        final long remaining = DEADLINE.isBound() ? Math.min(limit.toNanos(), DEADLINE.get() - now) : limit.toNanos();
        return ScopedValue.where(DEADLINE, now + remaining).call(op::get);
    }

    /// Executes `query` with `execution`, subject to the limit of the current block, if there is one.
    ///
    static <Q extends Query<?>, R> R execute(final Q query, final Function<Q, R> execution) {
        if (!DEADLINE.isBound()) {
            return execution.apply(query);
        }
        final long remaining = DEADLINE.get() - System.nanoTime();
        // Time-out 0 would mean that there is no limit.
        if (remaining <= 0) {
            throw new QueryTimeLimitExceededException(ERR_TIME_LIMIT_EXCEEDED);
        }
        query.setTimeout((int) Math.ceilDiv(remaining, SECONDS.toNanos(1)));
        try {
            return execution.apply(query);
        } catch (final RuntimeException ex) {
            throw isCausedByTimeout(ex) ? new QueryTimeLimitExceededException(ERR_TIME_LIMIT_EXCEEDED, ex) : ex;
        }
    }

    private static boolean isCausedByTimeout(final Throwable ex) {
        return getCausalChain(ex).stream()
                .anyMatch(cause -> cause instanceof SQLTimeoutException || cause instanceof SQLException sqlEx && SQL_STATE_QUERY_CANCELED.equals(sqlEx.getSQLState()));
    }

}
