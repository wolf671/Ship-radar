package com.shipradar.port.infrastructure;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Reference data. */
@Entity
@Table(name = "chokepoint")
class ChokepointEntity {

    @Id
    String id;

    String name;

    String portwatchId;

    Double lat;

    Double lon;

    Double radiusKm;

    String source;
}
