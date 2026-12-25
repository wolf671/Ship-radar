package com.shipradar.stream.infrastructure;

import com.shipradar.common.infrastructure.Rows;
import com.shipradar.risk.domain.RiskLevel;
import com.shipradar.stream.api.Alert;
import com.shipradar.stream.api.VesselUpdate;
import com.shipradar.stream.application.StreamQueries;
import java.util.Collection;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcStreamQueries implements StreamQueries {

    private final JdbcClient jdbc;

    JdbcStreamQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<VesselUpdate> latest(Collection<Integer> mmsis) {
        return jdbc.sql("SELECT * FROM v_vessel_latest WHERE ts IS NOT NULL AND mmsi IN (:mmsis)").param("mmsis", mmsis)
                .query((rs, row) -> new VesselUpdate(rs.getInt("mmsi"), rs.getDouble("lat"), rs.getDouble("lon"),
                        rs.getObject("sog", Double.class), rs.getObject("cog", Double.class),
                        Rows.enumValue(rs, "risk_level", RiskLevel.class), rs.getObject("risk_score", Double.class),
                        Rows.origin(rs, "data_origin")))
                .list();
    }

    @Override
    public long newestScoreId() {
        return jdbc.sql("SELECT coalesce(max(id), 0) FROM risk_score").query(Long.class).single();
    }

    @Override
    public List<NewScore> scoresAfter(long id) {
        return jdbc.sql("""
                SELECT s.*, s.risk_level = 'HIGH' AND previous.risk_level IS DISTINCT FROM 'HIGH' AS turned_high
                FROM risk_score s LEFT JOIN LATERAL (
                    SELECT risk_level FROM risk_score p
                    WHERE p.mmsi = s.mmsi AND (p.scored_at, p.id) < (s.scored_at, s.id)
                    ORDER BY p.scored_at DESC, p.id DESC LIMIT 1) previous ON true
                WHERE s.id > :id ORDER BY s.id LIMIT 10000
                """).param("id", id)
                .query((rs, row) -> new NewScore(new Alert(rs.getLong("id"), rs.getInt("mmsi"),
                        Rows.instant(rs, "scored_at"), Rows.enumValue(rs, "risk_level", RiskLevel.class),
                        rs.getString("top_reason"), Rows.origin(rs, "data_origin")), rs.getBoolean("turned_high")))
                .list();
    }
}
