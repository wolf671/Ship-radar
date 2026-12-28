package com.shipradar.ingest.infrastructure;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.ingest.application.IngestStore;
import com.shipradar.ingest.application.PortCall;
import com.shipradar.ingest.domain.PositionReport;
import com.shipradar.ingest.domain.VesselStatic;
import com.shipradar.ingest.domain.VoyageState;
import com.shipradar.system.application.DataSourceStatusPort;
import com.shipradar.vessel.domain.VoyageStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Plain JDBC, because identity keys rule out batching through Hibernate. */
@Repository
class JdbcIngestStore implements IngestStore {

    private final JdbcTemplate template;
    private final JdbcClient jdbc;
    private final DataSourceStatusPort status;

    JdbcIngestStore(JdbcTemplate template, JdbcClient jdbc, DataSourceStatusPort status) {
        this.template = template;
        this.jdbc = jdbc;
        this.status = status;
    }

    @Override
    public List<PositionReport> savePositions(List<PositionReport> positions) {
        List<PositionReport> added = new ArrayList<>(insert(
                positions.stream().filter(p -> p.origin() != DataOrigin.LIVE_OTHER).toList()));
        added.addAll(savePerFiveMinutes(positions.stream().filter(p -> p.origin() == DataOrigin.LIVE_OTHER).toList()));

        template.batchUpdate("""
                INSERT INTO vessel (mmsi, data_origin, position_source, last_seen_at) VALUES (?, ?, ?, ?)
                ON CONFLICT (mmsi) DO UPDATE SET data_origin = EXCLUDED.data_origin,
                    position_source = EXCLUDED.position_source, last_seen_at = EXCLUDED.last_seen_at
                WHERE vessel.last_seen_at IS NULL OR vessel.last_seen_at < EXCLUDED.last_seen_at
                """, newest(added).stream()
                        .map(p -> new Object[] {p.mmsi(), p.origin().name(), p.source(), time(p.ts())}).toList());
        return added;
    }

    private static Collection<PositionReport> newest(List<PositionReport> positions) {
        Map<Integer, PositionReport> newest = new HashMap<>();
        positions.forEach(p -> newest.merge(p.mmsi(), p, (a, b) -> a.ts().isAfter(b.ts()) ? a : b));
        return newest.values();
    }

    private List<PositionReport> insert(List<PositionReport> positions) {
        int[] counts = template.batchUpdate("""
                INSERT INTO vessel_position (mmsi, ts, lat, lon, sog, cog, heading, nav_status, data_origin)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT (mmsi, ts) DO NOTHING
                """, positions.stream().map(p -> new Object[] {p.mmsi(), time(p.ts()), p.lat(), p.lon(), p.sog(),
                        p.cog(), p.heading(), p.navStatus(), p.origin().name()}).toList());
        return IntStream.range(0, counts.length).filter(i -> counts[i] > 0).mapToObj(positions::get).toList();
    }

    /**
     * One row per ship and 5 minutes, which moves with the ship until the next 5 minutes begin. So the history stays small
     * and the map stays current. A position that is not newer than what any provider sent changes nothing.
     */
    private List<PositionReport> savePerFiveMinutes(List<PositionReport> positions) {
        List<PositionReport> latest = List.copyOf(newest(positions));
        int[] moved = template.batchUpdate("""
                UPDATE vessel_position SET ts = ?, lat = ?, lon = ?, sog = ?, cog = ?, heading = ?, nav_status = ?,
                    position_source = ?
                WHERE mmsi = ? AND data_origin = 'LIVE_OTHER' AND ts >= date_bin('5 minutes', ?::timestamptz, 'epoch') AND ts < ?
                  AND NOT EXISTS (SELECT FROM vessel_position n WHERE n.mmsi = ? AND n.ts >= ?)
                """, latest.stream().map(p -> new Object[] {time(p.ts()), p.lat(), p.lon(), p.sog(), p.cog(), p.heading(),
                        p.navStatus(), p.source(), p.mmsi(), time(p.ts()), time(p.ts()), p.mmsi(), time(p.ts())}).toList());
        // Nothing to insert after an update: the moved row itself is now as new as the position
        int[] inserted = template.batchUpdate("""
                INSERT INTO vessel_position (mmsi, ts, lat, lon, sog, cog, heading, nav_status, data_origin, position_source)
                SELECT ?, ?, ?, ?, ?::float8, ?::float8, ?::int, ?::int, ?, ?
                WHERE NOT EXISTS (SELECT FROM vessel_position n WHERE n.mmsi = ? AND n.ts >= ?)
                """, latest.stream().map(p -> new Object[] {p.mmsi(), time(p.ts()), p.lat(), p.lon(), p.sog(), p.cog(),
                        p.heading(), p.navStatus(), p.origin().name(), p.source(), p.mmsi(), time(p.ts())}).toList());
        return IntStream.range(0, latest.size()).filter(i -> moved[i] > 0 || inserted[i] > 0).mapToObj(latest::get).toList();
    }

