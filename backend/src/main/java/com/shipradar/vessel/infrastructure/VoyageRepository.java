package com.shipradar.vessel.infrastructure;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface VoyageRepository extends JpaRepository<VoyageEntity, UUID> {
}
