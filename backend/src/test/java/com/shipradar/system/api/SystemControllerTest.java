package com.shipradar.system.api;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shipradar.ingest.application.ProviderHealth;
import com.shipradar.ingest.application.ProviderRunner;
import com.shipradar.system.api.SystemStatusResponse.DataSourceStatus;
import com.shipradar.system.application.DataSourceStatusPort;
import com.shipradar.system.application.MlHealthPort;
import com.shipradar.system.application.SystemProperties;
import com.shipradar.system.application.SystemStatusService;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(SystemController.class)
@Import(SystemStatusService.class)
@EnableConfigurationProperties(SystemProperties.class)
class SystemControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private MlHealthPort mlHealth;

    @MockitoBean
    private DataSourceStatusPort dataSources;

    @MockitoBean
    private ProviderRunner providers;

    @BeforeEach
    void simulatorIsHealthy() {
        when(providers.health()).thenReturn(Map.of("simulator", new ProviderHealth(true, null, null)));
    }

    @Test
    void pingAnswersOk() throws Exception {
        mvc.perform(get("/api/v1/system/ping"))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"status\":\"ok\"}", JsonCompareMode.STRICT));
    }

    @Test
    void statusListsServicesProvidersAndSources() throws Exception {
        when(mlHealth.isAvailable()).thenReturn(true);
        when(dataSources.all()).thenReturn(List.of(
                new DataSourceStatus("simulator", Instant.parse("2026-12-25T10:00:00Z"), null, null, 12)));

        mvc.perform(get("/api/v1/system/status"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"mlAvailable": true, "dbAvailable": true, "demoMode": "offline",
                         "providers": [{"name": "simulator", "healthy": true}],
                         "dataSources": [{"source": "simulator", "lastSuccessAt": "2026-12-25T10:00:00Z",
                                          "lastErrorAt": null, "lastError": null, "recordsLastRun": 12}]}
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void statusStaysOkWhenMlAndTheDatabaseAreDown() throws Exception {
        when(mlHealth.isAvailable()).thenReturn(false);
        when(dataSources.all()).thenThrow(new DataAccessResourceFailureException("down"));

        mvc.perform(get("/api/v1/system/status"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"mlAvailable": false, "dbAvailable": false, "demoMode": "offline",
                         "providers": [{"name": "simulator", "healthy": true}], "dataSources": []}
                        """, JsonCompareMode.STRICT));
    }
}
