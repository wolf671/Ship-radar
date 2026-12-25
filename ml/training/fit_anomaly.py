"""Fits the anomaly model on recorded AIS messages and writes models/anomaly/<version>/.

Record live Digitraffic messages first (RECORD_REPLAY=true, see data/replay/README.md), then
from ml/:
    uv run python training/fit_anomaly.py ../data/replay/recorded-<time>.jsonl

The recording is real data played back, so the origin of the model is REPLAY.
"""

import argparse
import json
import math
import sys
from collections import defaultdict
from datetime import UTC, datetime
from pathlib import Path

import joblib
import sklearn
from sklearn.ensemble import IsolationForest

sys.path.insert(0, str(Path(__file__).parents[1]))

from app.models.scoring import MovementStep  # noqa: E402
from app.services.anomaly_model import FEATURES, row  # noqa: E402

OUTPUT = Path(__file__).parents[1] / "models" / "anomaly"
CONTAMINATION = 0.02
SEED = 42
MIN_STEPS = 1000

# time in seconds, lat, lon, speed or None, course or None
Position = tuple[int, float, float, float | None, float | None]


def distance_nm(a: Position, b: Position) -> float:
    lat1, lat2 = math.radians(a[1]), math.radians(b[1])
    dlon = math.radians(b[2] - a[2])
    h = math.sin((lat2 - lat1) / 2) ** 2 + math.cos(lat1) * math.cos(lat2) * math.sin(dlon / 2) ** 2
    return 2 * 3440.065 * math.asin(math.sqrt(h))


def step(a: Position, b: Position) -> MovementStep:
    """The same values as JdbcFeatureBuilder in backend computes with SQL."""
    minutes = (b[0] - a[0]) / 60
    sog_a, sog_b = a[3] or 0.0, b[3] or 0.0
    course = 0.0
    if a[4] is not None and b[4] is not None and sog_a >= 1 and sog_b >= 1:
        course = abs((b[4] - a[4] + 180) % 360 - 180)
    return MovementStep(
        speed_delta_kn=0.0 if a[3] is None or b[3] is None else abs(sog_b - sog_a),
        course_delta_deg=course,
        gap_minutes=minutes,
        distance_jump_nm=max(0.0, distance_nm(a, b) - max(sog_a, sog_b) * minutes / 60),
    )


def first_per_minute(positions: list[Position]) -> list[Position]:
    result: list[Position] = []
    for position in sorted(positions):
        if not result or position[0] // 60 != result[-1][0] // 60:
            result.append(position)
    return result


def read(path: Path) -> dict[str, list[Position]]:
    """Positions per vessel, cleaned like AisNormalizer in backend does."""
    vessels: dict[str, list[Position]] = defaultdict(list)
    with path.open(encoding="utf-8") as file:
        for line in file:
            try:
                message = json.loads(line)
            except json.JSONDecodeError:
                continue  # the last line of a recording that was cut off
            topic = message["topic"].split("/")
            if topic[-1] != "location":
                continue
            p = message["payload"]
            if abs(p["lat"]) > 90 or abs(p["lon"]) > 180:
                continue
            sog = p["sog"] if p["sog"] < 102.2 else None
            cog = p["cog"] if p["cog"] < 360 else None
            vessels[topic[1]].append((p["time"], p["lat"], p["lon"], sog, cog))
    return vessels


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("recording", type=Path)
    recording = parser.parse_args().recording
    vessels = {mmsi: first_per_minute(p) for mmsi, p in read(recording).items()}
    rows = [row(step(a, b)) for p in vessels.values() for a, b in zip(p, p[1:], strict=False)]
    if len(rows) < MIN_STEPS:
        raise SystemExit(f"Only {len(rows)} movements, at least {MIN_STEPS} are needed")

    forest = IsolationForest(contamination=CONTAMINATION, random_state=SEED).fit(rows)
    times = [position[0] for p in vessels.values() for position in p]
    now = datetime.now(UTC)
    version = f"iforest-{now:%Y%m%d}"
    directory = OUTPUT / version
    directory.mkdir(parents=True, exist_ok=True)
    joblib.dump(forest, directory / "model.joblib", compress=3)
    meta = {
        "version": version,
        "trained_at": now.isoformat(timespec="seconds"),
        "training_data_origins": ["REPLAY"],
        "features": FEATURES,
        "metrics": {
            "movements": len(rows),
            "vessels": sum(len(p) > 1 for p in vessels.values()),
            "recorded_minutes": round((max(times) - min(times)) / 60),
            "flagged_share": round(float((forest.predict(rows) == -1).mean()), 4),
        },
        "contamination": CONTAMINATION,
        "random_state": SEED,
        "scikit_learn": sklearn.__version__,
        "source": "Fintraffic / digitraffic.fi, license CC 4.0 BY",
    }
    (directory / "meta.json").write_text(json.dumps(meta, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(meta, indent=2))


if __name__ == "__main__":
    main()
