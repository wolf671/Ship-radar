"""Writes the changeset that seeds sea_route: shipping lanes to the demo ports.

An applied changeset must never change, so put new routes into a new one. From ml/:
    uv run --group training python training/make_sea_routes.py > routes.sql
"""

import re
from pathlib import Path

import searoute

SEED = "backend/src/main/resources/db/changelog/changes/0012-demo-seed.sql"

# Where ships come from, besides the demo ports themselves: [lon, lat]
ORIGINS = {
    "Suez": [32.55, 29.85],
    "Rotterdam": [3.9, 52.0],
    "Shanghai": [122.2, 31.0],
    "Cape Town": [18.3, -33.9],
    "Fremantle": [115.6, -32.0],
}


def ports() -> dict[str, list[float]]:
    sql = (Path(__file__).parents[2] / SEED).read_text(encoding="utf-8")
    rows = re.findall(
        r"\('([A-Z0-9]{5})', '[^']+', '[A-Z]{2}', ([-\d.]+), ([-\d.]+), 'port\d+'", sql
    )
    return {locode: [float(lon), float(lat)] for locode, lat, lon in rows}


def main() -> None:
    destinations = ports()
    values = []
    for origin, start in (ORIGINS | destinations).items():
        for locode, end in destinations.items():
            if origin == locode:
                continue
            route = searoute.searoute(start, end, units="naut")
            points = [start, *route["geometry"]["coordinates"], end]
            line = [f"{lon:.2f} {lat:.2f}" for lon, lat in points]
            # Two places in one town can round to the same point
            line = [p for i, p in enumerate(line) if i == 0 or p != line[i - 1]]
            if len(line) > 1:
                values.append(f"    ('{origin}', '{locode}', 'LINESTRING({','.join(line)})')")
    print(",\n".join(values))


if __name__ == "__main__":
    main()