    @Override
    public void saveVessels(Collection<VesselStatic> vessels) {
        replaceVessels(vessels.stream().filter(v -> v.origin() != DataOrigin.LIVE_OTHER).toList());
        completeVessels(vessels.stream().filter(v -> v.origin() == DataOrigin.LIVE_OTHER).toList());
    }

    /**
     * Open Waters AIS collects from many receivers, and not every message has every field. So a missing one keeps its value.
     * A ship that another provider heard in the last hour keeps the data of that provider.
     */
    private void completeVessels(Collection<VesselStatic> vessels) {
        template.batchUpdate("""
                INSERT INTO vessel AS v (mmsi, imo, name, call_sign, ship_type, length_m, width_m, draught_m,
                                         destination_raw, reported_eta, data_origin, position_source)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (mmsi) DO UPDATE SET imo = coalesce(EXCLUDED.imo, v.imo), name = coalesce(EXCLUDED.name, v.name),
                    call_sign = coalesce(EXCLUDED.call_sign, v.call_sign), ship_type = coalesce(EXCLUDED.ship_type, v.ship_type),
                    length_m = coalesce(EXCLUDED.length_m, v.length_m), width_m = coalesce(EXCLUDED.width_m, v.width_m),
                    draught_m = coalesce(EXCLUDED.draught_m, v.draught_m),
                    destination_raw = coalesce(EXCLUDED.destination_raw, v.destination_raw),
                    reported_eta = coalesce(EXCLUDED.reported_eta, v.reported_eta),
                    data_origin = EXCLUDED.data_origin, position_source = coalesce(v.position_source, EXCLUDED.position_source)
                WHERE (v.data_origin = 'LIVE_OTHER' OR v.last_seen_at IS NULL OR v.last_seen_at < now() - interval '1 hour')
                  AND (v.imo, v.name, v.call_sign, v.ship_type, v.length_m, v.width_m, v.draught_m, v.destination_raw,
                       v.reported_eta, v.data_origin)
                    IS DISTINCT FROM (coalesce(EXCLUDED.imo, v.imo), coalesce(EXCLUDED.name, v.name),
                       coalesce(EXCLUDED.call_sign, v.call_sign), coalesce(EXCLUDED.ship_type, v.ship_type),
                       coalesce(EXCLUDED.length_m, v.length_m), coalesce(EXCLUDED.width_m, v.width_m),
                       coalesce(EXCLUDED.draught_m, v.draught_m), coalesce(EXCLUDED.destination_raw, v.destination_raw),
                       coalesce(EXCLUDED.reported_eta, v.reported_eta), EXCLUDED.data_origin)
                """, vessels.stream().map(v -> new Object[] {v.mmsi(), v.imo(), v.name(), v.callSign(), v.shipType(),
                        v.lengthM(), v.widthM(), v.draughtM(), v.destination(), time(v.reportedEta()),
                        v.origin().name(), v.source()}).toList());
    }

    private void replaceVessels(Collection<VesselStatic> vessels) {
        // Providers repeat the same data every few minutes, so unchanged rows are left alone
        template.batchUpdate("""
                INSERT INTO vessel AS v (mmsi, imo, name, call_sign, ship_type, length_m, width_m, draught_m,
                                         destination_raw, reported_eta, data_origin)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (mmsi) DO UPDATE SET imo = EXCLUDED.imo, name = EXCLUDED.name,
                    call_sign = EXCLUDED.call_sign, ship_type = EXCLUDED.ship_type, length_m = EXCLUDED.length_m,
                    width_m = EXCLUDED.width_m, draught_m = EXCLUDED.draught_m,
                    destination_raw = EXCLUDED.destination_raw, reported_eta = EXCLUDED.reported_eta,
                    data_origin = EXCLUDED.data_origin
                WHERE (v.imo, v.name, v.call_sign, v.ship_type, v.length_m, v.width_m, v.draught_m,
                       v.destination_raw, v.reported_eta, v.data_origin)
                    IS DISTINCT FROM (EXCLUDED.imo, EXCLUDED.name, EXCLUDED.call_sign, EXCLUDED.ship_type,
                       EXCLUDED.length_m, EXCLUDED.width_m, EXCLUDED.draught_m, EXCLUDED.destination_raw,
                       EXCLUDED.reported_eta, EXCLUDED.data_origin)
                """, vessels.stream().map(v -> new Object[] {v.mmsi(), v.imo(), v.name(), v.callSign(), v.shipType(),
                        v.lengthM(), v.widthM(), v.draughtM(), v.destination(), time(v.reportedEta()),
                        v.origin().name()}).toList());
    }

