package com.shipradar.port.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;

interface ChokepointRepository extends JpaRepository<ChokepointEntity, String> {
}
