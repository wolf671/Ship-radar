package com.shipradar.ingest.infrastructure;

import com.shipradar.common.domain.DataOrigin;
import com.shipradar.ingest.domain.PositionReport;
import com.shipradar.ingest.domain.VesselStatic;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;

/**
 * The simulated fleet: the 12 vessels of the demo seed. Everything is a function of the seed and the time, so a restart
 * continues where the vessels were and the same input always gives the same track.
 *
 * <p>Vessels cover {@code knots * speedup} of distance but report {@code knots}, as a real ship would. Times are real:
 * the AIS gap lasts 40 minutes on the clock.
 */
final class Simulation {

    static final double SLOW_KNOTS = 3;
    static final Duration GAP = Duration.ofMinutes(40);

    /** Incidents repeat after this time. */
    static final Duration INCIDENT_PERIOD = Duration.ofHours(2);

    /** The mean speed of 6 hours needs it, or a slowdown looks normal. It also holds a complete AIS gap. */
    static final Duration HISTORY = Duration.ofHours(6);

    private static final double DWELL_HOURS = 0.5;
    private static final double[] BAB_EL_MANDEB = {12.7, 43.3};
    private static final double[] NHAVA_SHEVA_ANCHORAGE = {18.85, 72.75};

    // The slow vessel goes back and forth: normal speed, slow into the strait, slow out of it, normal speed.
    // One hour each, so that the mean speed of the last 6 hours stays at least twice the slow speed
    private static final double FAST_HOURS = 0.5;
    private static final double HALF_CYCLE_HOURS = 1;

    /** Time the slow vessel lost before. Its crew never updated the ETA, so it shows a clear delay. */
    private static final double LOST_HOURS = 8;

    /** Where the slow vessel of the demo story is when it slows down, before the strait. */
    private static final double APPROACH_NM = 20;

    /** The crew of the slow vessel promised too much. More than {@link #LOST_HOURS}, so that it turns HIGH without ml too. */
    private static final double STORY_LOST_HOURS = 12;

    /** The vessels of the demo story drop anchor this long after each other. */
    private static final int ANCHOR_SECONDS = 15;

    /** When the incidents of the offline demo happen. Without a story they repeat, or are always there. */
    record Story(Instant slowdown, Instant queue) {
    }

    enum Behaviour {
        SAIL, AIS_GAP, SLOW_DOWN, QUEUE
    }

    record Route(String origin, String destination, SeaRoute line) {
    }

    /** Names and sizes match 0012-demo-seed.sql. */
    record Ship(int mmsi, String name, int type, double length, double width, double draught, String route,
            Behaviour behaviour) {
    }

    static final List<Ship> FLEET = List.of(
            new Ship(999000001, "SIM ARABIAN STAR", 70, 294, 32, 12.5, "salalah-nhava-sheva", Behaviour.SAIL),
            new Ship(999000002, "SIM KUTCH TRADER", 70, 229, 32, 13.0, "jebel-ali-mundra", Behaviour.SAIL),
            new Ship(999000003, "SIM BENGAL CARRIER", 79, 190, 30, 10.8, "singapore-chennai", Behaviour.SAIL),
            new Ship(999000004, "SIM CEYLON EXPRESS", 70, 334, 43, 14.2, "suez-colombo", Behaviour.SAIL),
            new Ship(999000005, "SIM NORDIC LIGHT", 70, 158, 24, 8.4, "suez-colombo", Behaviour.SLOW_DOWN),
            new Ship(999000006, "SIM BALTIC TIMBER", 79, 138, 21, 7.6, "suez-colombo", Behaviour.SAIL),
            new Ship(999000007, "SIM GULF OF FINLAND", 80, 183, 27, 10.1, "salalah-nhava-sheva", Behaviour.QUEUE),
            new Ship(999000008, "SIM ARCHIPELAGO", 70, 121, 19, 6.3, "salalah-nhava-sheva", Behaviour.QUEUE),
            new Ship(999000009, "SIM BOTHNIA PAPER", 79, 142, 22, 7.1, "salalah-nhava-sheva", Behaviour.QUEUE),
            new Ship(999000010, "SIM STRAITS PIONEER", 70, 366, 51, 15.0, "singapore-chennai", Behaviour.AIS_GAP),
            new Ship(999000011, "SIM HORMUZ SPIRIT", 80, 274, 48, 16.1, "jebel-ali-mundra", Behaviour.SAIL),
            new Ship(999000012, "SIM DHOFAR WIND", 70, 260, 32, 11.9, "salalah-nhava-sheva", Behaviour.SAIL));

