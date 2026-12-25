package com.shipradar.risk.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;

interface ModelRegistryRepository extends JpaRepository<ModelRegistryEntity, String> {
}
