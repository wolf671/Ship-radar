package com.shipradar.ingest.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.shipradar.DatabaseTest;
import com.shipradar.common.domain.DataOrigin;
import com.shipradar.ingest.domain.PositionReport;
import com.shipradar.ingest.domain.VesselStatic;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

@DatabaseTest
@RecordApplicationEvents
class IngestServiceTest {

    private static final int MMSI = 230000001;
    private static final String SOURCE = "ingest-test";

    private final Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);

    @Autowired
    private IngestService ingest;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private ApplicationEvents events;

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM vessel_position WHERE mmsi = ?").param(MMSI).update();
        jdbc.sql("DELETE FROM voyage WHERE mmsi = ?").param(MMSI).update();
        jdbc.sql("DELETE FROM vessel WHERE mmsi = ?").param(MMSI).update();
        jdbc.sql("DELETE FROM data_source_status WHERE source = ?").param(SOURCE).update();
        jdbc.sql("DELETE FROM audit_log WHERE changed_by = 'ingest' OR row_pk = ?").param(String.valueOf(MMSI)).update();
    }

    @Test
    void storesEachPositionOnceAndReportsIt() {
        AisSink sink = ingest.sinkFor(SOURCE);
        sink.position(position(now, 60, 25, 102.3));
        sink.position(position(now, 60, 25, 102.3));
        sink.position(position(now, 91, 25, 1));
        ingest.flush();
        sink.position(position(now, 60, 25, 5));
        ingest.flush();

        assertThat(jdbc.sql("SELECT ts, sog, data_origin FROM vessel_position WHERE mmsi = ?").param(MMSI).query()
                .listOfRows()).singleElement().satisfies(row -> assertThat(row).containsEntry("sog", null)
                        .containsEntry("data_origin", "REPLAY"));
        assertThat(jdbc.sql("SELECT last_seen_at FROM vessel WHERE mmsi = ?").param(MMSI).query(Instant.class).single())
                .isEqualTo(now);
        assertThat(jdbc.sql("SELECT last_success_at IS NOT NULL FROM data_source_status WHERE source = ?").param(SOURCE)
                .query(Boolean.class).single()).isTrue();
        assertThat(events.stream(PositionsUpdated.class)).extracting(PositionsUpdated::mmsis)
                .filteredOn(mmsis -> mmsis.contains(MMSI)).hasSize(1);
    }

    @Test
    void anOlderPositionDoesNotMoveLastSeenBack() {
        AisSink sink = ingest.sinkFor(SOURCE);
        sink.position(position(now, 60, 25, 5));
        ingest.flush();
        sink.position(position(now.minusSeconds(60), 60, 25, 5));
        ingest.flush();

        assertThat(jdbc.sql("SELECT last_seen_at FROM vessel WHERE mmsi = ?").param(MMSI).query(Instant.class).single())
                .isEqualTo(now);
    }

    @Test
    void aVoyageOpensAndEndsWhenTheVesselStopsInPort() {
        AisSink sink = ingest.sinkFor(SOURCE);
        sink.vessel(new VesselStatic(MMSI, null, "TEST", null, 70, null, null, null, "HELSINKI", now.plusSeconds(3600),
                DataOrigin.REPLAY));
        sink.position(position(now.minusSeconds(120), 59.9, 25.0, 12));
        ingest.flush();
        assertThat(voyages()).singleElement().satisfies(voyage -> assertThat(voyage)
                .containsEntry("dest_locode", "FIHEL").containsEntry("status", "UNDERWAY")
                .containsEntry("data_origin", "REPLAY"));

        // Inside the approximate anchorage off Helsinki, more than 5 km from the port itself
        sink.position(position(now, 60.08, 25.0, 0.1));
        ingest.flush();
        assertThat(voyages()).singleElement().satisfies(voyage -> assertThat(voyage).containsEntry("status", "ARRIVED")
                .hasEntrySatisfying("actual_arrival", at -> assertThat(((Timestamp) at).toInstant())
                        .isEqualTo(now)));
        assertThat(jdbc.sql("SELECT DISTINCT changed_by FROM audit_log WHERE table_name = 'voyage'").query(String.class)
                .list()).containsExactly("ingest");
    }

    @Test
    void aFullQueueDropsMessagesInsteadOfBlocking() {
        AisSink sink = ingest.sinkFor(SOURCE);
        for (int i = 0; i < 25_000; i++) {
            sink.position(position(now, 91, 25, 1));
        }
        for (int i = 0; i < 5; i++) {
            ingest.flush();
        }
        sink.position(position(now, 60, 25, 1));
        ingest.flush();
        assertThat(jdbc.sql("SELECT count(*) FROM vessel_position WHERE mmsi = ?").param(MMSI).query(Integer.class)
                .single()).isEqualTo(1);
    }

    private List<Map<String, Object>> voyages() {
        return jdbc.sql("SELECT * FROM voyage WHERE mmsi = ?").param(MMSI).query().listOfRows();
    }

    private static PositionReport position(Instant ts, double lat, double lon, double sog) {
        return new PositionReport(MMSI, ts, lat, lon, sog, 90.0, 90, 0, DataOrigin.REPLAY);
    }
}
