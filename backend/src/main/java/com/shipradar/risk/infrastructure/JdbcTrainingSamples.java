package com.shipradar.risk.infrastructure;

import com.shipradar.risk.application.FeatureBuilder.Candidate;
import com.shipradar.risk.application.TrainingSamples;
import com.shipradar.risk.domain.VesselFeatures;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

// ponytail: nothing deletes old samples. About 500 rows a day; add a purge if training ever needs less than all of them
@Repository
class JdbcTrainingSamples implements TrainingSamples {

    private final JdbcTemplate jdbc;

    JdbcTrainingSamples(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void save(List<Candidate> candidates) {
        jdbc.batchUpdate("""
                INSERT INTO eta_sample (mmsi, sampled_at, dest_locode, features, data_origin, agent_eta)
                SELECT s.mmsi, s.at, s.locode, s.features, s.origin,
                       (SELECT c.eta FROM port_call c
                        WHERE c.port_locode = s.locode AND c.ata IS NULL AND c.eta > s.at - interval '1 day'
                          AND (c.mmsi = s.mmsi OR c.mmsi IS NULL AND c.imo = (SELECT imo FROM vessel WHERE mmsi = s.mmsi))
                        ORDER BY c.eta LIMIT 1)
                FROM (VALUES (?::int, ?::timestamptz, ?::text, ?::jsonb, ?::text)) s (mmsi, at, locode, features, origin)
                ON CONFLICT DO NOTHING
                """, candidates, 500, (statement, candidate) -> {
                    VesselFeatures v = candidate.features();
                    statement.setInt(1, v.mmsi());
                    statement.setObject(2, v.ts().atOffset(ZoneOffset.UTC));
                    statement.setString(3, v.destLocode());
                    statement.setString(4, MlScoringClient.JSON.writeValueAsString(v));
                    statement.setString(5, candidate.origin().name());
                });
    }
}