    /** Where a vessel is, how it moves, and what its crew has entered. */
    private record State(double lat, double lon, double knots, double course, int navStatus, String destination,
            Instant eta) {
    }

    private final Map<String, Route> routes;
    private final int speedup;
    private final long seed;
    private final Story story;

    Simulation(Map<String, Route> routes, int speedup, long seed) {
        this(routes, speedup, seed, null);
    }

    /** @param story null without one */
    Simulation(Map<String, Route> routes, int speedup, long seed, Story story) {
        for (Ship ship : FLEET) {
            if (!routes.containsKey(ship.route())) {
                throw new IllegalArgumentException("sim_routes.json has no route " + ship.route());
            }
        }
        this.routes = Map.copyOf(routes);
        this.speedup = speedup;
        this.seed = seed;
        this.story = story;
    }

    /** Empty while the vessel sends nothing. */
    Optional<PositionReport> position(Ship ship, Instant at) {
        if (ship.behaviour() == Behaviour.AIS_GAP
                && Math.floorMod(at.getEpochSecond(), INCIDENT_PERIOD.toSeconds()) < GAP.toSeconds()) {
            return Optional.empty();
        }
        State state = state(ship, at);
        Random noise = random(ship, at.getEpochSecond());
        boolean moving = state.navStatus() == 0;
        double knots = moving ? state.knots() + noise.nextDouble(-0.3, 0.3) : noise.nextDouble(0, 0.3);
        double course = (state.course() + noise.nextDouble(-2, 2) + 360) % 360;
        return Optional.of(new PositionReport(ship.mmsi(), at, round(state.lat(), 6), round(state.lon(), 6),
                round(knots, 1), round(course, 1) % 360, (int) Math.round(state.course()) % 360, state.navStatus(),
                DataOrigin.SIMULATED));
    }

    VesselStatic vessel(Ship ship, Instant at) {
        State state = state(ship, at);
        return new VesselStatic(ship.mmsi(), null, ship.name(), "SIM%02d".formatted(ship.mmsi() % 100), ship.type(),
                ship.length(), ship.width(), ship.draught(), state.destination(), state.eta(), DataOrigin.SIMULATED);
    }

    private State state(Ship ship, Instant at) {
        return switch (ship.behaviour()) {
            case SAIL, AIS_GAP -> sailing(ship, at);
            case SLOW_DOWN -> story == null ? slowingDown(ship, at) : slowingDownOnce(ship, at);
            case QUEUE -> story == null ? queueing(ship, at) : arriving(ship, at);
        };
    }

    /** Back and forth between both ends, with a stop at each end. */
    private State sailing(Ship ship, Instant at) {
        Route route = routes.get(ship.route());
        Random random = random(ship, 0);
        double knots = random.nextDouble(12, 17);
        double sailHours = route.line().length() / (knots * speedup);
        double leg = sailHours + DWELL_HOURS;
        double inCycle = (hours(at) + random.nextDouble() * 2 * leg) % (2 * leg);
        boolean outward = inCycle < leg;
        double inLeg = outward ? inCycle : inCycle - leg;
        boolean moving = inLeg < sailHours;
        double done = Math.min(inLeg, sailHours) * knots * speedup;
        SeaRoute.Place place = route.line().at(outward ? done : route.line().length() - done);
        return new State(place.lat(), place.lon(), knots, outward ? place.bearing() : opposite(place.bearing()),
                moving ? 0 : 1, outward ? route.destination() : route.origin(),
                minute(at.plusMillis((long) ((sailHours - inLeg) * 3_600_000))));
    }

