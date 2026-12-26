package com.shipradar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

@DatabaseTest
class ShipRadarApplicationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void healthIncludesDatabase() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components.db.status").value("UP"));
    }

    @Test
    void actuatorShowsHealthAndVersionOnly() throws Exception {
        mvc.perform(get("/actuator")).andExpect(status().isOk())
                .andExpect(jsonPath("$._links.keys()").value(containsInAnyOrder(
                        "self", "health", "health-path", "info")));
        mvc.perform(get("/actuator/info")).andExpect(status().isOk())
                .andExpect(jsonPath("$.keys()").value(contains("app")))
                .andExpect(jsonPath("$.app.version").value(matchesPattern("\\d+\\.\\d+\\.\\d+")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"env", "beans", "configprops", "loggers", "metrics", "heapdump", "threaddump", "liquibase"})
    void otherActuatorEndpointsAreClosed(String endpoint) throws Exception {
        mvc.perform(get("/actuator/" + endpoint)).andExpect(status().isNotFound());
    }

    @Test
    void otherWebsitesCannotReadTheApi() throws Exception {
        mvc.perform(get("/api/v1/ports").header("Origin", "http://localhost:4200"))
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    void backendQueriesAreNotCompiled() {
        assertThat(jdbc.sql("SHOW jit").query(String.class).single()).isEqualTo("off");
    }

    @Test
    void readOnlyRolesCanOnlyRead() {
        assertThat(jdbc.sql("""
                SELECT rolname FROM pg_roles WHERE rolname IN ('app_readonly', 'bi_reader', 'ml_reader')
                AND NOT (rolsuper OR rolcreaterole OR rolcreatedb OR rolreplication OR rolbypassrls)""")
                .query(String.class).list()).hasSize(3);
        assertThat(jdbc.sql("""
                SELECT r.rolname || ' ' || p.privilege || ' ' || c.oid::regclass
                FROM pg_roles r, pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace,
                     unnest(ARRAY['INSERT', 'UPDATE', 'DELETE', 'TRUNCATE']) AS p(privilege)
                WHERE r.rolname IN ('app_readonly', 'bi_reader', 'ml_reader') AND c.relkind IN ('r', 'v', 'm', 'p')
                  AND n.nspname NOT IN ('pg_catalog', 'information_schema')
                  AND has_table_privilege(r.oid, c.oid, p.privilege)
                UNION ALL
                SELECT r.rolname || ' CREATE in ' || n.nspname FROM pg_roles r, pg_namespace n
                WHERE r.rolname IN ('app_readonly', 'bi_reader', 'ml_reader') AND has_schema_privilege(r.oid, n.oid, 'CREATE')""")
                .query(String.class).list()).isEmpty();
    }
}
