package com.shipradar.vessel.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;

interface VesselPositionRepository extends JpaRepository<VesselPositionEntity, Long> {
}
