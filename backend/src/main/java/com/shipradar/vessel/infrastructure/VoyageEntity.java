package com.shipradar.vessel.infrastructure;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.vessel.domain.VoyageStatus;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** One trip of one vessel. */
@Entity
@Table(name = "voyage")
class VoyageEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    UUID id;

    Integer mmsi;

    String originLocode;

    String destLocode;

    Instant startedAt;

    Instant reportedEta;

    Instant predictedEta;

    Instant actualArrival;

    @Enumerated(EnumType.STRING)
    VoyageStatus status;

    @Enumerated(EnumType.STRING)
    DataOrigin dataOrigin;
}
