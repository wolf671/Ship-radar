package com.shipradar.port.infrastructure;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/** Read-only: rows come from migrations. Read the area with AnchorageRepository.findAreas. */
@Entity
@Immutable
@Table(name = "anchorage")
class AnchorageEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    String portLocode;

    String name;

    String source;
}
