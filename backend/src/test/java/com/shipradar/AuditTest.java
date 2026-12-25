package com.shipradar;

import static org.assertj.core.api.Assertions.assertThat;

import com.shipradar.audit.application.Actor;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

@DatabaseTest
class AuditTest {

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private TransactionTemplate transaction;

    @Test
    void updatingAPortWritesAnAuditRow() {
        rolledBack(() -> {
            jdbc.sql("UPDATE port SET name = 'Renamed' WHERE locode = 'FIHEL'").update();

            Map<String, Object> row = jdbc.sql("""
                    SELECT operation, changed_by, old_data ->> 'name' AS old_name, new_data ->> 'name' AS new_name,
                           array_to_string(changed_fields, ',') AS fields
                    FROM audit_log WHERE table_name = 'port' AND row_pk = 'FIHEL' AND operation = 'U'
                    """).query().singleRow();
            assertThat(row).containsEntry("operation", "U").containsEntry("changed_by", "system")
                    .containsEntry("old_name", "Helsinki").containsEntry("new_name", "Renamed")
                    .containsEntry("fields", "name");
            assertThat(jdbc.sql("SELECT updated_at > created_at FROM port WHERE locode = 'FIHEL'")
                    .query(Boolean.class).single()).isTrue();
        });
    }

    @Test
    void auditRowNamesTheActorOfItsOwnTransactionOnly() {
        Actor.runAs("alice", () -> rolledBack(() -> {
            jdbc.sql("UPDATE port SET name = 'Renamed' WHERE locode = 'FIHEL'").update();
            assertThat(lastActor()).isEqualTo("alice");
        }));
        rolledBack(() -> {
            jdbc.sql("UPDATE port SET name = 'Renamed' WHERE locode = 'FIHEL'").update();
            assertThat(lastActor()).isEqualTo("system");
        });
    }

    @Test
    void vesselIsAuditedOnlyWhenAMeaningfulFieldChanges() {
        rolledBack(() -> {
            jdbc.sql("UPDATE vessel SET last_seen_at = now(), length_m = 1 WHERE mmsi = 999000001").update();
            assertThat(vesselAuditRows()).isEmpty();

            jdbc.sql("UPDATE vessel SET destination_raw = 'SGSIN' WHERE mmsi = 999000001").update();
            assertThat(vesselAuditRows()).containsExactly("destination_raw");
        });
    }

    @Test
    void purgeDeletesOnlyOldPositions() {
        rolledBack(() -> {
            jdbc.sql("""
                    INSERT INTO vessel_position (mmsi, ts, lat, lon, data_origin) VALUES
                        (999000001, now() - interval '49 hours', 1, 1, 'SIMULATED'),
                        (999000001, now() - interval '47 hours', 1, 1, 'SIMULATED')
                    """).update();
            assertThat(jdbc.sql("SELECT fn_purge_old_positions()").query(Long.class).single()).isEqualTo(1);
            assertThat(jdbc.sql("SELECT count(*) FROM vessel_position").query(Long.class).single()).isEqualTo(1);
        });
    }

    private void rolledBack(Runnable work) {
        transaction.executeWithoutResult(status -> {
            status.setRollbackOnly();
            work.run();
        });
    }

    private String lastActor() {
        return jdbc.sql("SELECT changed_by FROM audit_log ORDER BY id DESC LIMIT 1").query(String.class).single();
    }

    private List<String> vesselAuditRows() {
        return jdbc.sql("SELECT array_to_string(changed_fields, ',') FROM audit_log WHERE table_name = 'vessel'")
                .query(String.class).list();
    }
}
