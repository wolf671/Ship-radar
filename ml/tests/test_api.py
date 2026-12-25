import json
import logging
import time
from collections.abc import Iterator
from pathlib import Path

import pytest
from fastapi import FastAPI
from fastapi.testclient import TestClient
from sklearn.ensemble import IsolationForest

from app.core.logging import JsonFormatter
from app.core.timeout import TimeoutMiddleware
from app.main import app
from app.models.scoring import AnomalyModelInfo, VesselFeatures
from app.services import anomaly_model
from app.services.anomaly_model import FEATURES, REASON, AnomalyModel

VESSEL = {"mmsi": 230679000, "ts": "2026-01-01T00:00:00Z", "lat": 18.9, "lon": 72.8}
NORMAL = {"speed_delta_kn": 0.1, "course_delta_deg": 1, "gap_minutes": 1, "distance_jump_nm": 0}
ODD = {"speed_delta_kn": 20, "course_delta_deg": 170, "gap_minutes": 45, "distance_jump_nm": 60}
WEIGHTS = {
    "congestion": 0, "weather": 0, "chokepoint": 0, "speed_drop": 0, "news": 0, "disaster": 1,
    "predicted_delay": 0,
}  # fmt: skip


@pytest.fixture
def client() -> Iterator[TestClient]:
    shipped = app.state.anomaly_model, app.state.eta_model
    app.state.anomaly_model = app.state.eta_model = None
    yield TestClient(app)
    app.state.anomaly_model, app.state.eta_model = shipped


@pytest.fixture
def model() -> AnomalyModel:
    rows = [[0.1 * (i % 5), i % 7, 1 + i % 3, 0.01 * (i % 4)] for i in range(500)]
    info = AnomalyModelInfo(
        version="iforest-test",
        trained_at="2026-01-01T00:00:00Z",
        training_data_origins=["REPLAY"],
        features=FEATURES,
        metrics={},
    )
    return AnomalyModel(IsolationForest(contamination=0.02, random_state=42).fit(rows), info)


def test_scores_in_the_order_of_the_request(client: TestClient) -> None:
    items = [VESSEL | {"mmsi": 2, "disaster_idx": 1, "gap_minutes": 40}, VESSEL | {"mmsi": 1}]

    response = client.post("/v1/score/batch", json={"items": items})

    assert response.status_code == 200
    first, second = response.json()["results"]
    assert first == {
        "mmsi": 2,
        "risk_score": 9,
        "risk_level": "LOW",
        "components": {
            "congestion": 0, "weather": 0, "chokepoint": 0, "speed_drop": 0, "news": 0,
            "disaster": 8.5, "predicted_delay": 0,
        },
        "top_reason": "Disaster alert near the vessel or its route",
        "eta_hours": None,
        "delay_hours": None,
        "eta_reasons": [],
        "eta_model_origin": None,
        "anomaly_flag": True,
        "anomaly_reasons": ["No AIS signal for 40 minutes"],
        "model_version": "rule-2",
        "scorer": "RULE",
    }  # fmt: skip
    assert (second["mmsi"], second["risk_score"], second["anomaly_flag"]) == (1, 0, False)


def test_uses_the_weights_of_the_request(client: TestClient) -> None:
    body = {"items": [VESSEL | {"disaster_idx": 1}], "weights": WEIGHTS}

    result = client.post("/v1/score/batch", json=body).json()["results"][0]

    assert (result["risk_score"], result["risk_level"]) == (100, "HIGH")


@pytest.mark.parametrize(
    "body",
    [
        {"items": []},
        {"items": [VESSEL] * 1001},
        {"items": [VESSEL | {"lat": 91}]},
        {"items": [VESSEL | {"congestion_idx": 1.1}]},
        {"items": [VESSEL | {"ts": "2026-01-01T00:00:00"}]},
        {"items": [VESSEL], "weights": WEIGHTS | {"news": 0.5}},
        {"items": [VESSEL], "weights": {"news": 1}},
        {"items": [VESSEL], "weights": WEIGHTS | {"other": 0}},
    ],
    ids=["empty", "too many", "lat", "index", "no zone", "sum", "missing", "unknown"],
)
def test_rejects_invalid_requests(client: TestClient, body: dict) -> None:
    assert client.post("/v1/score/batch", json=body).status_code == 422


def test_a_full_batch_is_fast_enough(client: TestClient, model: AnomalyModel) -> None:
    app.state.anomaly_model = model
    started = time.perf_counter()

    response = client.post("/v1/score/batch", json={"items": [VESSEL | {"step": NORMAL}] * 1000})

    assert len(response.json()["results"]) == 1000
    # backend gives up after 3 seconds
    assert time.perf_counter() - started < 2


def test_only_rules_without_a_model(client: TestClient) -> None:
    result = client.post("/v1/anomaly/batch", json={"items": [VESSEL | {"step": ODD}]}).json()

    assert result["results"] == [
        {
            "mmsi": 230679000,
            "anomaly_flag": False,
            "anomaly_reasons": [],
            "model_version": "anomaly-rules-1",
        }
    ]
    assert client.get("/v1/model/info").json()["anomaly_model"] is None


def test_model_adds_to_the_rules(client: TestClient, model: AnomalyModel) -> None:
    app.state.anomaly_model = model
    items = [VESSEL | {"step": NORMAL}, VESSEL, VESSEL | {"step": ODD, "gap_minutes": 45}]

    results = client.post("/v1/anomaly/batch", json={"items": items}).json()["results"]

    assert [r["anomaly_reasons"] for r in results] == [
        [],
        [],
        ["No AIS signal for 45 minutes", REASON],
    ]
    assert results[0]["model_version"] == "anomaly-rules-1+iforest-test"
    info = client.get("/v1/model/info").json()
    assert (info["scorer"], info["model_version"]) == ("RULE", "rule-2")
    assert info["anomaly_model"]["training_data_origins"] == ["REPLAY"]


def test_a_broken_model_does_not_stop_the_service(tmp_path: Path) -> None:
    assert anomaly_model.load(tmp_path) is None
    (tmp_path / "v1").mkdir()
    (tmp_path / "v1" / "meta.json").write_text("{}")
    assert anomaly_model.load(tmp_path) is None


def test_the_shipped_model_loads_and_knows_normal_from_odd() -> None:
    shipped = app.state.anomaly_model
    if shipped is None:
        pytest.skip("no trained model in models/anomaly")
    vessels = [VesselFeatures.model_validate(VESSEL | {"step": s}) for s in (NORMAL, ODD)]
    assert shipped.unusual(vessels) == [False, True]


def test_slow_requests_get_504() -> None:
    slow = FastAPI()
    slow.add_middleware(TimeoutMiddleware, seconds=0.1)

    @slow.get("/slow")
    def wait() -> str:
        time.sleep(0.5)
        return "late"

    @slow.get("/fast")
    def answer() -> str:
        return "ok"

    client = TestClient(slow)
    started = time.perf_counter()
    response = client.get("/slow")
    assert (response.status_code, response.json()) == (504, {"detail": "Timeout"})
    assert time.perf_counter() - started < 0.4
    assert client.get("/fast").json() == "ok"


def test_logs_are_json() -> None:
    record = logging.LogRecord("app", logging.INFO, "", 0, 'said "%s"\n', ("hi",), None)

    entry = json.loads(JsonFormatter().format(record))

    assert (entry["level"], entry["logger"], entry["message"]) == ("INFO", "app", 'said "hi"\n')