    private State slowingDown(Ship ship, Instant at) {
        Route route = routes.get(ship.route());
        double knots = random(ship, 0).nextDouble(12, 17);
        double inCycle = hours(at) % (2 * HALF_CYCLE_HOURS);
        boolean outward = inCycle < HALF_CYCLE_HOURS;
        double sinceStart = outward ? inCycle : 2 * HALF_CYCLE_HOURS - inCycle;
        boolean slow = sinceStart > FAST_HOURS;
        double done = speedup * (Math.min(sinceStart, FAST_HOURS) * knots
                + Math.max(0, sinceStart - FAST_HOURS) * SLOW_KNOTS);
        double section = speedup * (FAST_HOURS * knots + (HALF_CYCLE_HOURS - FAST_HOURS) * SLOW_KNOTS);
        double strait = route.line().closestTo(BAB_EL_MANDEB[0], BAB_EL_MANDEB[1]);
        SeaRoute.Place place = route.line().at(strait - section + done);
        double plannedHours = (route.line().length() - strait + section) / (knots * speedup) - LOST_HOURS;
        return new State(place.lat(), place.lon(), slow ? SLOW_KNOTS : knots,
                outward ? place.bearing() : opposite(place.bearing()), 0, route.destination(),
                minute(at.plusMillis((long) ((plannedHours - inCycle) * 3_600_000))));
    }

    /** At anchor off Nhava Sheva, a little apart from each other. The ETA has passed. */
    private State queueing(Ship ship, Instant at) {
        Random random = random(ship, 0);
        return new State(NHAVA_SHEVA_ANCHORAGE[0] + random.nextDouble(-0.03, 0.03),
                NHAVA_SHEVA_ANCHORAGE[1] + random.nextDouble(-0.03, 0.03), 0, random.nextDouble(0, 360), 1, "JNPT",
                at.truncatedTo(ChronoUnit.DAYS));
    }

    /** At normal speed until the story slows it down before the strait. It then stays slow. */
    private State slowingDownOnce(Ship ship, Instant at) {
        Route route = routes.get(ship.route());
        double knots = random(ship, 0).nextDouble(12, 17);
        double start = route.line().closestTo(BAB_EL_MANDEB[0], BAB_EL_MANDEB[1]) - APPROACH_NM;
        double since = hours(at) - hours(story.slowdown());
        double now = since < 0 ? knots : SLOW_KNOTS;
        SeaRoute.Place place = route.line().at(start + since * now * speedup);
        double plannedHours = (route.line().length() - start) / (knots * speedup) - STORY_LOST_HOURS;
        return new State(place.lat(), place.lon(), now, place.bearing(), 0, route.destination(),
                minute(story.slowdown().plusMillis((long) (plannedHours * 3_600_000))));
    }

    /** On the way to the anchorage off Nhava Sheva, and at anchor there from the moment of the story on. */
    private State arriving(Ship ship, Instant at) {
        Route route = routes.get(ship.route());
        Random random = random(ship, 0);
        double north = random.nextDouble(-0.03, 0.03);
        double east = random.nextDouble(-0.03, 0.03);
        double knots = random.nextDouble(12, 17);
        Instant arrival = story.queue().minusSeconds((long) ANCHOR_SECONDS * (ship.mmsi() % 3));
        double toGo = Math.max(0, hours(arrival) - hours(at));
        SeaRoute.Place place = route.line().at(route.line().length() - toGo * knots * speedup);
        return new State(place.lat() + north, place.lon() + east, toGo > 0 ? knots : 0, place.bearing(), toGo > 0 ? 0 : 1,
                "JNPT", minute(arrival));
    }

    private Random random(Ship ship, long salt) {
        // Spread the bits: java.util.Random gives similar first values for similar seeds
        return new Random((seed * 31 + ship.mmsi()) * 0x9E3779B97F4A7C15L + salt * 0xC2B2AE3D27D4EB4FL);
    }

    private static double hours(Instant at) {
        return at.toEpochMilli() / 3_600_000.0;
    }

    private static Instant minute(Instant at) {
        return at.plusSeconds(30).truncatedTo(ChronoUnit.MINUTES);
    }

    private static double opposite(double bearing) {
        return (bearing + 180) % 360;
    }

    private static double round(double value, int digits) {
        double factor = Math.pow(10, digits);
        return Math.round(value * factor) / factor;
    }
}
