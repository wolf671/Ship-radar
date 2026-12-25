package com.shipradar.system.application;

import com.shipradar.ingest.application.ProviderRunner;
import com.shipradar.system.api.SystemStatusResponse;
import com.shipradar.system.api.SystemStatusResponse.DataSourceStatus;
import com.shipradar.system.api.SystemStatusResponse.ProviderStatus;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

@Service
public class SystemStatusService {

    private static final Logger log = LoggerFactory.getLogger(SystemStatusService.class);

    private final MlHealthPort mlHealth;
    private final DataSourceStatusPort dataSources;
    private final ProviderRunner providers;
    private final String demoMode;

    SystemStatusService(MlHealthPort mlHealth, DataSourceStatusPort dataSources, ProviderRunner providers,
            SystemProperties properties) {
        this.mlHealth = mlHealth;
        this.dataSources = dataSources;
        this.providers = providers;
        this.demoMode = properties.demoMode();
    }

    /** Answers even when ml or the database is down. */
    public SystemStatusResponse status() {
        List<DataSourceStatus> sources = null;
        try {
            sources = dataSources.all();
        } catch (DataAccessException e) {
            log.warn("Database unavailable: {}", e.getMessage());
        }
        return new SystemStatusResponse(mlHealth.isAvailable(), sources != null, demoMode,
                providers.health().entrySet().stream()
                        .map(p -> new ProviderStatus(p.getKey(), p.getValue().up())).toList(),
                sources == null ? List.of() : sources);
    }
}
