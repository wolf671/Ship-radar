"""Writes data/replay/sim_routes.json, the sea routes of the backend simulator.

Run it only to change the routes, then commit the result (from ml/):
    uv run --group training python training/make_sim_routes.py
"""

import json
from pathlib import Path

import searoute

OUTPUT = Path(__file__).parents[2] / "data" / "replay" / "sim_routes.json"

# [lon, lat]. The ports are the centres of the demo anchorages in 0012-demo-seed.sql.
JEBEL_ALI = [55.01, 25.12]
MUNDRA = [69.625, 22.64]
SUEZ = [32.55, 29.85]
COLOMBO = [79.75, 6.97]
SINGAPORE = [103.76, 1.22]
CHENNAI = [80.375, 13.10]
SALALAH = [54.07, 16.89]
NHAVA_SHEVA = [72.75, 18.85]

# id, destination text at each end, coordinates of each end, passage the route must use
ROUTES = [
    ("jebel-ali-mundra", "JEBEL ALI", "MUNDRA", JEBEL_ALI, MUNDRA, "ormuz"),
    ("suez-colombo", "SUEZ", "COLOMBO", SUEZ, COLOMBO, "babalmandab"),
    ("singapore-chennai", "SINGAPORE", "CHENNAI", SINGAPORE, CHENNAI, "malacca"),
    ("salalah-nhava-sheva", "SALALAH", "NHAVA SHEVA", SALALAH, NHAVA_SHEVA, None),
]


def main() -> None:
    routes = []
    for route_id, origin, destination, start, end, passage in ROUTES:
        route = searoute.searoute(start, end, units="naut", return_passages=True)
        if passage and passage not in route["properties"]["traversed_passages"]:
            raise SystemExit(f"{route_id} does not pass {passage}")
        middle = [[round(lon, 4), round(lat, 4)] for lon, lat in route["geometry"]["coordinates"]]
        points = [start, *middle, end]
        routes.append(
            {"id": route_id, "origin": origin, "destination": destination, "points": points}
        )
    OUTPUT.write_text(json.dumps({"routes": routes}, indent=1) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
