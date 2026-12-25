import json
import re
from pathlib import Path

import pytest

from app.models.scoring import VesselFeatures, Weights
from app.services import rules

ROOT = Path(__file__).parents[2]
VECTORS = json.loads((ROOT / "contracts/test-vectors/rule_score.json").read_text(encoding="utf-8"))


def vessel(**features: object) -> VesselFeatures:
    base = {"mmsi": 1, "ts": "2026-01-01T00:00:00Z", "lat": 0, "lon": 0}
    return VesselFeatures.model_validate(base | features)


@pytest.mark.parametrize("case", VECTORS["scores"], ids=lambda c: c["name"])
def test_shared_score_vectors(case: dict) -> None:
    weights = Weights(**case.get("weights", VECTORS["default_weights"]))

    assert rules.score(vessel(**case["features"]), weights).model_dump() == case["expected"]


@pytest.mark.parametrize("case", VECTORS["anomalies"], ids=lambda c: c["name"])
def test_shared_anomaly_vectors(case: dict) -> None:
    assert rules.anomalies(vessel(**case["features"])) == case["expected"]


def test_weights_are_the_same_everywhere() -> None:
    """A weight is in the code, the vectors, the newest changeset and docs/RISK_MODEL.md."""
    weights = rules.DEFAULT_WEIGHTS.model_dump()
    changes = ROOT / "backend/src/main/resources/db/changelog/changes"
    seed = (changes / "0018-delay-weight.sql").read_text(encoding="utf-8")
    document = (ROOT / "docs/RISK_MODEL.md").read_text(encoding="utf-8")
    documented = re.findall(r"^\| `(\w+)` \| (0\.\d+) \|", document, re.MULTILINE)

    assert VECTORS["default_weights"] == weights
    assert VECTORS["model_version"] == rules.MODEL_VERSION
    assert json.loads(re.search(r"SET value = '(.*?)'", seed)[1]) == weights
    assert {name: float(value) for name, value in documented} == weights


@pytest.mark.parametrize(
    ("component", "features", "expected"),
    [
        ("congestion", {"congestion_idx": 0.4}, 0.4),
        ("congestion", {}, 0),
        ("weather", {"wave_height_m": 2}, 0),
        ("weather", {"wave_height_m": 3}, 0.25),
        ("weather", {"wave_height_m": 7}, 1),
        ("weather", {"wind_speed_ms": 25}, 1),
        ("weather", {"wave_height_m": 3, "wind_speed_ms": 25}, 1),
        ("chokepoint", {"chokepoint_idx": 0.7}, 0.7),
        ("speed_drop", {"sog_drop_ratio": 0.5, "nav_status": 0, "remaining_nm": 21}, 1),
        ("speed_drop", {"sog_drop_ratio": 0.49, "nav_status": 0, "remaining_nm": 21}, 0.49),
        ("speed_drop", {"sog_drop_ratio": 0.9, "nav_status": 0, "remaining_nm": 20}, 0),
        ("speed_drop", {"sog_drop_ratio": 0.9, "nav_status": 1, "remaining_nm": 21}, 0),
        ("speed_drop", {"sog_drop_ratio": -1, "nav_status": 0, "remaining_nm": 21}, 0),
        ("speed_drop", {"nav_status": 0, "remaining_nm": 21}, 0),
        ("news", {"news_idx": 0.3}, 0.3),
        ("disaster", {"disaster_idx": 0.6}, 0.6),
    ],
)
def test_component(component: str, features: dict, expected: float) -> None:
    assert rules.COMPONENTS[component](vessel(**features)) == pytest.approx(expected)


@pytest.mark.parametrize(
    ("score", "level"), [(0, "LOW"), (39, "LOW"), (40, "MEDIUM"), (69, "MEDIUM"), (70, "HIGH")]
)
def test_levels(score: int, level: str) -> None:
    assert rules.level(score) == level
