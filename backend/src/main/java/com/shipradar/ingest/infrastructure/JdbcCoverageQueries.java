package com.shipradar.ingest.infrastructure;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.common.infrastructure.Rows;
import com.shipradar.ingest.api.CoverageArea;
import com.shipradar.ingest.api.CoverageSource;
import com.shipradar.ingest.application.CoverageQueries;
import com.shipradar.ingest.domain.Area;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcCoverageQueries implements CoverageQueries {

    private static final List<Area> AREAS = Stream.concat(Area.WATCHED.stream(), Stream.of(Area.BALTIC)).toList();

    private record Ship(double lat, double lon, Instant ts, boolean recent, String source, DataOrigin origin) {
    }

    private final JdbcClient jdbc;

    JdbcCoverageQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<CoverageArea> areas() {
        List<Ship> ships = jdbc.sql("""
                SELECT l.lat, l.lon, l.ts, l.ts > now() - interval '30 minutes' AS recent, l.position_origin,
                       coalesce(v.position_source, 'digitraffic') AS source
                FROM v_vessel_latest l JOIN vessel v USING (mmsi)
                WHERE l.position_origin IN ('LIVE_DIGITRAFFIC', 'LIVE_OTHER', 'SIMULATED')
                """)
                .query((rs, row) -> new Ship(rs.getDouble("lat"), rs.getDouble("lon"), Rows.instant(rs, "ts"),
                        rs.getBoolean("recent"), rs.getString("source"), Rows.origin(rs, "position_origin")))
                .list();
        return AREAS.stream().map(area -> coverage(area,
                ships.stream().filter(ship -> area.contains(ship.lat(), ship.lon())).toList())).toList();
    }

    private static CoverageArea coverage(Area area, List<Ship> ships) {
        List<Ship> live = ships.stream().filter(ship -> ship.origin() != DataOrigin.SIMULATED).toList();
        Map<CoverageSource, Long> counts = live.stream().filter(Ship::recent)
                .collect(Collectors.groupingBy(ship -> new CoverageSource(ship.source(), 0, ship.origin()),
                        Collectors.counting()));
        List<CoverageSource> sources = counts.entrySet().stream()
                .map(e -> new CoverageSource(e.getKey().source(), e.getValue().intValue(), e.getKey().dataOrigin()))
                .sorted(Comparator.comparingInt(CoverageSource::ships).reversed().thenComparing(CoverageSource::source))
                .toList();
        return new CoverageArea(area.id(), area.name(),
                List.of(area.minLon(), area.minLat(), area.maxLon(), area.maxLat()),
                sources.stream().mapToInt(CoverageSource::ships).sum(), ships.size() - live.size(), sources,
                live.stream().map(Ship::ts).max(Comparator.naturalOrder()).orElse(null));
    }
}
