package com.shipradar.ask.infrastructure;

import com.shipradar.ask.application.ReportingDatabase;
import com.shipradar.ask.domain.SqlGuard;
import com.shipradar.ask.domain.SqlGuard.SafeQuery;
import com.shipradar.common.domain.DataOrigin;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PreDestroy;
import java.security.SecureRandom;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Logs in as app_readonly, with its own connections. SET ROLE on the main connections would not do: a query could
 * switch back. The pool is not a bean, so that nobody uses it by accident and the main data source stays the default.
 */
@Component
class ReadOnlyReportingDatabase implements ReportingDatabase {

    private static final Logger log = LoggerFactory.getLogger(ReadOnlyReportingDatabase.class);
    static final String ROLE = "app_readonly";
    private static final String QUERY_CANCELED = "57014";
    /** Their delays may come from the arrival model, so its training data counts as an origin too. */
    private static final Set<String> WITH_MODEL_ORIGIN = Set.of("v_risk_flat", "v_delay_by_route",
            "v_port_risk_summary", "v_eta_accuracy");

    private final JdbcClient admin;
    private final String url;
    private final TransactionTemplate ownTransaction;
    private HikariDataSource pool;
    private String description;

    ReadOnlyReportingDatabase(JdbcClient admin, JdbcConnectionDetails connection,
            PlatformTransactionManager transactions) {
        this.admin = admin;
        this.url = connection.getJdbcUrl();
        this.ownTransaction = new TransactionTemplate(transactions);
        this.ownTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public synchronized String describe() {
        if (description == null) {
            description = read(jdbc -> String.join("\n", jdbc.queryForList("""
                    SELECT 'reporting.' || c.relname || '(' || string_agg(a.attname || ' '
                               || format_type(a.atttypid, a.atttypmod)
                               || coalesce(' [' || col_description(c.oid, a.attnum) || ']', ''), ', ' ORDER BY a.attnum)
                           || ')' || coalesce(' -- ' || obj_description(c.oid), '')
                    FROM pg_class c JOIN pg_attribute a ON a.attrelid = c.oid AND a.attnum > 0
                    WHERE c.relnamespace = 'reporting'::regnamespace AND c.relkind = 'v'
                    GROUP BY c.oid, c.relname ORDER BY c.relname
                    """, String.class)));
        }
        return description;
    }

    @Override
    public Result run(SafeQuery query) {
        return read(jdbc -> {
            List<String> columns = new ArrayList<>();
            List<List<Object>> rows = new ArrayList<>();
            jdbc.query("SELECT * FROM (" + query.sql() + ") q LIMIT " + MAX_ROWS, (ResultSet rs) -> {
                ResultSetMetaData meta = rs.getMetaData();
                for (int i = 1; i <= meta.getColumnCount(); i++) {
                    columns.add(meta.getColumnLabel(i));
                }
                while (rs.next()) {
                    List<Object> row = new ArrayList<>();
                    for (int i = 1; i <= columns.size(); i++) {
                        row.add(value(rs, i, meta.getColumnTypeName(i)));
                    }
                    rows.add(row);
                }
                return null;
            });
            return new Result(columns, rows, origins(jdbc, query.views()));
        });
    }

    private static List<DataOrigin> origins(JdbcTemplate jdbc, Set<String> views) {
        Set<DataOrigin> origins = new TreeSet<>();
        for (String view : views) {
            for (String column : WITH_MODEL_ORIGIN.contains(view) ? List.of("data_origin", "eta_model_origin")
                    : List.of("data_origin")) {
                jdbc.queryForList("SELECT DISTINCT " + column + " FROM " + SqlGuard.SCHEMA + "." + view + " WHERE "
                        + column + " IS NOT NULL", String.class).forEach(o -> origins.add(DataOrigin.valueOf(o)));
            }
        }
        return List.copyOf(origins);
    }

    /** Only what JSON knows: numbers, booleans, null, and text for the rest. */
    private static Object value(ResultSet rs, int column, String type) throws SQLException {
        if (type.equals("timestamptz")) {
            OffsetDateTime time = rs.getObject(column, OffsetDateTime.class);
            return time == null ? null : time.toInstant().toString();
        }
        Object value = rs.getObject(column);
        boolean number = value instanceof Number n && Double.isFinite(n.doubleValue());
        return number || value instanceof Boolean ? value : rs.getString(column);
    }

    <T> T read(Function<JdbcTemplate, T> work) {
        try {
            HikariDataSource source = pool();
            TransactionTemplate transaction = new TransactionTemplate(new JdbcTransactionManager(source));
            transaction.setReadOnly(true);
            return transaction.execute(tx -> work.apply(new JdbcTemplate(source)));
        } catch (TransactionException e) {
            log.warn("No connection as {}: {}", ROLE, e.getMessage());
            throw new QueryFailedException("The database is not available", true);
        } catch (DataAccessException e) {
            log.warn("A query as {} failed: {}", ROLE, e.getMostSpecificCause().getMessage());
            boolean slow = e.getMostSpecificCause() instanceof SQLException cause
                    && QUERY_CANCELED.equals(cause.getSQLState());
            throw new QueryFailedException(slow ? "The query took longer than 5 seconds"
                    : "The database could not run the generated query", false);
        }
    }

    /**
     * Gives the role a new random password, which exists only in this process.
     * ponytail: two backends on one database would lock each other out. They would need a shared secret.
     */
    private synchronized HikariDataSource pool() {
        if (pool == null) {
            byte[] random = new byte[32];
            new SecureRandom().nextBytes(random);
            // Letters, digits, - and _ only, so it needs no quoting
            String password = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
            try {
                // The login below needs it committed, also when the caller has a transaction or rolls it back
                ownTransaction.executeWithoutResult(tx ->
                        admin.sql("ALTER ROLE " + ROLE + " LOGIN PASSWORD '" + password + "'").update());
            } catch (DataAccessException e) {
                // Its message holds the statement, and with it the password
                log.warn("The login of {} could not be set ({})", ROLE, e.getClass().getSimpleName());
                throw new QueryFailedException("The database is not available", true);
            }
            HikariConfig config = new HikariConfig();
            config.setPoolName(ROLE);
            config.setJdbcUrl(url);
            config.setUsername(ROLE);
            config.setPassword(password);
            config.setReadOnly(true);
            config.setMaximumPoolSize(2);
            config.setMinimumIdle(0);
            config.setConnectionTimeout(5000);
            // Do not connect yet: a failure then counts as one of the query
            config.setInitializationFailTimeout(-1);
            // Few rows can still hold very long texts
            config.addDataSourceProperty("maxResultBuffer", "10M");
            // The database stops a query after 5 seconds. This is for when it does not answer at all
            config.addDataSourceProperty("socketTimeout", "10");
            pool = new HikariDataSource(config);
        }
        return pool;
    }

    @PreDestroy
    synchronized void close() {
        if (pool != null) {
            pool.close();
        }
    }
}
