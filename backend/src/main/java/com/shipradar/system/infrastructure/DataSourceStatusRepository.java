package com.shipradar.system.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;

interface DataSourceStatusRepository extends JpaRepository<DataSourceStatusEntity, String> {
}
