package com.shipradar.ask.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shipradar.DatabaseTest;
import com.shipradar.ask.application.ReportingDatabase.QueryFailedException;
import com.shipradar.ask.application.ReportingDatabase.Result;
import com.shipradar.ask.domain.SqlGuard;
import com.shipradar.ask.domain.SqlGuard.SafeQuery;
import com.shipradar.common.domain.DataOrigin;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** What the database itself allows, for the case that SqlGuard misses something. */
@DatabaseTest
class ReadOnlyReportingDatabaseTest {

    @Autowired
    private ReadOnlyReportingDatabase database;

    @Autowired
    private JdbcClient admin;

    private Result run(String sql) {
        // Past SqlGuard on purpose
        return database.run(new SafeQuery(sql, Set.of()));
    }

    private void execute(String sql) {
        database.read(jdbc -> {
            jdbc.execute(sql);
            return null;
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "SELECT * FROM public.vessel",
        "SELECT * FROM public.vessel_position",
        "SELECT * FROM public.audit_log",
        "SELECT * FROM public.v_vessel_latest",
        "SELECT * FROM public.databasechangelog",
        "SELECT * FROM pg_authid",
        "SELECT * FROM vessel",
        "UPDATE public.vessel SET name = 'x'",
        "INSERT INTO public.vessel (mmsi, data_origin) VALUES (1, 'REPLAY')",
        "DELETE FROM public.vessel",
        "DELETE FROM reporting.v_vessel_latest",
        "TRUNCATE public.vessel",
        "DROP VIEW reporting.v_risk_flat",
        "DROP TABLE public.vessel",
        "CREATE TABLE reporting.x (id integer)",
        "CREATE TABLE public.x (id integer)",
        "SELECT public.fn_purge_old_positions(1)",
        "SELECT pg_read_file('/etc/passwd')",
        "SELECT lo_import('/etc/passwd')",
        "COPY reporting.v_risk_flat TO PROGRAM 'id'",
        "COPY reporting.v_risk_flat TO '/tmp/x'",
        "SET ROLE postgres",
        "SET SESSION AUTHORIZATION postgres",
        "SET ROLE ml_reader",
        "ALTER ROLE app_readonly SUPERUSER",
        "SET LOCAL temp_file_limit = -1"
    })
    void theDatabaseRefusesWhatTheRoleMayNotDo(String sql) {
        assertThatThrownBy(() -> execute(sql)).isInstanceOf(QueryFailedException.class)
                .hasMessage("The database could not run the generated query");
    }

    /** Also when the query turns the read-only default off, which PostgreSQL allows before the first query. */
    @Test
    void writingFailsWithoutTheReadOnlyTransactionToo() {
        assertThatThrownBy(() -> database.read(jdbc -> {
            jdbc.execute("SET TRANSACTION READ WRITE");
            jdbc.execute("DELETE FROM public.vessel");
            return null;
        })).isInstanceOf(QueryFailedException.class);
    }

    @Test
    void theSessionIsReadOnlyAndLimited() {
        assertThat(run("""
                SELECT current_user::text AS a, session_user::text AS b, current_setting('transaction_read_only') AS c,
                       current_setting('statement_timeout') AS d, current_setting('temp_file_limit') AS e,
                       current_setting('search_path') AS f
                """).rows()).containsExactly(List.of("app_readonly", "app_readonly", "on", "5s", "100MB", "reporting"));
        assertThat(admin.sql("""
                SELECT table_schema || '.' || table_name || ' ' || privilege_type FROM information_schema.role_table_grants
                WHERE grantee = 'app_readonly'
                """).query(String.class).list()).containsExactlyInAnyOrderElementsOf(
                        SqlGuard.VIEWS.stream().map(view -> "reporting." + view + " SELECT").toList());
        assertThat(admin.sql("SELECT rolsuper OR rolcreatedb OR rolcreaterole OR rolreplication OR rolbypassrls"
                + " FROM pg_roles WHERE rolname = 'app_readonly'").query(Boolean.class).single()).isFalse();
    }

    @Test
    void aSlowQueryIsStoppedAfterFiveSeconds() {
        assertThatThrownBy(() -> run("SELECT pg_sleep(20)")).isInstanceOf(QueryFailedException.class)
                .hasMessage("The query took longer than 5 seconds");
    }

    @Test
    void hugeAnswersAreRefusedAndTheNextQueryWorks() {
        assertThatThrownBy(() -> run("SELECT repeat('x', 1000000) AS a FROM generate_series(1, 50)"))
                .isInstanceOf(QueryFailedException.class);
        assertThat(run("SELECT 1 AS a").rows()).containsExactly(List.of(1));
    }

    @Test
    void returnsAtMost500RowsAndOnlyJsonValues() {
        assertThat(run("SELECT * FROM generate_series(1, 501) AS a").rows()).hasSize(500);

        Result result = run("""
                SELECT 1.5::numeric AS n, 2::bigint AS n, true AS b, NULL::text AS t, 'NaN'::float8 AS nan,
                       date '2026-01-02' AS d, timestamptz '2026-01-02 03:04:05+00' AS ts, ARRAY[1, 2] AS list
                """);
        assertThat(result.columns()).containsExactly("n", "n", "b", "t", "nan", "d", "ts", "list");
        assertThat(result.rows().getFirst()).hasToString(
                "[1.5, 2, true, null, NaN, 2026-01-02, 2026-01-02T03:04:05Z, {1,2}]");
    }

    @Test
    void describesExactlyTheViewsThatAreAllowed() {
        assertThat(database.describe().lines().map(line -> line.substring(0, line.indexOf('('))))
                .containsExactlyInAnyOrderElementsOf(SqlGuard.VIEWS.stream().map(view -> "reporting." + view).toList());
        assertThat(database.describe()).contains("delay_hours numeric [Predicted arrival minus reported arrival.")
                .contains(" -- One row per ship").hasSizeLessThan(20_000);
    }

    @ParameterizedTest
    @MethodSource("com.shipradar.ask.domain.SqlGuardTest#cannedQuestions")
    void runsTheQuestionsThatWorkWithoutAnLlm(Map<String, String> question) {
        assertThat(database.run(SqlGuard.check(question.get("sql"))).columns()).hasSizeGreaterThan(1);
    }

    @Test
    void namesTheOriginsOfTheViewsAndOfTheModel() {
        admin.sql("INSERT INTO vessel (mmsi, data_origin) VALUES (7, 'REPLAY')").update();
        try {
            admin.sql("INSERT INTO vessel_position (mmsi, ts, lat, lon, data_origin) VALUES (7, now(), 1, 1, 'REPLAY')")
                    .update();
            admin.sql("""
                    INSERT INTO risk_score (mmsi, scored_at, risk_score, risk_level, components, top_reason, anomaly_flag, anomaly_reasons,
                                            model_version, scorer, data_origin, delay_hours, eta_model_origin)
                    VALUES (7, now(), 41, 'MEDIUM', '{"weather": 41}', 'Storm', false, '[]', 'v', 'ML', 'REPLAY', 2, 'SYNTHETIC')
                    """).update();

            Result result = database.run(SqlGuard.check(
                    "SELECT vessel_name, weather_points, round(delay_hours, 0) AS late FROM v_risk_flat WHERE mmsi = 7"));

            assertThat(result.rows().getFirst()).hasToString("[MMSI 7, 41.0, 2]");
            assertThat(result.origins()).contains(DataOrigin.REPLAY, DataOrigin.SYNTHETIC);
        } finally {
            admin.sql("DELETE FROM risk_score WHERE mmsi = 7").update();
            admin.sql("DELETE FROM vessel_position WHERE mmsi = 7").update();
            admin.sql("DELETE FROM vessel WHERE mmsi = 7").update();
        }
    }
}
