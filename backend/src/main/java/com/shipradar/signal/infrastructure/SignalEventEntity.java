package com.shipradar.signal.infrastructure;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.signal.domain.SignalType;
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

/** An outside event that can raise risk. */
@Entity
@Table(name = "signal_event")
class SignalEventEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @Enumerated(EnumType.STRING)
    SignalType type;

    String source;

    String externalId;

    Double severity;

    String title;

    Double lat;

    Double lon;

    String relatedLocode;

    String relatedChokepoint;

    Instant validFrom;

    Instant validTo;

    @JdbcTypeCode(SqlTypes.JSON)
    Map<String, Object> payload;

    @Enumerated(EnumType.STRING)
    DataOrigin dataOrigin;
}
