package ua.com.fielden.platform.eql.retrieval.exceptions;

import ua.com.fielden.platform.eql.retrieval.QueryTimeLimit;

/// Indicates that a query was not executed, or was cancelled, because the time allowed by [QueryTimeLimit] had run out.
///
public class QueryTimeLimitExceededException extends EntityRetrievalException {

    public QueryTimeLimitExceededException(final String msg) {
        super(msg);
    }

    public QueryTimeLimitExceededException(final String msg, final Throwable cause) {
        super(msg, cause);
    }

}
