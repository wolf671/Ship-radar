package com.shipradar.vessel.infrastructure;

import com.shipradar.common.domain.DataOrigin;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** created_at and updated_at are left to the database. */
@Entity
@Table(name = "vessel")
class VesselEntity {

    @Id
    Integer mmsi;

    Integer imo;

    String name;

    String callSign;

    Integer shipType;

    @Column(name = "length_m")
    Double lengthM;

    @Column(name = "width_m")
    Double widthM;

    @Column(name = "draught_m")
    Double draughtM;

    String destinationRaw;

    Instant reportedEta;

    @Enumerated(EnumType.STRING)
    DataOrigin dataOrigin;

    Instant lastSeenAt;
}
