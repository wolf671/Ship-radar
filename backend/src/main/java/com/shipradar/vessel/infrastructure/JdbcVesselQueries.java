package com.shipradar.vessel.infrastructure;

import com.shipradar.common.api.PageResponse;
import com.shipradar.common.infrastructure.Rows;
import com.shipradar.risk.api.RiskScore;
import com.shipradar.risk.domain.RiskLevel;
import com.shipradar.risk.domain.Scorer;
import com.shipradar.vessel.api.Position;
import com.shipradar.vessel.api.VesselDetail;
import com.shipradar.vessel.api.VesselSummary;
import com.shipradar.vessel.application.VesselFilter;
import com.shipradar.vessel.application.VesselQueries;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
class JdbcVesselQueries implements VesselQueries {

    private static final TypeReference<Map<String, Double>> COMPONENTS = new TypeReference<>() {
    };
    private static final TypeReference<List<String>> REASONS = new TypeReference<>() {
    };

    private final JdbcClient jdbc;
    private final JsonMapper json;

    JdbcVesselQueries(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public PageResponse<VesselSummary> list(VesselFilter filter, int limit, int offset) {
        StringBuilder where = new StringBuilder(" WHERE ts IS NOT NULL");
        Map<String, Object> params = new HashMap<>();
        if (filter.bbox() != null) {
            double minLon = filter.bbox().get(0);
            double maxLon = filter.bbox().get(2);
            where.append(" AND lat BETWEEN :minLat AND :maxLat AND (lon >= :minLon ")
                    .append(minLon <= maxLon ? "AND" : "OR").append(" lon <= :maxLon)");
            params.putAll(Map.of("minLon", minLon, "minLat", filter.bbox().get(1), "maxLon", maxLon,
                    "maxLat", filter.bbox().get(3)));
        }
        if (filter.origin() != null) {
            where.append(" AND data_origin = :origin");
            params.put("origin", filter.origin().name());
        }
        if (filter.riskLevel() != null) {
            where.append(" AND risk_level = :riskLevel");
            params.put("riskLevel", filter.riskLevel().name());
        }
        long total = jdbc.sql("SELECT count(*) FROM v_vessel_latest" + where).params(params).query(Long.class).single();
        List<VesselSummary> items = jdbc.sql("SELECT * FROM v_vessel_latest" + where
                        + " ORDER BY risk_score DESC NULLS LAST, mmsi LIMIT :limit OFFSET :offset")
                .params(params).param("limit", limit).param("offset", offset).query(this::summary).list();
        return new PageResponse<>(items, total, limit, offset);
    }

    @Override
    public List<VesselSummary> topRisk(int limit, String locode) {
        String voyage = locode == null ? "" : """
                 AND EXISTS (SELECT FROM voyage y
                             WHERE y.mmsi = l.mmsi AND y.status = 'UNDERWAY' AND y.dest_locode = :locode)
                """;
        JdbcClient.StatementSpec query = jdbc.sql("SELECT * FROM v_vessel_latest l"
                + " WHERE ts IS NOT NULL AND risk_score IS NOT NULL" + voyage
                + " ORDER BY risk_score DESC, mmsi LIMIT :limit").param("limit", limit);
        return (locode == null ? query : query.param("locode", locode)).query(this::summary).list();
    }

    @Override
    public Optional<VesselDetail> detail(int mmsi) {
        return jdbc.sql("""
                SELECT l.*, y.dest_locode,
                       CASE WHEN y.dest_locode IS NOT NULL THEN l.scored_at + l.eta_hours * interval '1 hour' END AS predicted_eta
                FROM v_vessel_latest l LEFT JOIN LATERAL (
                    SELECT dest_locode FROM voyage
                    WHERE mmsi = l.mmsi AND status = 'UNDERWAY' ORDER BY started_at DESC NULLS LAST LIMIT 1) y ON true
                WHERE l.mmsi = :mmsi
                """).param("mmsi", mmsi)
                .query((rs, row) -> new VesselDetail(summary(rs, row), rs.getObject("imo", Integer.class),
                        rs.getString("call_sign"), rs.getObject("width_m", Double.class),
                        rs.getObject("draught_m", Double.class),
                        rs.getString("destination_raw"), rs.getString("dest_locode"),
                        Rows.instant(rs, "reported_eta"), Rows.instant(rs, "predicted_eta")))
                .optional();
    }

    @Override
    public boolean exists(int mmsi) {
        return jdbc.sql("SELECT EXISTS (SELECT FROM vessel WHERE mmsi = :mmsi)").param("mmsi", mmsi)
                .query(Boolean.class).single();
    }

    @Override
    public List<Position> track(int mmsi, int hours) {
        return jdbc.sql("""
                SELECT DISTINCT ON (date_trunc('minute', ts)) *, data_origin AS position_origin
                FROM vessel_position WHERE mmsi = :mmsi AND ts > now() - make_interval(hours => :hours)
                ORDER BY date_trunc('minute', ts), ts DESC
                """).param("mmsi", mmsi).param("hours", hours).query((rs, row) -> position(rs)).list();
    }

    @Override
    public List<RiskScore> scores(int mmsi, int hours) {
        return jdbc.sql("""
                SELECT * FROM (
                    SELECT *, data_origin AS risk_origin FROM risk_score
                    WHERE mmsi = :mmsi AND scored_at > now() - make_interval(hours => :hours)
                    ORDER BY scored_at DESC LIMIT 2000) newest
                ORDER BY scored_at
                """).param("mmsi", mmsi).param("hours", hours).query((rs, row) -> risk(rs)).list();
    }

    private VesselSummary summary(ResultSet rs, int row) throws SQLException {
        return new VesselSummary(rs.getInt("mmsi"), rs.getString("name"), rs.getObject("ship_type", Integer.class),
                rs.getObject("length_m", Double.class), rs.getObject("ts") == null ? null : position(rs),
                rs.getObject("scored_at") == null ? null : risk(rs), Rows.origin(rs, "data_origin"));
    }

    private static Position position(ResultSet rs) throws SQLException {
        return new Position(Rows.instant(rs, "ts"), rs.getDouble("lat"), rs.getDouble("lon"),
                rs.getObject("sog", Double.class), rs.getObject("cog", Double.class),
                rs.getObject("nav_status", Integer.class), Rows.origin(rs, "position_origin"));
    }

    private RiskScore risk(ResultSet rs) throws SQLException {
        return new RiskScore(Rows.instant(rs, "scored_at"), rs.getDouble("risk_score"),
                Rows.enumValue(rs, "risk_level", RiskLevel.class),
                json.readValue(rs.getString("components"), COMPONENTS), rs.getString("top_reason"),
                rs.getObject("eta_hours", Double.class), rs.getObject("delay_hours", Double.class),
                json.readValue(rs.getString("eta_reasons"), REASONS), Rows.origin(rs, "eta_model_origin"),
                rs.getBoolean("anomaly_flag"), json.readValue(rs.getString("anomaly_reasons"), REASONS),
                rs.getString("model_version"), Rows.enumValue(rs, "scorer", Scorer.class),
                Rows.origin(rs, "risk_origin"));
    }
}
