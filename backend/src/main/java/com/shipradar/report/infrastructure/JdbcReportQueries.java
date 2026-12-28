package com.shipradar.report.infrastructure;

import com.shipradar.common.infrastructure.Rows;
import com.shipradar.report.api.DelayGroup;
import com.shipradar.report.api.EtaAccuracy;
import com.shipradar.report.api.LateShip;
import com.shipradar.report.api.PortRisk;
import com.shipradar.report.api.ReportSummary;
import com.shipradar.report.api.ScoreDay;
import com.shipradar.report.application.ReportQueries;
import com.shipradar.risk.domain.RiskLevel;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Reads the views of the schema reporting, so that the web app and BI tools show the same numbers. */
@Repository
class JdbcReportQueries implements ReportQueries {

    /** The only names that reach the SQL text, each with a stable order. */
    private static final Map<String, String> CSV_ORDER = Map.of(
            "v_risk_flat", "risk_score DESC, mmsi",
            "v_vessel_latest", "mmsi",
            "v_port_risk_summary", "port_locode",
            "v_congestion_trend", "port_locode, day, source",
            "v_delay_by_route", "kind, name",
            "v_score_history_daily", "day, port_locode",
            "v_eta_accuracy", "arrived_at, mmsi, hours_before");

    private final JdbcClient jdbc;

    JdbcReportQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public ReportSummary summary() {
        return jdbc.sql("""
                SELECT count(*) AS tracked, reporting.origin_mix(array_agg(data_origin)) AS origin_mix, r.*
                FROM reporting.v_vessel_latest, (
                    SELECT count(*) FILTER (WHERE risk_level = 'HIGH') AS high,
                           count(*) FILTER (WHERE dest_locode IS NULL) AS without_port,
                           count(delay_hours) AS with_delay,
                           round(avg(delay_hours), 1) AS avg_delay_hours,
                           reporting.least_real(array_agg(DISTINCT eta_model_origin)) AS eta_model_origin
                    FROM reporting.v_risk_flat) r
                GROUP BY r.high, r.without_port, r.with_delay, r.avg_delay_hours, r.eta_model_origin
                """)
                .query((rs, row) -> new ReportSummary(rs.getInt("tracked"), rs.getInt("high"), rs.getInt("without_port"),
                        rs.getInt("with_delay"), decimal(rs, "avg_delay_hours"), mix(rs), Rows.origin(rs, "eta_model_origin")))
                .optional().orElse(new ReportSummary(0, 0, 0, 0, null, Map.of(), null));
    }

    @Override
    public List<PortRisk> portsAtRisk() {
        return jdbc.sql("""
                SELECT * FROM reporting.v_port_risk_summary
                ORDER BY ships_high DESC, ships_medium DESC, ships_total DESC, port_name
                """)
                .query((rs, row) -> new PortRisk(rs.getString("port_locode"), rs.getString("port_name"),
                        rs.getString("country"), rs.getInt("ships_total"), rs.getInt("ships_high"),
                        rs.getInt("ships_medium"), decimal(rs, "avg_delay_hours"),
                        rs.getObject("waiting_now", Integer.class), mix(rs), Rows.origin(rs, "data_origin"),
                        Rows.origin(rs, "eta_model_origin")))
                .list();
    }

    @Override
    public List<LateShip> lateShips(String locode) {
        return jdbc.sql("""
                SELECT * FROM reporting.v_risk_flat WHERE dest_locode = :locode AND delay_hours > 0
                ORDER BY delay_hours DESC, mmsi
                """).param("locode", locode)
                .query((rs, row) -> new LateShip(rs.getInt("mmsi"), rs.getString("vessel_name"),
                        Rows.instant(rs, "reported_eta"), Rows.instant(rs, "predicted_eta"), rs.getDouble("delay_hours"),
                        rs.getDouble("risk_score"), Rows.enumValue(rs, "risk_level", RiskLevel.class),
                        Rows.origin(rs, "data_origin"), Rows.origin(rs, "eta_model_origin")))
                .list();
    }

    @Override
    public List<DelayGroup> delayByRoute() {
        return jdbc.sql("SELECT * FROM reporting.v_delay_by_route ORDER BY kind DESC, avg_delay_hours DESC, name")
                .query((rs, row) -> new DelayGroup(Rows.enumValue(rs, "kind", DelayGroup.Kind.class), rs.getString("name"),
                        rs.getInt("n"), rs.getDouble("avg_delay_hours"), rs.getDouble("p90_delay_hours"), mix(rs),
                        Rows.origin(rs, "data_origin"), Rows.origin(rs, "eta_model_origin")))
                .list();
    }

