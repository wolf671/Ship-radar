package com.shipradar.ingest.infrastructure;

import com.shipradar.common.infrastructure.Rows;
import com.shipradar.ingest.application.IngestProperties;
import com.shipradar.ingest.domain.DestinationMatcher;
import com.shipradar.ingest.domain.SimClock;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
class IngestConfiguration {

    @Bean
    DestinationMatcher destinationMatcher() throws IOException {
        Properties file = PropertiesLoaderUtils.loadProperties(new ClassPathResource("ingest/destinations.properties"));
        Map<String, List<String>> aliases = file.stringPropertyNames().stream()
                .collect(Collectors.toMap(locode -> locode, locode -> List.of(file.getProperty(locode).split(","))));
        return new DestinationMatcher(aliases);
    }

    /** Kept in the database, so that a restart does not set the clock back. A new speedup continues from the same time. */
    // ponytail: one stored start. After a new speedup, older records are read with the new one until they are deleted
    @Bean
    SimClock simClock(JdbcClient jdbc, IngestProperties properties) {
        jdbc.sql("""
                UPDATE app_config SET value = jsonb_build_object('real', now(), 'simulated', fn_vessel_time('SIMULATED', now()),
                                                                 'speedup', :speedup::int)
                WHERE key = 'sim.clock' AND (value ->> 'speedup')::int <> :speedup
                """).param("speedup", properties.simulator().speedup()).update();
        return jdbc.sql("""
                SELECT (value ->> 'real')::timestamptz AS real, (value ->> 'simulated')::timestamptz AS simulated,
                       (value ->> 'speedup')::int AS speedup
                FROM app_config WHERE key = 'sim.clock'
                """).query((rs, row) -> new SimClock(Rows.instant(rs, "real"), Rows.instant(rs, "simulated"),
                        rs.getInt("speedup"))).single();
    }
}
