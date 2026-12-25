package com.shipradar.system.infrastructure;

import com.shipradar.common.infrastructure.Rows;
import com.shipradar.system.api.SystemStatusResponse.DataSourceStatus;
import com.shipradar.system.application.DataSourceStatusPort;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcDataSourceStatus implements DataSourceStatusPort {

    private static final int MAX_ERROR = 500;

    private final JdbcClient jdbc;

    JdbcDataSourceStatus(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<DataSourceStatus> all() {
        return jdbc.sql("SELECT * FROM data_source_status ORDER BY source")
                .query((rs, row) -> new DataSourceStatus(rs.getString("source"), Rows.instant(rs, "last_success_at"),
                        Rows.instant(rs, "last_error_at"), rs.getString("last_error"),
                        rs.getObject("records_last_run", Integer.class)))
                .list();
    }

    @Override
    public void recordSuccess(String source, int records) {
        jdbc.sql("""
                INSERT INTO data_source_status (source, last_success_at, records_last_run) VALUES (?, now(), ?)
                ON CONFLICT (source) DO UPDATE SET last_success_at = EXCLUDED.last_success_at,
                    records_last_run = EXCLUDED.records_last_run
                """).params(source, records).update();
    }

    @Override
    public void recordError(String source, String error, Instant at) {
        String text = error == null ? "Unknown error" : error.substring(0, Math.min(error.length(), MAX_ERROR));
        jdbc.sql("""
                INSERT INTO data_source_status (source, last_error_at, last_error) VALUES (?, ?, ?)
                ON CONFLICT (source) DO UPDATE SET last_error_at = EXCLUDED.last_error_at,
                    last_error = EXCLUDED.last_error
                """).params(source, at == null ? null : at.atOffset(ZoneOffset.UTC), text).update();
    }
}
