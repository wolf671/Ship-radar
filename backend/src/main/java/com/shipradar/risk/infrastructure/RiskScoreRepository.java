package com.shipradar.risk.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;

interface RiskScoreRepository extends JpaRepository<RiskScoreEntity, Long> {
}
