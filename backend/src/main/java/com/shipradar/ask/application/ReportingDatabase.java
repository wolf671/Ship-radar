package com.shipradar.ask.application;

import com.shipradar.ask.domain.SqlGuard.SafeQuery;
import com.shipradar.common.domain.DataOrigin;
import java.util.List;

/** The reporting views, seen by a database user that can read nothing else. */
public interface ReportingDatabase {

    int MAX_ROWS = 500;

    record Result(List<String> columns, List<List<Object>> rows, List<DataOrigin> origins) {
    }

    /** The query failed. The message is for people. */
    class QueryFailedException extends RuntimeException {

        private final boolean temporary;

        /** @param temporary whether the database is the problem, and not the query */
        public QueryFailedException(String message, boolean temporary) {
            super(message);
            this.temporary = temporary;
        }

        public boolean temporary() {
            return temporary;
        }
    }

    /** The views with their columns, one per line, as an LLM gets them. */
    String describe() throws QueryFailedException;

    /** At most {@link #MAX_ROWS} rows. */
    Result run(SafeQuery query) throws QueryFailedException;
}
