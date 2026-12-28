package com.shipradar.ingest.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.shipradar.DatabaseTest;
import com.shipradar.common.domain.DataOrigin;
import com.shipradar.ingest.application.AisSink;
import com.shipradar.ingest.application.IngestProperties;
import com.shipradar.ingest.application.IngestStore;
import com.shipradar.ingest.domain.AisNormalizer;
import com.shipradar.ingest.domain.DestinationMatcher;
import com.shipradar.ingest.domain.PositionReport;
import com.shipradar.ingest.domain.SimClock;
import com.shipradar.ingest.domain.VesselStatic;
import com.shipradar.risk.application.FeatureBuilder;
import com.shipradar.risk.application.FeatureBuilder.Candidate;
import com.shipradar.risk.domain.VesselFeatures;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Distances, speeds and hours that contradict each other mean that one of them is wrong. */
@DatabaseTest
@Transactional
class DistanceSanityTest {

    private static final int SPEEDUP = 10;
    private static final Instant NOW = Instant.now().minusSeconds(20).truncatedTo(ChronoUnit.SECONDS);
    private static final Instant SIMULATED = Instant.parse("2027-01-10T00:00:00Z");
    private static final Path DATA = Path.of("../data/replay");
    private static final Map<String, Simulation.Route> ROUTES =
            SimulatorProvider.readRoutes(DATA.resolve(SimulatorProvider.ROUTES_FILE), new JsonMapper());

    @Autowired
    private IngestStore store;

    @Autowired
    private FeatureBuilder builder;

    @Autowired
    private DestinationMatcher destinations;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void everyDemoVoyageStartsWithABelievableDistance() {
        int voyages = 0;
        for (Simulation.Ship ship : Simulation.FLEET) {
            for (Instant start : voyageStarts(ship)) {
                SimClock clock = new SimClock(NOW, start, SPEEDUP);
                check(ship, new Simulation(ROUTES, clock, 42), clock);
                voyages++;
            }
        }
        // 8 ships in both directions, the slow one, and three at anchor
        assertThat(voyages).isEqualTo(20);
    }

    @Test
    void soDoTheVoyagesOfTheDemoStory() {
        SimClock clock = new SimClock(NOW, SIMULATED, SPEEDUP);
        // Two and a half simulated days before the incidents
        Simulation story = new Simulation(ROUTES, clock, 42,
                new Simulation.Story(NOW.plus(Duration.ofHours(6)), NOW.plus(Duration.ofHours(6))));
        for (Simulation.Ship ship : Simulation.FLEET) {
            if (ship.behaviour() == Simulation.Behaviour.QUEUE || ship.behaviour() == Simulation.Behaviour.SLOW_DOWN) {
                check(ship, story, clock);
            }
        }
    }

    @Test
    void realVesselsAreNeverCloserThanTheStraightLine() throws Exception {
        List<PositionReport> positions = new ArrayList<>();
        Map<Integer, VesselStatic> vessels = new LinkedHashMap<>();
        IngestProperties properties = new IngestProperties(List.of(), "auto", 100, 5, DATA.toString(), null,
                new IngestProperties.Replay(1000, false), null, null, null);
        new ReplayProvider(properties, new JsonMapper())
                .play(DATA.resolve("digitraffic-sample.jsonl"), new AisSink() {
                    @Override
                    public void position(PositionReport report) {
                        AisNormalizer.position(report, Instant.now()).ifPresent(positions::add);
                    }

                    @Override
                    public void vessel(VesselStatic vessel) {
                        AisNormalizer.vessel(vessel).ifPresent(v -> vessels.put(v.mmsi(), v));
                    }
                });
        store.saveVessels(vessels.values());
        store.savePositions(positions);
        for (VesselStatic vessel : vessels.values()) {
            openVoyage(vessel);
        }
        assertThat(knownDistances(vessels)).as("Helsinki twice and Rauma").isEqualTo(3);

        // Few of them name a port that we know, so send all of them to every port
        int known = 0;
        for (String port : jdbc.sql("SELECT locode FROM port").query(String.class).list()) {
            for (int mmsi : vessels.keySet()) {
                jdbc.sql("DELETE FROM voyage WHERE mmsi = ?").param(mmsi).update();
                store.voyageStates(List.of(mmsi)).forEach(state -> store.openVoyage(state, port));
            }
            known += knownDistances(vessels);
        }
        assertThat(known).isGreaterThan(100);
    }

