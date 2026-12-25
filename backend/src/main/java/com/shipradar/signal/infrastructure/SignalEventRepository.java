package com.shipradar.signal.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;

interface SignalEventRepository extends JpaRepository<SignalEventEntity, Long> {
}
