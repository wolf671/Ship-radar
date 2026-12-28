package com.shipradar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;
import liquibase.Contexts;
import liquibase.LabelExpression;
import liquibase.Liquibase;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@DatabaseTest
class MigrationTest {

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private PostgreSQLContainer postgres;

    /** Spring Boot 4 skips migrations silently when only liquibase-core is present (ADR 0002). */
    @Test
    void changelogIsAppliedAtStartup() {
        assertThat(jdbc.sql("SELECT author || ':' || id FROM databasechangelog").query(String.class).list())
                .contains("shipradar:001-postgis", "shipradar:0001-1", "shipradar:0012-5", "shipradar:0013-1");
        assertThat(count(jdbc, "port")).isEqualTo(13);
        assertThat(count(jdbc, "chokepoint")).isEqualTo(6);
        assertThat(count(jdbc, "anchorage")).isEqualTo(13);
        assertThat(count(jdbc, "sea_route")).isEqualTo(204);
        assertThat(jdbc.sql("SELECT count(*) FROM vessel WHERE data_origin = 'SIMULATED'").query(Integer.class).single())
                .isEqualTo(12);
        assertThat(jdbc.sql("SELECT sum(w.value::numeric) = 1 FROM app_config, jsonb_each_text(value) w WHERE app_config.key = 'risk.weights'")
                .query(Boolean.class).single()).isTrue();
    }

    @Test
    void everyChangesetRollsBackAndAppliesAgain() throws Exception {
        // On its own server: a role cannot be dropped while it has rights in another database
        try (PostgreSQLContainer server = new PostgreSQLContainer(
                DockerImageName.parse("postgis/postgis:18-3.6").asCompatibleSubstituteFor("postgres"))) {
            server.start();
            rollBackAndApplyAgain(server);
        }
    }

    private static void rollBackAndApplyAgain(PostgreSQLContainer server) throws Exception {
        inEmptyDatabase(server, "rollback_test", (liquibase, db) -> {
            Contexts demo = new Contexts("default,demo");
            liquibase.update(demo, new LabelExpression());
            int applied = count(db, "databasechangelog");

            db.sql("INSERT INTO vessel (mmsi, data_origin, position_source) VALUES (1, 'LIVE_OTHER', 'aishub')").update();
            db.sql("INSERT INTO voyage (mmsi, status, data_origin) VALUES (1, 'UNDERWAY', 'LIVE_DIGITRAFFIC')").update();
            liquibase.rollback(4, demo, new LabelExpression());
            assertThat(count(db, "vessel")).as("LIVE_OTHER has no place in the old schema").isEqualTo(12);

            liquibase.rollback(5, demo, new LabelExpression());
            assertThat(count(db, "sea_route")).isEqualTo(192);
            assertThat(db.sql("SELECT to_regprocedure('fn_vessel_time(text, timestamptz)') IS NULL").query(Boolean.class).single())
                    .isTrue();

            liquibase.rollback(1, demo, new LabelExpression());
            liquibase.rollback(4, demo, new LabelExpression());
            // The views of 0020 are back, with their old columns and the grant
            assertThat(db.sql("SELECT has_table_privilege('app_readonly', 'reporting.v_port_risk_summary', 'SELECT')"
                    + " AND (SELECT count(inbound_ships) = 12 FROM reporting.v_port_risk_summary)").query(Boolean.class).single())
                    .isTrue();
            assertThat(tables(db)).doesNotContain("risk_daily");

            liquibase.rollback(4, demo, new LabelExpression());
            assertThat(db.sql("SELECT to_regnamespace('reporting') IS NULL").query(Boolean.class).single()).isTrue();

            liquibase.rollback(7, demo, new LabelExpression());
            assertThat(tables(db)).doesNotContain("sea_route", "eta_sample");

            liquibase.rollback(1, demo, new LabelExpression());
            // Fails when the key still contains the source
            db.sql("INSERT INTO port_congestion_daily (port_locode, day, source, data_origin)"
                    + " VALUES ('INNSA', current_date, 'a', 'SIMULATED') ON CONFLICT (port_locode, day) DO NOTHING").update();

            liquibase.rollback(1, demo, new LabelExpression());
            assertThat(db.sql("SELECT to_regclass('v_vessel_latest') IS NULL").query(Boolean.class).single()).isTrue();

            liquibase.rollback(1, demo, new LabelExpression());
            assertThat(count(db, "app_config")).isZero();
            assertThat(count(db, "vessel")).isEqualTo(12);

            liquibase.rollback(applied - 10, demo, new LabelExpression());
            assertThat(tables(db)).isEmpty();

            liquibase.update(demo, new LabelExpression());
            assertThat(count(db, "databasechangelog")).isEqualTo(applied);
        });
    }

    @Test
    void demoDataIsLeftOutWithoutTheDemoContext() throws Exception {
        inEmptyDatabase(postgres, "no_demo_test", (liquibase, db) -> {
            liquibase.update(new Contexts("default"), new LabelExpression());
            assertThat(tables(db)).hasSize(17);
            assertThat(count(db, "port")).isZero();
            assertThat(count(db, "vessel")).isZero();
        });
    }

    @Test
    void dataOriginIsRequiredAndChecked() {
        for (String origin : List.of("NULL", "'MADE_UP'", "'LIVE_OTHER'")) {
            assertThatThrownBy(() -> jdbc.sql("INSERT INTO vessel (mmsi, data_origin) VALUES (1, " + origin + ")").update())
                    .as(origin).isInstanceOf(DataIntegrityViolationException.class);
        }
    }

    private interface Work {
        void run(Liquibase liquibase, JdbcClient db) throws Exception;
    }

    private static void inEmptyDatabase(PostgreSQLContainer server, String name, Work work) throws Exception {
        try (Connection connection = server.createConnection("")) {
            JdbcClient.create(new SingleConnectionDataSource(connection, true)).sql("CREATE DATABASE " + name).update();
        }
        String url = server.getJdbcUrl().replaceFirst("/" + server.getDatabaseName() + "\\b", "/" + name);
        try (Connection connection = DriverManager.getConnection(url, server.getUsername(), server.getPassword())) {
            Liquibase liquibase = new Liquibase("db/changelog/db.changelog-master.yaml",
                    new ClassLoaderResourceAccessor(), new JdbcConnection(connection));
            work.run(liquibase, JdbcClient.create(new SingleConnectionDataSource(connection, true)));
        }
    }

    private static int count(JdbcClient db, String table) {
        return db.sql("SELECT count(*) FROM " + table).query(Integer.class).single();
    }

    private static List<String> tables(JdbcClient db) {
        return db.sql("""
                SELECT tablename FROM pg_tables
                WHERE schemaname = 'public' AND tablename NOT LIKE 'databasechangelog%' AND tablename <> 'spatial_ref_sys'
                """).query(String.class).list();
    }
}
