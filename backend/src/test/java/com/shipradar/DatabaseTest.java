package com.shipradar;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** The whole application on a real PostGIS database. All tests with this annotation share one container. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
// No provider, no signals and no scoring: tests write their own data
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"POSTGRES_PASSWORD=unused", "shipradar.ingest.providers=",
            "shipradar.signals.enabled=false", "shipradar.risk.enabled=false"})
@AutoConfigureMockMvc
@Import(DatabaseTest.Database.class)
public @interface DatabaseTest {

    @TestConfiguration(proxyBeanMethods = false)
    class Database {

        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer(
                    DockerImageName.parse("postgis/postgis:18-3.6").asCompatibleSubstituteFor("postgres"));
        }
    }
}
