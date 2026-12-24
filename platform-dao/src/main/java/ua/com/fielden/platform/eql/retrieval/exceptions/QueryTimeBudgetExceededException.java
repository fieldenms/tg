package ua.com.fielden.platform.eql.retrieval.exceptions;

import ua.com.fielden.platform.eql.retrieval.QueryTimeBudget;

/// Indicates that a query was not executed, or was cancelled, because the time allowed by [QueryTimeBudget] had run out.
///
public class QueryTimeBudgetExceededException extends EntityRetrievalException {

    public QueryTimeBudgetExceededException(final String msg) {
        super(msg);
    }

    public QueryTimeBudgetExceededException(final String msg, final Throwable cause) {
        super(msg, cause);
    }

}