    @Override
    public List<VoyageState> voyageStates(Collection<Integer> mmsis) {
        return jdbc.sql("""
                SELECT v.mmsi, v.destination_raw, v.reported_eta, v.data_origin, p.ts, p.lat, p.lon, p.sog,
                       y.id, y.dest_locode, y.status, y.reported_eta AS voyage_eta,
                       fn_vessel_time(v.data_origin, y.actual_arrival) AS actual_arrival
                FROM vessel v
                LEFT JOIN LATERAL (SELECT * FROM vessel_position WHERE mmsi = v.mmsi ORDER BY ts DESC LIMIT 1) p ON true
                LEFT JOIN LATERAL (SELECT * FROM voyage WHERE mmsi = v.mmsi ORDER BY started_at DESC, created_at DESC
                                   LIMIT 1) y ON true
                WHERE v.mmsi IN (:mmsis) AND (v.destination_raw IS NOT NULL OR y.id IS NOT NULL)
                """).param("mmsis", mmsis).query(JdbcIngestStore::voyageState).list();
    }

    private static VoyageState voyageState(ResultSet rs, int row) throws SQLException {
        UUID id = rs.getObject("id", UUID.class);
        VoyageState.Voyage latest = id == null ? null : new VoyageState.Voyage(id, rs.getString("dest_locode"),
                VoyageStatus.valueOf(rs.getString("status")), instant(rs, "voyage_eta"), instant(rs, "actual_arrival"));
        return new VoyageState(rs.getInt("mmsi"), rs.getString("destination_raw"), instant(rs, "reported_eta"),
                DataOrigin.valueOf(rs.getString("data_origin")), instant(rs, "ts"), rs.getObject("lat", Double.class),
                rs.getObject("lon", Double.class), rs.getObject("sog", Double.class), latest);
    }

    @Override
    public boolean inPort(String locode, double lat, double lon, double radiusKm) {
        return jdbc.sql("""
                WITH here AS (SELECT ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography AS geom)
                SELECT EXISTS (SELECT FROM port, here
                               WHERE locode = :locode AND ST_DWithin(port.geom, here.geom, :metres))
                    OR EXISTS (SELECT FROM anchorage, here
                               WHERE port_locode = :locode AND ST_Intersects(anchorage.geom, here.geom))
                """).param("lat", lat).param("lon", lon).param("locode", locode).param("metres", radiusKm * 1000)
                .query(Boolean.class).single();
    }

    @Override
    public void openVoyage(VoyageState state, String destLocode) {
        VoyageState.Voyage previous = state.latest();
        String origin = previous != null && previous.status() == VoyageStatus.ARRIVED ? previous.destLocode() : null;
        jdbc.sql("""
                INSERT INTO voyage (mmsi, origin_locode, dest_locode, started_at, reported_eta, status, data_origin,
                                    position_source)
                VALUES (?, ?, ?, ?, ?, 'UNDERWAY', ?, (SELECT position_source FROM vessel WHERE mmsi = ? AND data_origin = 'LIVE_OTHER'))
                """).params(Arrays.asList(state.mmsi(), origin, destLocode, time(state.ts()), time(state.reportedEta()),
                        state.origin().name(), state.mmsi())).update();
    }

    @Override
    public void closeVoyage(UUID id, VoyageStatus status, Instant arrival) {
        jdbc.sql("UPDATE voyage SET status = ?, actual_arrival = ? WHERE id = ?")
                .params(Arrays.asList(status.name(), time(arrival), id)).update();
    }

    @Override
    public void updateVoyageEta(UUID id, Instant eta) {
        jdbc.sql("UPDATE voyage SET reported_eta = ? WHERE id = ?").params(Arrays.asList(time(eta), id)).update();
    }

    @Override
    public int savePortCalls(String source, DataOrigin origin, List<PortCall> calls) {
        int[] counts = template.batchUpdate("""
                INSERT INTO port_call AS c (source, source_id, mmsi, imo, port_locode, eta, ata, etd, atd, eta_source,
                                            ata_source, raw, data_origin)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?)
                ON CONFLICT (source, source_id) DO UPDATE SET mmsi = EXCLUDED.mmsi, imo = EXCLUDED.imo,
                    port_locode = EXCLUDED.port_locode, eta = EXCLUDED.eta, ata = EXCLUDED.ata, etd = EXCLUDED.etd,
                    atd = EXCLUDED.atd, eta_source = EXCLUDED.eta_source, ata_source = EXCLUDED.ata_source,
                    raw = EXCLUDED.raw, data_origin = EXCLUDED.data_origin
                WHERE c.raw IS DISTINCT FROM EXCLUDED.raw
                """, calls.stream().map(c -> new Object[] {source, c.sourceId(), c.mmsi(), c.imo(), c.portLocode(),
                        time(c.eta()), time(c.ata()), time(c.etd()), time(c.atd()), c.etaSource(), c.ataSource(),
                        c.raw(), origin.name()}).toList());
        return IntStream.of(counts).sum();
    }

    @Override
    public void recordSuccess(String source, int records) {
        status.recordSuccess(source, records);
    }

    @Override
    public void recordError(String source, String error, Instant at) {
        status.recordError(source, error, at);
    }

    @Override
    public long purgePositions(int hours) {
        return jdbc.sql("SELECT fn_purge_old_positions(?)").param(hours).query(Long.class).single();
    }

    private static Timestamp time(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
