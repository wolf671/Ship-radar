"""Makes up voyages on the shipping lanes of table sea_route. Nothing here is a real ship.

They exist because there are no real arrivals with an earlier position yet. A model trained on
them learns this recipe, not the sea, so its errors say nothing about real voyages.

The recipe, hour by hour. Every number is an assumption:
- A ship has a type, a size and a service speed (tankers 11 to 14 knots, cargo ships 12 to 19,
  passenger ships 16 to 22). Hourly speed varies by about 4%.
- Waves above 2 m cost 5% of the speed per metre, at most 35%. They change slowly and are higher
  in winter. The wind follows the waves.
- 5% of the voyages have a problem that halves the speed for 12 to 48 hours.
- 30% of the voyages pass a disrupted strait and wait there up to 12 hours times its severity.
- Ports have queues that change from day to day. A ship waits at anchor, 5 to 12 nm before the
  berth, for about 30 hours times severity squared. Entering the port takes 1 to 3 hours.
- The crew enters an ETA from its planned speed, without knowing about waits, storms or problems.
  The error grows with the distance. 3% are wrong by days and 5% are missing.
- Waves, wind, draught and the queue are missing in 10% of the samples.
"""

import math
import re
from datetime import UTC, datetime, timedelta
from pathlib import Path

import numpy as np

from app.models.scoring import VesselFeatures
from training.samples import Sample

LANES = (
    Path(__file__).parents[2] / "backend/src/main/resources/db/changelog/changes/0015-sea-route.sql"
)
START = datetime(2026, 1, 1, tzinfo=UTC)
DAYS = 330
SEED = 42
# type: AIS code, slowest and fastest service speed, shortest and longest hull
SHIPS = [(70, 12, 19, 120, 360), (80, 11, 14, 110, 330), (60, 16, 22, 140, 320)]


def lanes() -> list[tuple[str, float]]:
    """Destination and length in nautical miles, without lanes shorter than 30 nm."""
    text = LANES.read_text(encoding="utf-8")
    result = []
    for locode, line in re.findall(r"\('[^']+', '(\w{5})', 'LINESTRING\(([^)]+)\)'\)", text):
        points = [[math.radians(float(x)) for x in p.split()] for p in line.split(",")]
        length = 0.0
        for (lon1, lat1), (lon2, lat2) in zip(points, points[1:], strict=False):
            h = (
                math.sin((lat2 - lat1) / 2) ** 2
                + math.cos(lat1) * math.cos(lat2) * math.sin((lon2 - lon1) / 2) ** 2
            )
            length += 2 * 3440.065 * math.asin(math.sqrt(h))
        if length >= 30:
            result.append((locode, length))
    return result


def slow_noise(rng: np.random.Generator, n: int, keep: float) -> np.ndarray:
    """Values with mean 0 and deviation 1 that change slowly."""
    steps = rng.normal(size=n) * math.sqrt(1 - keep**2)
    values = np.empty(n)
    last = rng.normal()
    for i in range(n):
        last = values[i] = keep * last + steps[i]
    return values


