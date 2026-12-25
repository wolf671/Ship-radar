package com.shipradar.system.infrastructure;

import com.shipradar.common.infrastructure.Rows;
import com.shipradar.system.api.SystemStatusResponse.DataSourceStatus;
import com.shipradar.system.application.DataSourceStatusPort;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcDataSourceStatus implements DataSourceStatusPort {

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
}
