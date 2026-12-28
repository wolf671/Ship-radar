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
    void openWatersMovesOneRowPerFiveMinutes() {
        Instant start = now.minusSeconds(1200).truncatedTo(ChronoUnit.HOURS).plusSeconds(1200);
        start = start.isAfter(now.minusSeconds(700)) ? start.minusSeconds(3600) : start;
        AisSink sink = ingest.sinkFor(SOURCE);
        for (int seconds : new int[] {0, 60, 240, 300, 360, 330}) {
            sink.position(heard(start.plusSeconds(seconds), seconds / 100.0, "aishub"));
            ingest.flush();
        }

        assertThat(jdbc.sql("SELECT lat FROM vessel_position WHERE mmsi = ? ORDER BY ts").param(MMSI).query(Double.class)
                .list()).as("the last of each 5 minutes, and nothing older").containsExactly(2.4, 3.6);
        assertThat(vessel()).containsEntry("data_origin", "LIVE_OTHER").containsEntry("position_source", "aishub");
    }

    @Test
    void twoProvidersMakeOneShipWithTheNewestPosition() {
        AisSink sink = ingest.sinkFor(SOURCE);
        sink.position(heard(now.minusSeconds(100), 1, "udp"));
        sink.position(new PositionReport(MMSI, now.minusSeconds(50), 2, 25, 5.0, 90.0, 90, 0, DataOrigin.LIVE_DIGITRAFFIC));
        sink.position(heard(now.minusSeconds(70), 3, "udp"));
        ingest.flush();
        assertThat(latest()).containsEntry("lat", 2.0).containsEntry("position_origin", "LIVE_DIGITRAFFIC");
        assertThat(vessel()).containsEntry("data_origin", "LIVE_DIGITRAFFIC").containsEntry("position_source", null);

        sink.position(heard(now, 4, "udp"));
        ingest.flush();
        assertThat(latest()).containsEntry("lat", 4.0).containsEntry("position_origin", "LIVE_OTHER");
        assertThat(vessel()).containsEntry("data_origin", "LIVE_OTHER").containsEntry("position_source", "udp");
    }

    @Test
    void openWatersFillsGapsButLeavesTheDataOfAnotherProvider() {
        AisSink sink = ingest.sinkFor(SOURCE);
        sink.vessel(described("NAME", null, 100.0));
        ingest.flush();
        sink.vessel(described(null, "HELSINKI", null));
        sink.position(heard(now, 59, "aishub"));
        ingest.flush();
        assertThat(vessel()).containsEntry("name", "NAME").containsEntry("destination_raw", "HELSINKI")
                .containsEntry("length_m", 100.0);
        assertThat(voyages()).singleElement().satisfies(voyage -> assertThat(voyage)
                .containsEntry("data_origin", "LIVE_OTHER").containsEntry("position_source", "aishub"));

        sink.position(new PositionReport(MMSI, now.plusSeconds(1), 59, 25, 5.0, 90.0, 90, 0, DataOrigin.LIVE_DIGITRAFFIC));
        ingest.flush();
        sink.vessel(described("OTHER", null, null));
        ingest.flush();
        assertThat(vessel()).containsEntry("name", "NAME").containsEntry("data_origin", "LIVE_DIGITRAFFIC");
    }

    private Map<String, Object> vessel() {
        return jdbc.sql("SELECT * FROM vessel WHERE mmsi = ?").param(MMSI).query().singleRow();
    }

    private Map<String, Object> latest() {
        return jdbc.sql("SELECT * FROM v_vessel_latest WHERE mmsi = ?").param(MMSI).query().singleRow();
    }

    private static PositionReport heard(Instant ts, double lat, String source) {
        return new PositionReport(MMSI, ts, lat, 25, 5.0, 90.0, 90, 0, DataOrigin.LIVE_OTHER, source);
    }

    private static VesselStatic described(String name, String destination, Double length) {
        return new VesselStatic(MMSI, null, name, null, null, length, null, null, destination, null, DataOrigin.LIVE_OTHER,
                "aishub");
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
