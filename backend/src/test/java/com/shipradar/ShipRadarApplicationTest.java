package com.shipradar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest(properties = "POSTGRES_PASSWORD=unused")
@AutoConfigureMockMvc
@Testcontainers
class ShipRadarApplicationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer DB = new PostgreSQLContainer(
            DockerImageName.parse("postgis/postgis:18-3.6").asCompatibleSubstituteFor("postgres"));

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private MockMvc mvc;

    /** Spring Boot 4 skips migrations silently when only liquibase-core is present (ADR 0002). */
    @Test
    void liquibaseMigrationsRan() {
        assertThat(jdbc.sql("SELECT count(*) FROM databasechangelog WHERE id = '001-postgis'")
                .query(Integer.class).single()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT postgis_lib_version()").query(String.class).single()).startsWith("3.6");
    }

    @Test
    void healthIncludesDatabase() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components.db.status").value("UP"));
    }
}
