package com.shipradar.audit.infrastructure;

import com.shipradar.audit.application.Actor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionExecution;
import org.springframework.transaction.TransactionExecutionListener;

/** Tells fn_audit who is acting. Spring Boot registers this bean with the transaction manager. */
@Component
class AuditActorListener implements TransactionExecutionListener {

    private static final Logger log = LoggerFactory.getLogger(AuditActorListener.class);

    private final JdbcClient jdbc;

    AuditActorListener(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void afterBegin(TransactionExecution transaction, Throwable beginFailure) {
        if (beginFailure != null || transaction.isReadOnly()) {
            return;
        }
        try {
            // Same as SET LOCAL app.user, which PostgreSQL rejects because user is a reserved word
            jdbc.sql("SELECT set_config('app.user', ?, true)").param(Actor.current()).query(String.class).single();
        } catch (DataAccessException e) {
            // Throwing here would leave the open transaction bound to this thread. Never commit without an actor.
            log.error("Could not set the audit actor, so the transaction will roll back", e);
            transaction.setRollbackOnly();
        }
    }
}
