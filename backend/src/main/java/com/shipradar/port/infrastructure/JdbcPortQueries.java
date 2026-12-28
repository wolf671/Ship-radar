package com.shipradar.port.infrastructure;

import com.shipradar.common.infrastructure.Rows;
import com.shipradar.port.api.Chokepoint;
import com.shipradar.port.api.CongestionDay;
import com.shipradar.port.api.Port;
import com.shipradar.port.api.WaitingVessel;
import com.shipradar.port.application.PortQueries;
import com.shipradar.risk.domain.RiskLevel;
import com.shipradar.vessel.api.Position;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcPortQueries implements PortQueries {

    /** The index is the severity of the newest signal that is valid now. */
    private static final String CURRENT_SIGNAL = """
            LEFT JOIN LATERAL (
                SELECT severity, data_origin, (payload ->> 'asOf')::date AS as_of FROM signal_event s
                WHERE %s AND coalesce(s.valid_from, s.created_at) <= now() AND (s.valid_to IS NULL OR s.valid_to > now())
                ORDER BY coalesce(s.valid_from, s.created_at) DESC, s.id DESC LIMIT 1
            ) i ON true
            """;
    private static final String PORTS = "SELECT p.*, i.severity, i.data_origin FROM port p "
            + CURRENT_SIGNAL.formatted("s.type = 'CONGESTION' AND s.related_locode = p.locode");

    private final JdbcClient jdbc;

    JdbcPortQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Port> ports() {
        return ports(jdbc.sql(PORTS + " ORDER BY p.name")).list();
    }

    @Override
    public Optional<Port> port(String locode) {
        return ports(jdbc.sql(PORTS + " WHERE p.locode = :locode").param("locode", locode)).optional();
    }

    private static JdbcClient.MappedQuerySpec<Port> ports(JdbcClient.StatementSpec sql) {
        return sql.query((rs, row) -> new Port(rs.getString("locode"), rs.getString("name"), rs.getString("country"),
                rs.getDouble("lat"), rs.getDouble("lon"), rs.getObject("severity", Double.class),
                rs.getString("source"), Rows.origin(rs, "data_origin")));
    }

    @Override
    public List<WaitingVessel> waitingVessels(String locode) {
        return jdbc.sql("""
                SELECT l.*, (SELECT position_source FROM vessel WHERE mmsi = l.mmsi) AS position_source FROM v_vessel_latest l
                WHERE sog < 0.5 AND EXISTS (SELECT FROM anchorage a
                                            WHERE a.port_locode = :locode AND ST_Covers(a.geom, l.geom))
                ORDER BY name, mmsi
                """).param("locode", locode)
                .query((rs, row) -> new WaitingVessel(rs.getInt("mmsi"), rs.getString("name"),
                        rs.getObject("ship_type", Integer.class),
                        new Position(Rows.instant(rs, "ts"), rs.getDouble("lat"), rs.getDouble("lon"),
                                rs.getDouble("sog"), rs.getObject("cog", Double.class),
                                rs.getObject("nav_status", Integer.class), rs.getString("position_source"),
                                Rows.origin(rs, "position_origin")),
                        Rows.enumValue(rs, "risk_level", RiskLevel.class), Rows.origin(rs, "data_origin")))
                .list();
    }

    @Override
    public List<CongestionDay> congestion(String locode, int days) {
        return jdbc.sql("""
                SELECT * FROM port_congestion_daily
                WHERE port_locode = :locode AND day > current_date - :days ORDER BY day, source
                """).param("locode", locode).param("days", days)
                .query((rs, row) -> new CongestionDay(rs.getObject("day", LocalDate.class),
                        rs.getObject("vessels_waiting", Integer.class), rs.getObject("median_wait_hours", Double.class),
                        rs.getObject("portwatch_calls", Integer.class), rs.getString("source"),
                        Rows.origin(rs, "data_origin")))
                .list();
    }

    @Override
    public List<Chokepoint> chokepoints() {
        return jdbc.sql("SELECT c.*, i.severity, i.data_origin, i.as_of FROM chokepoint c "
                        + CURRENT_SIGNAL.formatted("s.type = 'CHOKEPOINT' AND s.related_chokepoint = c.id")
                        + " ORDER BY c.name")
                .query((rs, row) -> new Chokepoint(rs.getString("id"), rs.getString("name"), rs.getDouble("lat"),
                        rs.getDouble("lon"), rs.getObject("severity", Double.class),
                        rs.getObject("as_of", LocalDate.class), rs.getString("source"), Rows.origin(rs, "data_origin")))
                .list();
    }
}
