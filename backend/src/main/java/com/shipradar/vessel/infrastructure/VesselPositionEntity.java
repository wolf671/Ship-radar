package com.shipradar.vessel.infrastructure;

import com.shipradar.common.domain.DataOrigin;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** For reading. Identity keys rule out JDBC batching, so write positions in bulk with JdbcClient. */
@Entity
@Table(name = "vessel_position")
class VesselPositionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    Integer mmsi;

    Instant ts;

    Double lat;

    Double lon;

    Double sog;

    Double cog;

    Integer heading;

    Integer navStatus;

    @Enumerated(EnumType.STRING)
    DataOrigin dataOrigin;
}
