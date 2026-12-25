package com.shipradar.system.infrastructure;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** Last result per provider. */
@Entity
@Table(name = "data_source_status")
class DataSourceStatusEntity {

    @Id
    String source;

    Instant lastSuccessAt;

    Instant lastErrorAt;

    String lastError;

    Integer recordsLastRun;
}
