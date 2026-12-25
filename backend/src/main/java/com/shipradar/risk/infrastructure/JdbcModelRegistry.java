package com.shipradar.risk.infrastructure;

import com.shipradar.risk.application.ModelRegistry;
import com.shipradar.risk.domain.TrainedModel;
import java.time.ZoneOffset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
class JdbcModelRegistry implements ModelRegistry {

    private static final Logger log = LoggerFactory.getLogger(JdbcModelRegistry.class);

    private final JdbcClient jdbc;
    private final JsonMapper json;

    JdbcModelRegistry(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public boolean add(TrainedModel m) {
        boolean added = jdbc.sql("""
                INSERT INTO model_registry (version, kind, trained_at, data_origin, metrics, feature_list, notes)
                VALUES (?, ?, ?, ?, ?::jsonb, ?::jsonb, ?) ON CONFLICT (version) DO NOTHING
                """).params(m.version(), m.kind(), m.trainedAt().atOffset(ZoneOffset.UTC), m.dataOrigin().name(),
                        json.writeValueAsString(m.metrics()), json.writeValueAsString(m.featureList()), m.notes())
                .update() == 1;
        if (added) {
            log.info("Recorded model {} ({}), trained on {} data", m.version(), m.kind(), m.dataOrigin());
        }
        return added;
    }
}
