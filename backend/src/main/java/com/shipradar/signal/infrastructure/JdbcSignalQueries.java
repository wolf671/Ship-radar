package com.shipradar.signal.infrastructure;

import com.shipradar.common.api.PageResponse;
import com.shipradar.common.infrastructure.Rows;
import com.shipradar.signal.api.Signal;
import com.shipradar.signal.application.SignalQueries;
import com.shipradar.signal.domain.SignalType;
import java.time.Duration;
import java.time.Instant;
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
    public PageResponse<Signal> list(SignalType type, Instant since, int limit, int offset) {
        String from = " FROM signal_event WHERE coalesce(valid_from, created_at) >= :since"
                + (type == null ? "" : " AND type = :type");
        Map<String, Object> params = new HashMap<>();
        params.put("since", (since == null ? Instant.now().minus(DEFAULT_PERIOD) : since).atOffset(ZoneOffset.UTC));
        if (type != null) {
            params.put("type", type.name());
        }
        long total = jdbc.sql("SELECT count(*)" + from).params(params).query(Long.class).single();
        List<Signal> items = jdbc.sql("SELECT *" + from
                        + " ORDER BY coalesce(valid_from, created_at) DESC, id DESC LIMIT :limit OFFSET :offset")
                .params(params).param("limit", limit).param("offset", offset)
                .query((rs, row) -> new Signal(rs.getLong("id"), Rows.enumValue(rs, "type", SignalType.class),
                        rs.getString("source"), rs.getDouble("severity"), rs.getString("title"),
                        rs.getObject("lat", Double.class), rs.getObject("lon", Double.class),
                        rs.getString("related_locode"), rs.getString("related_chokepoint"),
                        Rows.instant(rs, "valid_from"), Rows.instant(rs, "valid_to"), Rows.origin(rs, "data_origin")))
                .list();
        return new PageResponse<>(items, total, limit, offset);
    }
}