def make(voyages: int = 3000, per_voyage: int = 8, seed: int = SEED) -> list[Sample]:
    rng = np.random.default_rng(seed)
    routes = lanes()
    queues = {
        port: np.clip(0.3 + 0.3 * slow_noise(rng, DAYS + 120, 0.9), 0, 1) for port, _ in routes
    }
    ships = []
    for i in range(max(20, voyages // 6)):
        code, slowest, fastest, shortest, longest = SHIPS[rng.choice(3, p=[0.6, 0.3, 0.1])]
        length = rng.uniform(shortest, longest)
        # 999 is not the code of any country
        ships.append((999_100_000 + i, code, rng.uniform(slowest, fastest), length, length / 25))
    result = []
    for number in range(voyages):
        ship = ships[rng.integers(len(ships))]
        port, distance = routes[rng.integers(len(routes))]
        start = START + timedelta(hours=float(rng.uniform(0, DAYS * 24)))
        result += voyage(rng, f"synthetic-{number}", ship, port, distance, start, queues[port])[
            :per_voyage
        ]
    return result


def voyage(
    rng: np.random.Generator,
    name: str,
    ship: tuple[int, int, float, float, float],
    port: str,
    distance: float,
    start: datetime,
    queue: np.ndarray,
) -> list[Sample]:
    mmsi, code, service, length, draught = ship
    n = int(3 * distance / service) + 200
    winter = 1 + 0.4 * math.cos(2 * math.pi * start.timetuple().tm_yday / 365)
    waves = 1.5 * winter * np.exp(0.5 * slow_noise(rng, n, 0.97))
    wind = 4 + 3 * waves + rng.normal(0, 1, n)
    speed = service * (1 + 0.04 * slow_noise(rng, n, 0.6))
    speed *= 1 - np.clip(0.05 * (waves - 2), 0, 0.35)
    if rng.random() < 0.05:
        first = rng.integers(0, max(1, int(distance / service)))
        speed[first : first + rng.integers(12, 49)] *= 0.5

    strait = rng.uniform(0.3, 1) if rng.random() < 0.3 else 0.0
    strait_hour = -1
    if strait:
        passed = np.searchsorted(np.cumsum(speed), distance * rng.uniform(0.1, 0.9))
        wait = int(round(rng.uniform(0, 12) * strait))
        speed = np.insert(speed, passed, np.full(wait, 0.3))[:n]
        strait_hour = int(passed) + wait

    anchorage = rng.uniform(5, 12)
    covered = np.concatenate([[0], np.cumsum(speed)])
    at_anchor = float(np.interp(distance - anchorage, covered, np.arange(n + 1)))
    day = min((start - START).days + int(at_anchor // 24), len(queue) - 1)
    severity = queue[day] if rng.random() < 0.9 else 0.0
    waiting = 30 * severity**2 * math.exp(rng.normal(0, 0.4))
    arrival = at_anchor + waiting + rng.uniform(1, 3)

    planned = service * rng.uniform(0.92, 1.03)
    wrong = rng.uniform(-96, 96) if rng.random() < 0.03 else 0.0
    # Half of the samples from the last day, where most ships near our ports are
    last_day = rng.uniform(max(0.0, arrival - 24), arrival, 4)
    hours = np.concatenate([rng.uniform(0, arrival, 4), last_day])
    rng.shuffle(hours)
    samples = []
    for t in hours:
        sailed = min(float(np.interp(t, np.arange(n + 1), covered)), distance - anchorage)
        remaining = distance - sailed
        hour = int(t)
        recent = np.where(np.arange(max(0, hour - 5), hour + 1) < at_anchor, 1.0, 0.0)
        recent = recent * speed[max(0, hour - 5) : hour + 1]
        sog = float(recent[-1]) if t < at_anchor else rng.uniform(0, 0.3)
        to_go = remaining / planned
        reported = to_go + rng.normal(0, 2 + 0.03 * to_go) + wrong
        today = min((start - START).days + int(t // 24), len(queue) - 1)
        known = rng.random(4) >= 0.1
        ts = start + timedelta(hours=float(t))
        samples.append(
            Sample(
                voyage=name,
                features=VesselFeatures(
                    mmsi=mmsi,
                    ts=ts,
                    # The model does not use the position
                    lat=0,
                    lon=0,
                    sog=round(sog, 1),
                    nav_status=0 if t < at_anchor else 1,
                    ship_type=code,
                    length_m=round(length),
                    draught_m=round(draught, 1) if known[0] else None,
                    dest_locode=port,
                    remaining_nm=remaining,
                    sog_mean_6h=float(recent.mean()),
                    sog_std_6h=float(recent.std()),
                    congestion_idx=float(queue[today]) if known[1] else None,
                    wave_height_m=float(waves[hour]) if known[2] else None,
                    wind_speed_ms=max(0.0, float(wind[hour])) if known[3] else None,
                    chokepoint_idx=strait if t < strait_hour else None,
                    reported_eta_hours=reported if rng.random() >= 0.05 else None,
                ),
                hours=float(arrival - t),
                arrived_at=start + timedelta(hours=arrival),
                data_origin="SYNTHETIC",
            )
        )
    return samples
