package com.shipradar.risk.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shipradar.DatabaseTest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@DatabaseTest
@Transactional
class EtaModelJobsTest {

    @Autowired
    private EtaModelJobs jobs;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private MockMvc mvc;

    private void vessel(int mmsi, String origin, int navStatus, String destination) {
        jdbc.sql("INSERT INTO vessel (mmsi, imo, data_origin) VALUES (?, ?, ?)").params(mmsi, mmsi + 1, origin).update();
        jdbc.sql("INSERT INTO vessel_position (mmsi, ts, lat, lon, sog, nav_status, data_origin)"
                + " VALUES (?, now(), 59.5, 24, 12, ?, ?)").params(mmsi, navStatus, origin).update();
        if (destination != null) {
            jdbc.sql("INSERT INTO voyage (mmsi, dest_locode, started_at, status, data_origin)"
                    + " VALUES (?, ?, now(), 'UNDERWAY', ?)").params(mmsi, destination, origin).update();
        }
    }

    private void portCall(int number, Integer mmsi, Integer imo, String eta, String ata) {
        jdbc.sql("INSERT INTO port_call (source, source_id, mmsi, imo, port_locode, eta, ata, data_origin) VALUES ('t', '"
                + number + "', " + mmsi + ", " + imo + ", 'FIHEL', " + eta + ", " + ata + ", 'LIVE_DIGITRAFFIC')").update();
    }

    @Test
    void keepsFeaturesOfLiveVesselsUnderWayWithTheEtaKnownNow() {
        vessel(111000401, "LIVE_DIGITRAFFIC", 0, "FIHEL");
        vessel(111000402, "LIVE_DIGITRAFFIC", 0, "FIHEL");
        vessel(111000403, "LIVE_DIGITRAFFIC", 5, "FIHEL");
        vessel(111000404, "LIVE_DIGITRAFFIC", 0, null);
        vessel(111000405, "SIMULATED", 0, "FIHEL");
        vessel(111000406, "REPLAY", 0, "FIHEL");
        portCall(1, 111000401, null, "now() - interval '9 days'", null);
        portCall(2, 111000401, null, "now() + interval '1 hour'", "now()");
        portCall(3, 111000401, null, "now() + interval '5 hours'", null);
        portCall(4, null, 111000403, "now() + interval '7 hours'", null);

        jobs.collect();
        jobs.collect();

        List<Map<String, Object>> samples = jdbc.sql("""
                SELECT mmsi, dest_locode, data_origin, (features ->> 'remaining_nm')::float8 > 10 AS far,
                       features ->> 'sog' AS sog, round(extract(epoch FROM agent_eta - now()) / 3600)::int AS agent_hours
                FROM eta_sample ORDER BY mmsi""").query().listOfRows();
        assertThat(samples).containsExactly(
                Map.of("mmsi", 111000401, "dest_locode", "FIHEL", "data_origin", "LIVE_DIGITRAFFIC", "far", true,
                        "sog", "12.0", "agent_hours", 5),
                // Found by its IMO number
                Map.of("mmsi", 111000402, "dest_locode", "FIHEL", "data_origin", "LIVE_DIGITRAFFIC", "far", true,
                        "sog", "12.0", "agent_hours", 7));
    }

    @Test
    void adminEndpointsAreOffWithoutAToken() throws Exception {
        for (String header : List.of("Bearer ", "Bearer x")) {
            mvc.perform(post("/api/v1/admin/models").header("Authorization", header)
                    .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        }
    }
}
