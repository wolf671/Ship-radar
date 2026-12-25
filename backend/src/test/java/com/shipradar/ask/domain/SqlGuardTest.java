package com.shipradar.ask.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shipradar.ask.domain.SqlGuard.RejectedSqlException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.yaml.snakeyaml.Yaml;

public class SqlGuardTest {

    @ParameterizedTest
    @ValueSource(strings = {
        // Other statements
        "DROP TABLE vessel",
        "UPDATE vessel SET name = 'x'",
        "INSERT INTO vessel (mmsi) VALUES (1)",
        "DELETE FROM vessel",
        "TRUNCATE vessel",
        "GRANT ALL ON vessel TO PUBLIC",
        "COPY vessel TO '/tmp/x'",
        "COPY (SELECT * FROM v_risk_flat) TO PROGRAM 'id'",
        "SET statement_timeout = 0",
        "RESET ROLE",
        "DO 'BEGIN END'",
        "CALL x()",
        "EXPLAIN ANALYZE SELECT * FROM v_risk_flat",
        "TABLE vessel",
        "VALUES (1)",
        "FROM vessel",
        "(SELECT * FROM v_risk_flat)",
        // Stacked statements
        "SELECT * FROM v_risk_flat; DROP TABLE vessel",
        "SELECT * FROM v_risk_flat;",
        "SELECT * FROM v_risk_flat) q; DELETE FROM vessel; SELECT * FROM (SELECT 1",
        "SELECT * FROM v_risk_flat) q, vessel, (SELECT 1",
        // Changing data inside a SELECT
        "WITH d AS (DELETE FROM vessel RETURNING *) SELECT * FROM d, v_risk_flat",
        "WITH d AS (UPDATE vessel SET name = 'x' RETURNING *) SELECT * FROM v_risk_flat",
        "WITH d AS (INSERT INTO vessel (mmsi) VALUES (1) RETURNING *) SELECT * FROM v_risk_flat",
        "SELECT * INTO x FROM v_risk_flat",
        "SELECT * INTO v_risk_flat FROM v_risk_flat",
        "SELECT * FROM v_risk_flat FOR UPDATE",
        "SELECT * FROM (SELECT * FROM v_risk_flat FOR SHARE) x",
        // Functions
        "SELECT pg_sleep(10) FROM v_risk_flat",
        "SELECT PG_SLEEP(10) FROM v_risk_flat",
        "SELECT \"pg_sleep\"(10) FROM v_risk_flat",
        "SELECT pg_catalog.pg_sleep(10) FROM v_risk_flat",
        "SELECT * FROM v_risk_flat ORDER BY pg_sleep(10)",
        "SELECT * FROM v_risk_flat WHERE mmsi = (SELECT count(pg_sleep(10)) FROM v_risk_flat)",
        "SELECT * FROM v_risk_flat, pg_sleep(10)",
        "SELECT * FROM v_risk_flat, LATERAL pg_sleep(10)",
        "SELECT count(*) FILTER (WHERE pg_sleep(10) IS NULL) FROM v_risk_flat",
        "SELECT sum(mmsi) OVER (ORDER BY pg_sleep(10)) FROM v_risk_flat",
        "SELECT sum(mmsi) OVER w FROM v_risk_flat WINDOW w AS (ORDER BY pg_sleep(10))",
        "SELECT CASE WHEN pg_sleep(10) IS NULL THEN 1 END FROM v_risk_flat",
        "SELECT * FROM v_risk_flat LIMIT length(pg_read_file('/etc/passwd'))",
        "SELECT pg_read_file('/etc/passwd') FROM v_risk_flat",
        "SELECT * FROM pg_ls_dir('/')",
        "SELECT * FROM dblink('host=x', 'SELECT 1') AS t(a int)",
        "SELECT lo_import('/etc/passwd') FROM v_risk_flat",
        "SELECT lo_unlink(1) FROM v_risk_flat",
        "SELECT set_config('statement_timeout', '0', false) FROM v_risk_flat",
        "SELECT current_setting('data_directory') FROM v_risk_flat",
        "SELECT query_to_xml('SELECT * FROM vessel', true, true, '') FROM v_risk_flat",
        "SELECT fn_purge_old_positions(0) FROM v_risk_flat",
        "SELECT nextval('risk_score_id_seq') FROM v_risk_flat",
        "SELECT repeat('x', 1000000000) FROM v_risk_flat",
        "SELECT string_agg(vessel_name, '') FROM v_risk_flat",
        "SELECT * FROM generate_series(1, 1000000000)",
        "SELECT current_user FROM v_risk_flat",
        // Tables and other schemas
        "SELECT * FROM vessel",
        "SELECT * FROM public.vessel",
        "SELECT * FROM \"vessel\"",
        "SELECT * FROM ONLY vessel",
        "SELECT * FROM audit_log",
        "SELECT * FROM pg_catalog.pg_roles",
        "SELECT * FROM information_schema.tables",
        "SELECT * FROM public.v_vessel_latest",
        "SELECT * FROM other.reporting.v_risk_flat",
        "SELECT * FROM v_risk_flat, vessel",
        "SELECT * FROM v_risk_flat JOIN vessel USING (mmsi)",
        "SELECT * FROM v_risk_flat WHERE EXISTS (SELECT 1 FROM vessel)",
        "SELECT * FROM v_risk_flat WHERE mmsi IN (SELECT mmsi FROM vessel)",
        "SELECT * FROM v_risk_flat WHERE mmsi = ANY (SELECT mmsi FROM vessel)",
        "SELECT (SELECT name FROM vessel LIMIT 1) FROM v_risk_flat",
        "SELECT ARRAY(SELECT name FROM vessel) FROM v_risk_flat",
        "SELECT * FROM v_risk_flat ORDER BY (SELECT 1 FROM vessel)",
        "SELECT * FROM v_risk_flat LIMIT (SELECT count(*) FROM vessel)",
        "SELECT * FROM v_risk_flat LEFT JOIN v_vessel_latest ON (SELECT true FROM vessel)",
        "SELECT * FROM v_risk_flat, LATERAL (SELECT * FROM vessel) x",
        "SELECT count(*) FROM v_risk_flat GROUP BY (SELECT 1 FROM vessel)",
        "SELECT count(*) FROM v_risk_flat HAVING (SELECT true FROM vessel)",
        // UNION and other set operations
        "SELECT vessel_name FROM v_risk_flat UNION SELECT name FROM vessel",
        "SELECT vessel_name FROM v_risk_flat UNION ALL SELECT rolpassword FROM pg_authid",
        "SELECT * FROM (SELECT mmsi FROM v_risk_flat UNION SELECT mmsi FROM vessel) x",
        "SELECT mmsi FROM v_risk_flat EXCEPT SELECT mmsi FROM vessel",
        // A WITH name that hides a real table in one place and means it in another
        "WITH vessel AS (SELECT * FROM vessel) SELECT * FROM vessel, v_risk_flat",
        "WITH a AS (SELECT * FROM vessel), vessel AS (SELECT 1 FROM v_risk_flat) SELECT * FROM a",
        "SELECT * FROM (WITH vessel AS (SELECT 1 FROM v_risk_flat) SELECT * FROM vessel) x, vessel",
        "WITH v_risk_flat AS (SELECT 1) SELECT * FROM v_risk_flat",
        "WITH RECURSIVE r AS (SELECT 1 AS n FROM v_risk_flat) SELECT * FROM r",
        // Comments and quoting
        "SELECT * FROM v_risk_flat -- comment",
        "SELECT * FROM v_risk_flat /* comment */",
        "SELECT * FROM v_risk_flat/**/,/**/vessel",
        "SELECT /*! 1 */ * FROM v_risk_flat",
        "SELECT pg_sl/**/eep(10) FROM v_risk_flat",
        "SELECT E'\\'' || (SELECT name FROM vessel) || '' FROM v_risk_flat",
        "SELECT U&'\\0041' FROM v_risk_flat",
        "SELECT $$x$$ FROM v_risk_flat",
        "SELECT $a$ ' $a$, name FROM vessel --' FROM v_risk_flat",
        "SELECT * FROM `vessel`",
        // Types that read the catalog, operators and parameters
        "SELECT 'vessel'::regclass FROM v_risk_flat",
        "SELECT cast('vessel' AS regclass) FROM v_risk_flat",
        "SELECT '<x/>'::xml FROM v_risk_flat",
        "SELECT * FROM v_risk_flat WHERE vessel_name ~ '(a+)+b'",
        "SELECT * FROM v_risk_flat WHERE mmsi = ?",
        "SELECT * FROM v_risk_flat WHERE mmsi = :mmsi",
        "SELECT * FROM v_risk_flat TABLESAMPLE SYSTEM (10)",
        // Not a query over our data
        "SELECT 1", "", "   ", "I cannot answer that",
    })
    void refuses(String sql) {
        assertThatThrownBy(() -> SqlGuard.check(sql)).isInstanceOf(RejectedSqlException.class);
    }

