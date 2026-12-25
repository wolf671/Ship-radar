package com.shipradar.system.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;

interface AppConfigRepository extends JpaRepository<AppConfigEntity, String> {
}
