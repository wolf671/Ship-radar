package com.shipradar.port.infrastructure;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface AnchorageRepository extends JpaRepository<AnchorageEntity, Long> {

    @Query(nativeQuery = true, value = """
            SELECT port_locode AS "portLocode", name, source, ST_AsGeoJSON(geom) AS "geoJson"
            FROM anchorage ORDER BY port_locode, name
            """)
    List<Area> findAreas();

    interface Area {

        String getPortLocode();

        String getName();

        String getSource();

        String getGeoJson();
    }
}
