package com.shipradar.risk.infrastructure;

import com.shipradar.system.application.AdminProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Lets the training scripts log in as ml_reader, but only while a password is set. Liquibase created the role and its
 * grants. The password cannot be in a changeset, because those are in Git.
 */
@Component
class MlReaderLogin implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(MlReaderLogin.class);

    private final JdbcClient jdbc;
    private final String password;

    MlReaderLogin(JdbcClient jdbc, AdminProperties admin) {
        this.jdbc = jdbc;
        this.password = admin.mlReaderPassword();
    }

    @Override
    public void run(ApplicationArguments arguments) {
        apply(password);
    }

    void apply(String password) {
        try {
            // ALTER ROLE takes no parameters, so the database quotes the password
            String statement = password.isBlank() ? "ALTER ROLE ml_reader NOLOGIN PASSWORD NULL"
                    : jdbc.sql("SELECT format('ALTER ROLE ml_reader LOGIN PASSWORD %L', ?::text)").param(password)
                            .query(String.class).single();
            jdbc.sql(statement).update();
        } catch (DataAccessException e) {
            // Its message holds the statement, and with it the password
            log.warn("The login of ml_reader could not be changed ({})", e.getClass().getSimpleName());
        }
    }
}