    private int knownDistances(Map<Integer, VesselStatic> vessels) {
        int known = 0;
        for (Candidate candidate : builder.candidates()) {
            VesselFeatures f = candidate.features();
            if (vessels.containsKey(f.mmsi()) && f.destLocode() != null && f.remainingNm() != null) {
                assertThat(f.remainingNm()).as("%s", f).isGreaterThanOrEqualTo(straightLine(f, f.destLocode()));
                known++;
            }
        }
        return known;
    }

    private void check(Simulation.Ship ship, Simulation simulation, SimClock clock) {
        jdbc.sql("""
                UPDATE app_config SET value = jsonb_build_object('real', :real::timestamptz, 'simulated', :simulated::timestamptz,
                                                                 'speedup', :speedup::int) WHERE key = 'sim.clock'
                """).param("real", clock.real().atOffset(ZoneOffset.UTC))
                .param("simulated", clock.simulated().atOffset(ZoneOffset.UTC)).param("speedup", SPEEDUP).update();
        for (String table : List.of("voyage", "vessel_position", "vessel")) {
            jdbc.sql("DELETE FROM " + table + " WHERE mmsi = ?").param(ship.mmsi()).update();
        }
        VesselStatic vessel = simulation.vessel(ship, NOW);
        List<PositionReport> track = new ArrayList<>();
        SimulatorProvider.history(NOW, SPEEDUP).stream().filter(at -> at.isAfter(NOW.minus(Duration.ofHours(1))))
                .forEach(at -> simulation.position(ship, at).ifPresent(track::add));
        store.saveVessels(List.of(vessel));
        store.savePositions(track);
        boolean moving = track.getLast().navStatus() == 0;
        String destination = moving ? openVoyage(vessel) : destinations.match(vessel.destination());

        Candidate candidate = builder.candidates().stream().filter(c -> c.features().mmsi() == ship.mmsi()).findFirst()
                .orElseThrow();
        VesselFeatures f = candidate.features();
        String name = ship.name() + " to " + destination;
        assertThat(candidate.remainingNm()).as(name).isNotNull()
                .isGreaterThanOrEqualTo(straightLine(f, destination));
        assertThat(f.impliedSpeedKn()).as("%s: over 50 kn is an anomaly", name).isLessThan(25);
        if (moving) {
            assertThat(f.sog()).as(name).isBetween(2.0, 18.0);
            assertThat(f.remainingNm()).as(name).isEqualTo(candidate.remainingNm());
            if (f.sog() > 10) {
                assertThat(f.remainingNm() / f.sog()).as("%s: hours", name)
                        .isEqualTo(f.reportedEtaHours(), within(0.3 * f.reportedEtaHours()));
            }
        }
    }

    /** Simulated times within an hour after a ship leaves for another port. Any time for ships that never do. */
    private static List<Instant> voyageStarts(Simulation.Ship ship) {
        if (ship.behaviour() == Simulation.Behaviour.QUEUE || ship.behaviour() == Simulation.Behaviour.SLOW_DOWN) {
            return List.of(SIMULATED.plus(Duration.ofMinutes(30)));
        }
        Simulation simulation = new Simulation(ROUTES, new SimClock(SIMULATED, SIMULATED, 1), 42);
        List<Instant> starts = new ArrayList<>();
        String last = simulation.vessel(ship, SIMULATED).destination();
        for (Instant at = SIMULATED; starts.size() < 2; at = at.plus(Duration.ofMinutes(50))) {
            String destination = simulation.vessel(ship, at).destination();
            if (!destination.equals(last)) {
                starts.add(at);
                last = destination;
            }
        }
        return starts;
    }

    private String openVoyage(VesselStatic vessel) {
        String locode = destinations.match(vessel.destination());
        if (locode != null) {
            store.voyageStates(List.of(vessel.mmsi())).forEach(state -> store.openVoyage(state, locode));
        }
        return locode;
    }

    /** On a sphere, which is up to 0.6% longer than the real distance. */
    private double straightLine(VesselFeatures f, String locode) {
        double[] port = jdbc.sql("SELECT lon, lat FROM port WHERE locode = ?").param(locode)
                .query((rs, row) -> new double[] {rs.getDouble("lon"), rs.getDouble("lat")}).single();
        return SeaRoute.distance(new double[] {f.lon(), f.lat()}, port) * 0.994;
    }
}
