package com.shipradar.system.infrastructure;

import com.shipradar.system.application.AdminProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Lets the training scripts log in as ml_reader and BI tools as bi_reader, but only while a password is set. Liquibase
 * created the roles and their grants. The passwords cannot be in a changeset, because those are in Git.
 */
@Component
class ReaderLogins implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ReaderLogins.class);

    private final JdbcClient jdbc;
    private final AdminProperties admin;

    ReaderLogins(JdbcClient jdbc, AdminProperties admin) {
        this.jdbc = jdbc;
        this.admin = admin;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        apply("ml_reader", admin.mlReaderPassword());
        apply("bi_reader", admin.biReaderPassword());
    }

    private void apply(String role, String password) {
        try {
            // ALTER ROLE takes no parameters, so the database quotes the password
            String statement = password.isBlank() ? "ALTER ROLE " + role + " NOLOGIN PASSWORD NULL"
                    : jdbc.sql("SELECT format('ALTER ROLE %I LOGIN PASSWORD %L', ?::text, ?::text)").params(role, password)
                            .query(String.class).single();
            jdbc.sql(statement).update();
        } catch (DataAccessException e) {
            // Its message holds the statement, and with it the password
            log.warn("The login of {} could not be changed ({})", role, e.getClass().getSimpleName());
        }
    }
}
