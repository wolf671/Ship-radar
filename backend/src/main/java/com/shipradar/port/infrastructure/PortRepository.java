package com.shipradar.port.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;

interface PortRepository extends JpaRepository<PortEntity, String> {
}