    @Override
    public List<EtaAccuracy> etaAccuracy() {
        return jdbc.sql("""
                SELECT hours_before, count(*) AS arrivals, round(avg(abs(model_error_hours)), 1) AS model_error,
                       round(avg(model_error_hours), 1) AS model_bias, round(avg(abs(reported_error_hours)), 1) AS reported_error,
                       count(*) FILTER (WHERE abs(model_error_hours) < abs(reported_error_hours)) AS model_closer,
                       reporting.origin_mix(array_agg(data_origin)) AS origin_mix,
                       reporting.least_real(array_agg(DISTINCT data_origin)) AS data_origin,
                       reporting.least_real(array_agg(DISTINCT eta_model_origin)) AS eta_model_origin
                FROM reporting.v_eta_accuracy
                -- Only a port knows when a real ship arrived, and no port reports to us for ships from Open Waters AIS
                WHERE data_origin <> 'LIVE_OTHER'
                GROUP BY data_origin LIKE 'LIVE%', hours_before
                ORDER BY data_origin LIKE 'LIVE%' DESC, hours_before DESC
                """)
                .query((rs, row) -> new EtaAccuracy(rs.getInt("hours_before"), rs.getInt("arrivals"),
                        rs.getDouble("model_error"), rs.getDouble("model_bias"), rs.getDouble("reported_error"),
                        rs.getInt("model_closer"), mix(rs), Rows.origin(rs, "data_origin"),
                        Rows.origin(rs, "eta_model_origin")))
                .list();
    }

    @Override
    public List<ScoreDay> scoreHistory(String locode, int days) {
        return jdbc.sql("""
                SELECT * FROM reporting.v_score_history_daily
                WHERE (:locode::text IS NULL OR port_locode = :locode) AND day > current_date - :days
                ORDER BY day, port_locode
                """).param("locode", locode).param("days", days)
                .query((rs, row) -> new ScoreDay(rs.getObject("day", LocalDate.class), rs.getString("port_locode"),
                        rs.getString("port_name"), rs.getDouble("avg_risk"), rs.getInt("high_count"),
                        Rows.origin(rs, "data_origin")))
                .list();
    }

    @Override
    public Optional<String> csv(String view) {
        String order = CSV_ORDER.get(view);
        // ponytail: built in memory. Stream it when a view grows beyond some 100,000 rows
        return order == null ? Optional.empty()
                : Optional.of(jdbc.sql("SELECT * FROM reporting." + view + " ORDER BY " + order)
                        .query((ResultSetExtractor<String>) JdbcReportQueries::csv));
    }

    private static String csv(ResultSet rs) throws SQLException {
        ResultSetMetaData meta = rs.getMetaData();
        StringBuilder csv = new StringBuilder();
        for (int i = 1; i <= meta.getColumnCount(); i++) {
            csv.append(i == 1 ? "" : ",").append(meta.getColumnLabel(i));
        }
        while (rs.next()) {
            csv.append("\r\n");
            for (int i = 1; i <= meta.getColumnCount(); i++) {
                String value = rs.getString(i);
                csv.append(i == 1 ? "" : ",").append(value == null ? "" : meta.getColumnTypeName(i).equals("text")
                        ? Csv.text(value) : value);
            }
        }
        return csv.append("\r\n").toString();
    }

    @Override
    public void recordScores() {
        jdbc.sql("""
                INSERT INTO risk_daily AS d (day, port_locode, score_sum, score_count, high_count, data_origin)
                SELECT current_date, dest_locode, sum(risk_score), count(*), count(*) FILTER (WHERE risk_level = 'HIGH'),
                       reporting.least_real(array_agg(DISTINCT data_origin))
                FROM reporting.v_risk_flat WHERE dest_locode IS NOT NULL AND scored_at > now() - interval '10 minutes'
                  -- The table does not say who the provider is
                  AND data_origin <> 'LIVE_OTHER'
                GROUP BY dest_locode
                ON CONFLICT (day, port_locode) DO UPDATE
                SET score_sum = d.score_sum + excluded.score_sum, score_count = d.score_count + excluded.score_count,
                    high_count = greatest(d.high_count, excluded.high_count),
                    data_origin = reporting.least_real(ARRAY[d.data_origin, excluded.data_origin])
                """).update();
    }

    /** JDBC does not turn a numeric column into a Double by itself. */
    private static Double decimal(ResultSet rs, String column) throws SQLException {
        BigDecimal value = rs.getBigDecimal(column);
        return value == null ? null : value.doubleValue();
    }

    /** Reads the text of reporting.origin_mix, like LIVE_DIGITRAFFIC 20, SIMULATED 1. */
    private static Map<String, Integer> mix(ResultSet rs) throws SQLException {
        Map<String, Integer> mix = new LinkedHashMap<>();
        String text = rs.getString("origin_mix");
        if (text != null) {
            for (String part : text.split(", ")) {
                String[] originAndCount = part.split(" ");
                mix.put(originAndCount[0], Integer.valueOf(originAndCount[1]));
            }
        }
        return mix;
    }
}
