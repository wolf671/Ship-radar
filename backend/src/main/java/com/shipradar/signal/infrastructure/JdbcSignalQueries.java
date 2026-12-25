package com.shipradar.signal.infrastructure;

import com.shipradar.common.api.PageResponse;
import com.shipradar.common.infrastructure.Rows;
import com.shipradar.signal.api.Signal;
import com.shipradar.signal.application.SignalQueries;
import com.shipradar.signal.domain.SignalType;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcSignalQueries implements SignalQueries {

    private static final Duration DEFAULT_PERIOD = Duration.ofDays(7);

    private final JdbcClient jdbc;

    JdbcSignalQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public PageResponse<Signal> list(SignalType type, Instant since, boolean active, int limit, int offset) {
        String from = " FROM signal_event WHERE " + (active
                ? "coalesce(valid_from, created_at) <= now() AND (valid_to IS NULL OR valid_to > now())"
                : "coalesce(valid_from, created_at) >= :since")
                + (type == null ? "" : " AND type = :type");
        Map<String, Object> params = new HashMap<>();
        if (!active) {
            params.put("since", (since == null ? Instant.now().minus(DEFAULT_PERIOD) : since).atOffset(ZoneOffset.UTC));
        }
        if (type != null) {
            params.put("type", type.name());
        }
        long total = jdbc.sql("SELECT count(*)" + from).params(params).query(Long.class).single();
        List<Signal> items = jdbc.sql("SELECT *, payload ->> 'url' AS url, (payload ->> 'asOf')::date AS as_of" + from
                        + " ORDER BY " + (active ? "severity DESC, " : "") + "coalesce(valid_from, created_at) DESC, id DESC LIMIT :limit OFFSET :offset")
                .params(params).param("limit", limit).param("offset", offset)
                .query((rs, row) -> new Signal(rs.getLong("id"), Rows.enumValue(rs, "type", SignalType.class),
                        rs.getString("source"), rs.getDouble("severity"), rs.getString("title"),
                        rs.getObject("lat", Double.class), rs.getObject("lon", Double.class),
                        rs.getString("related_locode"), rs.getString("related_chokepoint"),
                        Rows.instant(rs, "valid_from"), Rows.instant(rs, "valid_to"),
                        rs.getString("url"), rs.getObject("as_of", LocalDate.class), Rows.origin(rs, "data_origin")))
                .list();
        return new PageResponse<>(items, total, limit, offset);
    }
}
