package com.shipradar.stream;

import static org.assertj.core.api.Assertions.assertThat;

import com.shipradar.DatabaseTest;
import com.shipradar.ingest.application.PositionsUpdated;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Over real HTTP, with committed rows. */
@DatabaseTest
@Timeout(30)
class StreamTest {

    private static final int MMSI = 111000111;

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private ApplicationEventPublisher events;

    @AfterEach
    void removeVessel() {
        for (String table : new String[] {"risk_score", "vessel_position", "vessel"}) {
            jdbc.sql("DELETE FROM " + table + " WHERE mmsi = " + MMSI).update();
        }
        jdbc.sql("DELETE FROM audit_log WHERE row_pk = '" + MMSI + "'").update();
    }

    @Test
    void sendsChangedVesselsAndOneAlertWhenAVesselTurnsHigh() throws Exception {
        jdbc.sql("INSERT INTO vessel (mmsi, data_origin) VALUES (" + MMSI + ", 'REPLAY')").update();
        jdbc.sql("""
                INSERT INTO vessel_position (mmsi, ts, lat, lon, sog, cog, data_origin)
                VALUES (?, now(), 18.9, 72.8, 9.5, 90, 'REPLAY')
                """).param(MMSI).update();
        try (HttpClient client = HttpClient.newHttpClient()) {
            HttpResponse<InputStream> response = client.send(
                    HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/stream/vessels")).build(),
                    HttpResponse.BodyHandlers.ofInputStream());
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.headers().firstValue("Content-Type").orElseThrow()).startsWith("text/event-stream");
            try (BufferedReader stream = new BufferedReader(
                    new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
                assertThat(next(stream, "heartbeat")).isEqualTo("{}");

                events.publishEvent(new PositionsUpdated(Set.of(MMSI)));
                assertThat(next(stream, "positions")).isEqualTo("""
                        [{"mmsi":111000111,"lat":18.9,"lon":72.8,"sog":9.5,"cog":90.0,"riskLevel":null,\
                        "riskScore":null,"dataOrigin":"REPLAY"}]""");

                score("LOW", "calm");
                assertThat(next(stream, "positions")).contains("\"riskLevel\":\"LOW\"");
                score("HIGH", "first");
                assertThat(next(stream, "alert")).contains("\"message\":\"first\"", "\"mmsi\":111000111");
                score("HIGH", "still high");
                score("LOW", "calm again");
                score("HIGH", "second");
                assertThat(next(stream, "alert")).contains("\"message\":\"second\"");
            }
        }
    }

    private void score(String level, String reason) {
        jdbc.sql("""
                INSERT INTO risk_score (mmsi, scored_at, risk_score, risk_level, components, top_reason, anomaly_flag,
                                        anomaly_reasons, scorer, model_version, data_origin)
                VALUES (?, now(), 50, ?, '{}', ?, false, '[]', 'RULE', 'v1', 'REPLAY')
                """).params(MMSI, level, reason).update();
    }

    /** Data of the next event with this name. Skips the others. */
    private static String next(BufferedReader stream, String event) throws Exception {
        String line;
        while ((line = stream.readLine()) != null) {
            if (line.equals("event:" + event)) {
                return stream.readLine().substring("data:".length()).strip();
            }
        }
        throw new AssertionError("Stream ended before " + event);
    }
}
