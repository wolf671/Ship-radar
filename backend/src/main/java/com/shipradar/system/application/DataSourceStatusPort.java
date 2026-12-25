package com.shipradar.system.application;

import com.shipradar.system.api.SystemStatusResponse.DataSourceStatus;
import java.time.Instant;
import java.util.List;

public interface DataSourceStatusPort {

    /** @throws org.springframework.dao.DataAccessException when the database is unavailable */
    List<DataSourceStatus> all();

    void recordSuccess(String source, int records);

    void recordError(String source, String error, Instant at);
}