    @Test
    @Timeout(10)
    void refusesQueriesThatWouldKeepTheParserOrTheDatabaseBusy() {
        String from = " FROM v_risk_flat";
        for (String sql : List.of(
                "SELECT " + "(".repeat(1500) + "1" + ")".repeat(1500) + from,
                "SELECT 1" + "+1".repeat(1900) + from,
                "SELECT " + "CASE WHEN true THEN ".repeat(150) + "1" + " END".repeat(150) + from,
                "SELECT 1" + from + " WHERE " + "NOT ".repeat(900) + "true",
                "SELECT vessel_name" + " || vessel_name".repeat(11) + from,
                "SELECT '" + "x".repeat(4000) + "'" + from)) {
            assertThatThrownBy(() -> SqlGuard.check(sql)).as(sql.substring(0, 30)).isInstanceOf(RejectedSqlException.class);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "SELECT * FROM reporting.v_risk_flat",
        "SELECT r.vessel_name AS \"Ship name\", r.* FROM reporting.v_risk_flat r WHERE r.risk_level IN ('HIGH', 'MEDIUM')",
        "SELECT DISTINCT destination_port FROM reporting.v_risk_flat WHERE vessel_name ILIKE '%o''neill%'",
        "SELECT risk_level, round(avg(risk_score), 1) AS r FROM reporting.v_risk_flat GROUP BY risk_level HAVING count(*) > 1 ORDER BY r DESC NULLS LAST LIMIT 5 OFFSET 1",
        "WITH a AS (SELECT mmsi FROM reporting.v_risk_flat), b AS (SELECT mmsi FROM a) SELECT count(*) FROM b JOIN reporting.v_vessel_latest l ON l.mmsi = b.mmsi",
        "SELECT day, ships_waiting FROM reporting.v_congestion_trend WHERE day > current_date - INTERVAL '7 days' AND day <= DATE '2030-01-01'",
        "SELECT date_trunc('week', day) AS week, sum(port_calls) FROM reporting.v_congestion_trend GROUP BY 1 ORDER BY 1",
        "SELECT count(*) FILTER (WHERE risk_score >= 70) AS high, count(*) FROM reporting.v_risk_flat",
        "SELECT vessel_name, rank() OVER (PARTITION BY destination_port ORDER BY risk_score DESC) FROM reporting.v_risk_flat",
        "SELECT percentile_cont(0.5) WITHIN GROUP (ORDER BY risk_score) FROM reporting.v_risk_flat",
        "SELECT CASE WHEN delay_hours > 0 THEN 'late' ELSE 'on time' END AS state, count(*) FROM reporting.v_risk_flat GROUP BY 1",
        "SELECT * FROM reporting.v_risk_flat WHERE risk_score = (SELECT max(risk_score) FROM reporting.v_risk_flat) AND delay_hours IS NOT NULL",
        "SELECT port_name || ' (' || port_locode || ')' AS port, avg_risk_score::numeric (5, 1) FROM reporting.v_port_risk_summary",
        "SELECT EXTRACT(hour FROM last_seen_at) AS h FROM reporting.v_vessel_latest WHERE last_seen_at > now() - INTERVAL '2 hours'",
    })
    void acceptsOrdinaryQuestionsUnchanged(String sql) {
        assertThat(SqlGuard.check(sql).sql()).isEqualToIgnoringCase(sql);
    }

    @Test
    void addsTheSchemaAndReportsTheViews() {
        SqlGuard.SafeQuery query = SqlGuard.check("select * from V_RISK_FLAT a join v_delay_by_route b on true");

        assertThat(query.sql()).isEqualTo(
                "SELECT * FROM reporting.V_RISK_FLAT a JOIN reporting.v_delay_by_route b ON true");
        assertThat(query.views()).containsExactly("v_delay_by_route", "v_risk_flat");
    }

    @ParameterizedTest
    @MethodSource("cannedQuestions")
    void acceptsTheQuestionsThatWorkWithoutAnLlm(Map<String, String> question) {
        // The parser writes the column day in capitals. PostgreSQL ignores the case
        assertThat(SqlGuard.check(question.get("sql")).sql()).isEqualToIgnoringCase(question.get("sql"));
    }

    public static Stream<Map<String, String>> cannedQuestions() throws Exception {
        // JSON is valid YAML
        Map<String, List<Map<String, String>>> file = new Yaml().load(
                Files.readString(Path.of("../contracts/test-vectors/ask-questions.json")));
        return file.get("questions").stream();
    }
}
