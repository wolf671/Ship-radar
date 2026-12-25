package com.shipradar.port.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;

interface PortCallRepository extends JpaRepository<PortCallEntity, Long> {
}
