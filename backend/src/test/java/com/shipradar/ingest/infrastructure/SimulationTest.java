package com.shipradar.ingest.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.shipradar.ingest.domain.AisNormalizer;
import com.shipradar.ingest.domain.PositionReport;
import com.shipradar.ingest.domain.SimClock;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class SimulationTest {

    private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");
    /** One real minute is ten simulated ones. */
    private static final SimClock CLOCK = new SimClock(NOW, NOW, 10);
    private static final Map<String, Simulation.Route> ROUTES =
            SimulatorProvider.readRoutes(Path.of("../data/replay/sim_routes.json"), new JsonMapper());

    private final Simulation simulation = new Simulation(ROUTES, CLOCK, 42);

    @Test
    void theSameSeedGivesTheSameTrack() {
        Simulation same = new Simulation(ROUTES, CLOCK, 42);
        Simulation other = new Simulation(ROUTES, CLOCK, 43);
        for (Simulation.Ship ship : Simulation.FLEET) {
            assertThat(track(same, ship)).isEqualTo(track(simulation, ship));
            assertThat(same.vessel(ship, NOW)).isEqualTo(simulation.vessel(ship, NOW));
            assertThat(track(other, ship)).isNotEqualTo(track(simulation, ship));
        }
    }

    @Test
    void vesselsMoveAsFastAsTheyReportOnTheSimulatedClock() {
        List<PositionReport> track = track(simulation, ship(Simulation.Behaviour.SAIL));
        double sailed = 0;
        double reported = 0;
        for (int i = 1; i < track.size(); i++) {
            PositionReport a = track.get(i - 1);
            PositionReport b = track.get(i);
            sailed += SeaRoute.distance(new double[] {a.lon(), a.lat()}, new double[] {b.lon(), b.lat()});
            reported += b.sog() * Duration.between(CLOCK.at(a.ts()), CLOCK.at(b.ts())).toSeconds() / 3600;
        }
        assertThat(sailed / reported).isBetween(0.95, 1.05);
    }

    @Test
    void everyReportIsUsable() {
        for (Simulation.Ship ship : Simulation.FLEET) {
            // More than a full round trip of the longest route
            for (Instant at = NOW; at.isBefore(NOW.plus(Duration.ofDays(3))); at = at.plus(Duration.ofMinutes(7))) {
                Optional<PositionReport> report = simulation.position(ship, at);
                Instant sentAt = at;
                report.ifPresent(r -> assertThat(AisNormalizer.position(r, sentAt)).contains(r));
            }
        }
    }

    @Test
    void oneVesselSlowsDownNearBabElMandeb() {
        List<PositionReport> track = track(simulation, ship(Simulation.Behaviour.SLOW_DOWN));
        List<PositionReport> slow = track.stream().filter(p -> p.sog() < 4).toList();
        assertThat(slow).hasSizeGreaterThan(20).hasSizeLessThan(track.size());
        assertThat(slow).allSatisfy(p -> assertThat(
                SeaRoute.distance(new double[] {p.lon(), p.lat()}, new double[] {43.3, 12.7})).isLessThan(45));

        // Every minute of a slowdown counts as one, whenever the simulator starts
        for (int start = 0; start < 120; start++) {
            Instant now = NOW.plus(Duration.ofMinutes(start));
            double sog = simulation.position(ship(Simulation.Behaviour.SLOW_DOWN), now).orElseThrow().sog();
            if (sog < 4) {
                // The last 6 simulated hours, one position per simulated minute
                double mean = IntStream.range(0, 360).mapToDouble(minutes -> simulation.position(
                        ship(Simulation.Behaviour.SLOW_DOWN), now.minusSeconds(6L * minutes)).orElseThrow().sog())
                        .average().orElseThrow();
                assertThat(1 - sog / mean).as("after %d minutes", start).isGreaterThan(0.5);
            }
        }
    }

    @Test
    void theSlowVesselIsLaterThanItsCrewReports() {
        Simulation.Ship ship = ship(Simulation.Behaviour.SLOW_DOWN);
        double length = ROUTES.get(ship.route()).line().length();
        for (int minute = 0; minute < 120; minute++) {
            Instant at = NOW.plus(Duration.ofMinutes(minute));
            double reportedHours = Duration.between(CLOCK.at(at), simulation.vessel(ship, at).reportedEta()).toMinutes() / 60.0;
            // From the strait it is at most the whole route. 17 knots is the fastest normal speed
            assertThat(reportedHours).as("after %d minutes", minute).isPositive().isLessThan(length / 12);
        }
        // Within one cycle, which is from 6 to 12 o'clock on the simulated clock
        assertThat(simulation.vessel(ship, NOW.minusSeconds(1400)).reportedEta())
                .as("the crew does not touch it").isEqualTo(simulation.vessel(ship, NOW.plusSeconds(700)).reportedEta());
    }

    @Test
    void threeVesselsQueueInTheNhavaShevaAnchorage() {
        List<Simulation.Ship> queue = Simulation.FLEET.stream()
                .filter(ship -> ship.behaviour() == Simulation.Behaviour.QUEUE).toList();
        assertThat(queue).hasSize(3).allSatisfy(ship -> assertThat(track(simulation, ship)).allSatisfy(p -> {
            // The rectangle in 0012-demo-seed.sql
            assertThat(p.lon()).isBetween(72.70, 72.80);
            assertThat(p.lat()).isBetween(18.80, 18.90);
            assertThat(p.sog()).isLessThan(0.5);
        }));
    }

    @Test
    void oneVesselIsSilentFor40Minutes() {
        Simulation.Ship ship = ship(Simulation.Behaviour.AIS_GAP);
        // Whenever the simulator starts, the last 3 simulated hours of its history hold one complete gap
        for (int start = 0; start < 120; start++) {
            Instant now = NOW.plus(Duration.ofMinutes(start));
            Instant previous = null;
            Duration longest = Duration.ZERO;
            for (Instant at : SimulatorProvider.history(now, 10)) {
                if (at.isAfter(now.minus(Duration.ofMinutes(18))) && simulation.position(ship, at).isPresent()) {
                    Duration silence = previous == null ? Duration.ZERO
                            : Duration.between(CLOCK.at(previous), CLOCK.at(at));
                    longest = silence.compareTo(longest) > 0 ? silence : longest;
                    previous = at;
                }
            }
            assertThat(longest).as("start at %s", now).isBetween(Duration.ofMinutes(40), Duration.ofMinutes(41));
        }
        assertThat(track(simulation, ship(Simulation.Behaviour.SAIL))).hasSize(120);
    }

    @Test
    void theStorySlowsTheVesselDownOnceBeforeTheStrait() {
        Simulation demo = new Simulation(ROUTES, CLOCK, 42, new Simulation.Story(NOW, NOW.plusSeconds(120)));
        Simulation.Ship ship = ship(Simulation.Behaviour.SLOW_DOWN);
        for (int minute = -360; minute < 0; minute++) {
            assertThat(demo.position(ship, NOW.plusSeconds(60L * minute)).orElseThrow().sog()).isGreaterThan(11);
        }
        for (int minute = 0; minute < 240; minute++) {
            assertThat(demo.position(ship, NOW.plusSeconds(60L * minute)).orElseThrow().sog()).isLessThan(4);
        }
        PositionReport slow = demo.position(ship, NOW).orElseThrow();
        assertThat(SeaRoute.distance(new double[] {slow.lon(), slow.lat()}, new double[] {43.3, 12.7})).isBetween(10.0, 45.0);

        // HIGH needs a predicted delay of about 10 hours here. The ETA model trusts the crew more than this simple estimate
        double knots = IntStream.range(1, 361).mapToDouble(minute ->
                demo.position(ship, NOW.minusSeconds(60L * minute)).orElseThrow().sog()).average().orElseThrow();
        SeaRoute line = ROUTES.get(ship.route()).line();
        double hoursLeft = (line.length() - line.closestTo(12.7, 43.3) + 20) / knots;
        double reported = Duration.between(CLOCK.at(NOW), demo.vessel(ship, NOW).reportedEta()).toMinutes() / 60.0;
        assertThat(reported).isPositive();
        assertThat(hoursLeft - reported).isBetween(26.0, 30.0);
    }

    @Test
    void theStoryBringsThreeVesselsToTheAnchorage() {
        Instant queue = NOW.plusSeconds(120);
        Simulation demo = new Simulation(ROUTES, CLOCK, 42, new Simulation.Story(NOW, queue));
        for (Simulation.Ship ship : Simulation.FLEET.stream()
                .filter(s -> s.behaviour() == Simulation.Behaviour.QUEUE).toList()) {
            PositionReport last = demo.position(ship, queue.minusSeconds(364 * 60)).orElseThrow();
            for (Instant at = queue.minusSeconds(360 * 60); at.isBefore(queue.plusSeconds(600)); at = at.plusSeconds(4)) {
                PositionReport p = demo.position(ship, at).orElseThrow();
                if (at.isBefore(queue.minusSeconds(60))) {
                    assertThat(p.sog()).isGreaterThan(11);
                } else if (!at.isBefore(queue)) {
                    assertThat(p.sog()).isLessThan(0.5);
                    assertThat(p.lon()).isBetween(72.70, 72.80);
                    assertThat(p.lat()).isBetween(18.80, 18.90);
                }
                double sailed = SeaRoute.distance(new double[] {last.lon(), last.lat()}, new double[] {p.lon(), p.lat()});
                assertThat(sailed).as("no jump at %s", at).isLessThan(at.equals(queue.minusSeconds(360 * 60)) ? 15 : 0.5);
                last = p;
            }
        }
    }

    private static Simulation.Ship ship(Simulation.Behaviour behaviour) {
        return Simulation.FLEET.stream().filter(ship -> ship.behaviour() == behaviour).findFirst().orElseThrow();
    }

    /** One report per minute over the last two hours. */
    private static List<PositionReport> track(Simulation simulation, Simulation.Ship ship) {
        List<PositionReport> track = new ArrayList<>();
        for (int minute = 120; minute > 0; minute--) {
            simulation.position(ship, NOW.minus(Duration.ofMinutes(minute))).ifPresent(track::add);
        }
        return track;
    }
}
