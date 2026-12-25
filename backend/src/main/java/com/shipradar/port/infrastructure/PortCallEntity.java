package com.shipradar.port.infrastructure;

import com.shipradar.common.domain.DataOrigin;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One port call as one provider reports it. */
@Entity
@Table(name = "port_call")
class PortCallEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    String source;

    String sourceId;

    Integer mmsi;

    Integer imo;

    String portLocode;

    Instant eta;

    Instant ata;

    Instant etd;

    Instant atd;

    String etaSource;

    String ataSource;

    @JdbcTypeCode(SqlTypes.JSON)
    Map<String, Object> raw;

    @Enumerated(EnumType.STRING)
    DataOrigin dataOrigin;
}
