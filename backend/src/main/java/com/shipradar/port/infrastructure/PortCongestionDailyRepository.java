package com.shipradar.port.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;

interface PortCongestionDailyRepository extends JpaRepository<PortCongestionDailyEntity, PortCongestionDailyEntity.Key> {
}
