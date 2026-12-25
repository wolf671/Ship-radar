package com.shipradar.risk.infrastructure;

import com.shipradar.common.domain.DataOrigin;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A trained model. */
@Entity
@Table(name = "model_registry")
class ModelRegistryEntity {

    @Id
    String version;

    String kind;

    Instant trainedAt;

    @Enumerated(EnumType.STRING)
    DataOrigin dataOrigin;

    @JdbcTypeCode(SqlTypes.JSON)
    Map<String, Double> metrics;

    @JdbcTypeCode(SqlTypes.JSON)
    List<String> featureList;

    String notes;
}
