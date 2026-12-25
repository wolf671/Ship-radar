package com.shipradar.vessel.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;

interface VesselRepository extends JpaRepository<VesselEntity, Integer> {
}
