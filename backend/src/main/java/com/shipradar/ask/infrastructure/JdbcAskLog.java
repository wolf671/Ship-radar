package com.shipradar.ask.infrastructure;

import com.shipradar.ask.application.AskLog;
import com.shipradar.audit.application.Actor;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/** Uses audit_log. A question changes nothing, but the table knows only I, U and D. */
@Repository
class JdbcAskLog implements AskLog {

    private final JdbcClient jdbc;
    private final JsonMapper json;

    JdbcAskLog(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public void write(Entry entry) {
        // jsonb refuses the character 0, which generated SQL could contain
        Entry clean = new Entry(entry.question(), entry.sql() == null ? null : entry.sql().replace('\0', ' '),
                entry.outcome(), entry.provider(), entry.rows());
        jdbc.sql("""
                INSERT INTO audit_log (table_name, row_pk, operation, changed_by, new_data)
                VALUES ('ask', ?, 'I', ?, ?::jsonb)
                """).params(UUID.randomUUID().toString(), Actor.current(), json.writeValueAsString(clean)).update();
    }
}
