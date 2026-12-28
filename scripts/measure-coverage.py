#!/usr/bin/env python3
"""Asks Open Waters AIS which ships it hears near India and the main chokepoints, and writes docs/COVERAGE.md.

Run it with Python 3.9 or later and curl: python scripts/measure-coverage.py
It needs no token. With OPENWATERS_TOKEN set in the environment it needs fewer calls.
Requests go through curl on purpose: https://openwaters.io/api/user-agent/ lets curl send its own name, while other
programs must send a contact address.
"""

import json
import math
import os
import subprocess
import sys
import time
from collections import Counter
from datetime import datetime, timedelta, timezone
from pathlib import Path

URL = "https://ais.openwaters.io/v1/vessels"
# minLat, minLon, maxLat, maxLon
AREAS = {
    "India west": (8, 66, 24, 78),
    "India east and Sri Lanka": (5, 78, 23, 92),
    "Malacca and Singapore": (0, 95, 8, 106),
    "Hormuz and Gulf": (22, 48, 30, 60),
    "Aden and Bab el-Mandeb": (10, 38, 20, 52),
    "Suez and north Red Sea": (20, 32, 32, 40),
}
RECENT = timedelta(minutes=30)
OUTPUT = Path(__file__).resolve().parent.parent / "docs" / "COVERAGE.md"


def split(box, cap):
    """Equal strips across the longer side, each at most cap square degrees."""
    south, west, north, east = box
    height, width = north - south, east - west
    parts = math.ceil(height * width / cap)
    if width >= height:
        step = width / parts
        return [(south, west + i * step, north, west + (i + 1) * step) for i in range(parts)]
    step = height / parts
    return [(south + i * step, west, south + (i + 1) * step, east) for i in range(parts)]


def fetch(box, token):
    bbox = ",".join(f"{value:.4f}" for value in box)
    command = ["curl", "--silent", "--show-error", "--compressed", "--fail-with-body", "--max-time", "60"]
    command += ["--config", "-", f"{URL}?bbox={bbox}"]
    # Through standard input, so that the token does not show in the list of processes
    config = f'header = "Authorization: Bearer {token}"\n' if token else ""
    result = subprocess.run(command, input=config.encode(), capture_output=True, check=False)
    if result.returncode != 0:
        # Not tried again: a client that ignores 429 gets locked out for longer each time
        reason = (result.stderr + result.stdout[:300]).decode(errors="replace").strip()
        sys.exit(f"Stopped. No answer for {bbox}: {reason}")
    return json.loads(result.stdout)


def offline():
    env = OUTPUT.parent.parent / ".env"
    lines = env.read_text(encoding="utf-8").splitlines() if env.exists() else []
    return "offline" in (os.environ.get("DEMO_MODE"), *(x[10:].strip() for x in lines if x.startswith("DEMO_MODE=")))


def main():
    if offline():
        sys.exit("DEMO_MODE is offline, so nothing was asked.")
    token = os.environ.get("OPENWATERS_TOKEN", "").strip()
    cap = 400 if token else 100
    started = datetime.now(timezone.utc)
    rows, sources, credits, calls = [], Counter(), {}, 0
    for name, area in AREAS.items():
        ships, truncated = {}, False
        for box in split(area, cap):
            if calls:
                time.sleep(3)  # 20 calls a minute without a token
            answer = fetch(box, token)
            calls += 1
            credits.update(answer.get("attribution", {}))
            truncated |= answer.get("truncated", False)
            for feature in answer["features"]:
                ship = feature["properties"]
                if ship["kind"] not in ("aton", "base", "sar", "gear"):
                    ships[ship["mmsi"]] = ship
        now = datetime.now(timezone.utc)
        recent, older = Counter(), 0
        for ship in ships.values():
            if now - datetime.fromisoformat(ship["seen"].replace("Z", "+00:00")) <= RECENT:
                recent[ship["source"].split(":")[0]] += 1
            else:
                older += 1
        sources.update(recent)
        rows.append((name, area, sum(recent.values()), recent, f"{older}{' or more' if truncated else ''}"))
        print(f"{name}: {sum(recent.values())} ships, {dict(recent)}", file=sys.stderr)

    names = [source for source, _ in sources.most_common()]
    lines = [
        "# AIS coverage near India and the chokepoints",
        "",
        f"Measured on {started:%Y-%m-%d} at {started:%H:%M} UTC by `scripts/measure-coverage.py`, "
        f"{'with' if token else 'without'} a token, in {calls} calls to [Open Waters AIS](https://openwaters.io/ais/).",
        "",
        "**This app shows ships heard by free shore receivers. It is not every ship at sea.** One measurement is one moment: "
        "receivers go on and off.",
        "",
        "| " + " | ".join(["Area", "minLat,minLon,maxLat,maxLon", "Ships, last 30 min", *names, "Stopped, heard up to 7 days ago"]) + " |",
        "|" + "---|" * (4 + len(names)),
    ]
    for name, area, total, recent, older in rows:
        cells = [name, ",".join(map(str, area)), f"**{total}**", *(str(recent[s]) for s in names), older]
        lines.append("| " + " | ".join(cells) + " |")
    lines += [
        "",
        "- A ship is counted once per area, under the source of its last message. Buoys, base stations, rescue aircraft and "
        "fishing gear are left out.",
        "- \"Stopped\" ships were moored, anchored or slower than 1 knot when last heard. Open Waters sends at most 500 of them per call.",
        "",
        "Credits that Open Waters asks for:",
        *(f"- `{source}`: {credit}" for source, credit in sorted(credits.items())),
    ]
    OUTPUT.write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")
    sys.stdout.reconfigure(encoding="utf-8")
    print("\n".join(lines))


if __name__ == "__main__":
    main()
