package com.shipradar.risk.infrastructure;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.risk.domain.RiskLevel;
import com.shipradar.risk.domain.Scorer;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Insert-only: every row is history. */
@Entity
@Immutable
@Table(name = "risk_score")
class RiskScoreEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    Integer mmsi;

    Instant scoredAt;

    Double riskScore;

    @Enumerated(EnumType.STRING)
    RiskLevel riskLevel;

    @JdbcTypeCode(SqlTypes.JSON)
    Map<String, Double> components;

    String topReason;

    Double etaHours;

    Double delayHours;

    Double remainingNm;

    @JdbcTypeCode(SqlTypes.JSON)
    List<String> etaReasons = List.of();

    @Enumerated(EnumType.STRING)
    DataOrigin etaModelOrigin;

    Boolean anomalyFlag;

    @JdbcTypeCode(SqlTypes.JSON)
    List<String> anomalyReasons;

    @Enumerated(EnumType.STRING)
    Scorer scorer;

    String modelVersion;

    @Enumerated(EnumType.STRING)
    DataOrigin dataOrigin;
}
