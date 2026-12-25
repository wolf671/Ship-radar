package com.shipradar.system.infrastructure;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A runtime setting. value is raw JSON, because its shape depends on the key. */
@Entity
@Table(name = "app_config")
class AppConfigEntity {

    @Id
    String key;

    @JdbcTypeCode(SqlTypes.JSON)
    String value;

    String description;
}
