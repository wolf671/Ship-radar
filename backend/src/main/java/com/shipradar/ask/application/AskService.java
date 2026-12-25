package com.shipradar.ask.application;

import com.shipradar.ask.api.AskAnswer;
import com.shipradar.ask.application.AskLog.Entry;
import com.shipradar.ask.application.ReportingDatabase.QueryFailedException;
import com.shipradar.ask.application.ReportingDatabase.Result;
import com.shipradar.ask.domain.SqlGuard;
import com.shipradar.ask.domain.SqlGuard.RejectedSqlException;
import com.shipradar.ask.domain.SqlGuard.SafeQuery;
import com.shipradar.language.application.LanguageModel;
import com.shipradar.language.application.LanguageModel.SqlDraft;
import com.shipradar.risk.application.MlScorer.MlUnavailableException;
import java.util.Locale;
import org.springframework.stereotype.Service;

/** Question, generated SQL, check, run. Every way out is logged. */
@Service
public class AskService {

    /** The message is for the user. */
    public static class NoAnswerException extends RuntimeException {

        private final boolean temporary;

        public NoAnswerException(String message, boolean temporary) {
            super(message);
            this.temporary = temporary;
        }

        /** Whether the same question may work later. */
        public boolean temporary() {
            return temporary;
        }
    }

    private final LanguageModel ml;
    private final ReportingDatabase database;
    private final AskLog log;

    AskService(LanguageModel ml, ReportingDatabase database, AskLog log) {
        this.ml = ml;
        this.database = database;
        this.log = log;
    }

    public AskAnswer ask(String text) {
        // PostgreSQL cannot store some control characters
        String question = text.replaceAll("[\\p{C}\\s]+", " ").strip();
        SqlDraft draft = null;
        try {
            draft = ml.draftSql(question, database.describe(), SqlGuard.FUNCTIONS);
            if (draft.sql() == null) {
                throw failed(question, draft, "no query", draft.explanation(), false);
            }
            SafeQuery query = SqlGuard.check(draft.sql());
            Result result = database.run(query);
            log.write(entry(question, draft, "answered", result.rows().size()));
            return new AskAnswer(question, query.sql(), draft.explanation(), result.columns(), result.rows(),
                    result.rows().size() == ReportingDatabase.MAX_ROWS, result.origins(), draft.provider());
        } catch (MlUnavailableException e) {
            throw failed(question, draft, "ml unavailable: " + e.getMessage(),
                    "Questions cannot be answered now, because the ml service does not respond", true);
        } catch (RejectedSqlException e) {
            throw failed(question, draft, "rejected: " + e.getMessage(),
                    "The generated query was refused. " + e.getMessage(), false);
        } catch (QueryFailedException e) {
            throw failed(question, draft, "failed: " + e.getMessage(), e.getMessage(), e.temporary());
        }
    }

    private NoAnswerException failed(String question, SqlDraft draft, String outcome, String message, boolean temporary) {
        log.write(entry(question, draft, outcome, null));
        return new NoAnswerException(message, temporary);
    }

    private static Entry entry(String question, SqlDraft draft, String outcome, Integer rows) {
        return new Entry(question, draft == null ? null : draft.sql(), outcome,
                draft == null ? null : draft.provider().name().toLowerCase(Locale.ROOT), rows);
    }
}
