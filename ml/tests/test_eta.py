import json
import math
import re
import time
from collections.abc import Iterator
from datetime import UTC, datetime, timedelta
from pathlib import Path

import lightgbm
import numpy as np
import pytest
import shap
from fastapi.testclient import TestClient

from app.features.eta import FEATURES, fact, row
from app.main import app
from app.models.scoring import VesselFeatures
from app.services import eta_model
from app.services.eta_model import EtaModel
from training import make_synthetic, train_eta
from training.export_training_data import sample
from training.samples import Sample
from training.train_eta import evaluate, frequent, split, table, verdict

VESSEL = {
    "mmsi": 1, "ts": "2026-01-03T15:30:00Z", "lat": 0, "lon": 0, "sog": 12, "sog_mean_6h": 12,
    "sog_std_6h": 0.3, "nav_status": 0, "ship_type": 71, "length_m": 200, "dest_locode": "INNSA",
    "remaining_nm": 240, "congestion_idx": 0.9, "reported_eta_hours": 20,
}  # fmt: skip


@pytest.fixture(scope="module")
def samples() -> list[Sample]:
    return make_synthetic.make(voyages=300)


@pytest.fixture(scope="module")
def trained(samples: list[Sample], tmp_path_factory: pytest.TempPathFactory) -> tuple[Path, dict]:
    directory = tmp_path_factory.mktemp("eta_lgbm")
    started = time.perf_counter()
    metadata = train_eta.train(samples, directory)
    assert time.perf_counter() - started < 60
    return directory, metadata


@pytest.fixture(scope="module")
def model(trained: tuple[Path, dict]) -> EtaModel:
    loaded = eta_model.load(trained[0])
    assert loaded is not None
    return loaded


@pytest.fixture
def client(model: EtaModel) -> Iterator[TestClient]:
    shipped = app.state.eta_model
    app.state.eta_model = model
    yield TestClient(app)
    app.state.eta_model = shipped


def made(voyage: str, day: int, mmsi: int = 1, **changes: object) -> Sample:
    values = {
        "features": VesselFeatures.model_validate(VESSEL | {"mmsi": mmsi}),
        "hours": 21.0,
        "arrived_at": datetime(2026, 1, 1, tzinfo=UTC) + timedelta(days=day),
        "data_origin": "SYNTHETIC",
    }
    return Sample(voyage=voyage, **(values | changes))


def test_features_are_in_order_and_unknown_is_not_zero() -> None:
    values = row(VesselFeatures.model_validate(VESSEL), ["AEJEA", "INNSA"])

    known = dict(zip(FEATURES, values, strict=True))
    assert (known["remaining_nm"], known["ship_type"], known["dest_locode"]) == (240, 7, 1)
    assert (known["hour_of_day"], known["day_of_week"]) == (15, 5)
    assert math.isnan(known["wave_height_m"])
    assert math.isnan(row(VesselFeatures.model_validate(VESSEL), ["AEJEA"])[9])


def test_every_feature_can_be_put_into_words() -> None:
    known = VesselFeatures.model_validate(
        VESSEL | {"draught_m": 9, "wave_height_m": 3, "wind_speed_ms": 9, "chokepoint_idx": 0.5}
    )
    unknown = VesselFeatures.model_validate({k: VESSEL[k] for k in ("mmsi", "ts", "lat", "lon")})
    for feature in FEATURES:
        assert "None" not in fact(feature, known)
        assert "not known" not in fact(feature, known)
        assert fact(feature, unknown)
    late = known.model_copy(update={"reported_eta_hours": -3})
    assert fact("reported_eta_hours", late) == "Reported ETA passed 3.0 h ago"


def test_no_voyage_is_in_both_parts_and_the_test_is_later(samples: list[Sample]) -> None:
    train, test = split(samples, 0.2)

    assert not {s.voyage for s in train} & {s.voyage for s in test}
    assert max(s.arrived_at for s in train) < min(s.arrived_at for s in test)
    dates = {s.arrived_at.date() for s in samples}
    assert len({s.arrived_at.date() for s in test}) / len(dates) == pytest.approx(0.2, abs=0.01)


def test_the_test_set_is_never_seen_before_the_end(
    samples: list[Sample], tmp_path: Path, monkeypatch: pytest.MonkeyPatch
) -> None:
    """Both the choice of the parameters and the fit may only see earlier voyages."""
    seen: set[str] = set()
    fit = train_eta.fit

    def spy(train: list[Sample], stop: list[Sample], *rest: object) -> lightgbm.Booster:
        seen.update(s.voyage for s in train + stop)
        return fit(train, stop, *rest)

    monkeypatch.setattr(train_eta, "fit", spy)
    monkeypatch.setattr(train_eta, "MAX_TREES", 5)
    train_eta.train(samples, tmp_path)

    train, test = split(samples, 0.2)
    assert seen == {s.voyage for s in train}
    assert not seen & {s.voyage for s in test}


def test_synthetic_voyages_are_repeatable_and_marked(samples: list[Sample]) -> None:
    assert make_synthetic.make(voyages=300)[-1] == samples[-1]
    assert {s.data_origin for s in samples} == {"SYNTHETIC"}
    assert len(make_synthetic.lanes()) > 150
    assert all(s.hours > 0 for s in samples)
    assert all(str(s.features.mmsi).startswith("999") for s in samples)


def test_training_writes_the_model_its_metadata_and_card(trained: tuple[Path, dict]) -> None:
    directory, metadata = trained
    folder = directory / metadata["version"]

    assert re.fullmatch(r"\d{8}-\d{4}", metadata["version"])
    assert (folder / "model.txt").exists()
    assert json.loads((folder / "metadata.json").read_text("utf-8")) == metadata
    assert metadata["data_origin"] == "SYNTHETIC"
    assert set(metadata["metrics_vs_baselines"]["all"]) == {
        "model",
        "distance_speed",
        "reported_eta",
    }
    card = (folder / "MODEL_CARD.md").read_text("utf-8")
    assert "Not for navigation" in card
    assert "Every voyage is made up" in card
    assert "not an estimate of the errors at sea" in card
    assert table(metadata["metrics_vs_baselines"]) in card


def test_scores_with_the_model(client: TestClient, model: EtaModel) -> None:
    moored = VESSEL | {"nav_status": 5}
    no_destination = VESSEL | {"dest_locode": None, "remaining_nm": None}
    items = [VESSEL, moored, no_destination]

    first, *others = client.post("/v1/score/batch", json={"items": items}).json()["results"]

    version = model.info.version
    assert (first["scorer"], first["model_version"]) == ("ML", f"rule-2+{version}")
    assert first["eta_model_origin"] == "SYNTHETIC"
    assert first["eta_hours"] > 0
    assert first["delay_hours"] == pytest.approx(first["eta_hours"] - 20, abs=0.006)
    delay = min(max(first["delay_hours"] / 24, 0), 1)
    assert first["components"]["predicted_delay"] == pytest.approx(15 * delay, abs=0.006)
    assert 1 <= len(first["eta_reasons"]) <= 3
    assert all(r.endswith((" h longer", " h shorter")) for r in first["eta_reasons"])
    for other in others:
        assert (other["scorer"], other["model_version"]) == ("RULE", "rule-2")
        assert (other["eta_hours"], other["eta_reasons"]) == (None, [])
        assert other["eta_model_origin"] is None

    info = client.get("/v1/model/info").json()
    assert (info["scorer"], info["model_version"]) == ("ML", f"rule-2+{version}")
    assert info["training_data_origins"] == ["SYNTHETIC"]
    assert info["eta_model"]["version"] == version
    assert client.get("/health").json()["model_loaded"] is True


def test_reasons_are_the_values_of_tree_explainer(model: EtaModel, samples: list[Sample]) -> None:
    rows = np.array([row(s.features, model.destinations) for s in samples[:50]])

    explained = shap.TreeExplainer(model.booster)(rows)
    contributions = model.booster.predict(rows, pred_contrib=True)

    assert explained.values.shape == (50, len(FEATURES))
    assert contributions[:, :-1] == pytest.approx(explained.values, abs=1e-6)
    assert contributions.sum(axis=1) == pytest.approx(model.booster.predict(rows), abs=1e-6)


def test_a_full_batch_with_the_model_is_fast_enough(client: TestClient) -> None:
    started = time.perf_counter()

    response = client.post("/v1/score/batch", json={"items": [VESSEL] * 1000})

    assert len(response.json()["results"]) == 1000
    # The time limit of the service is 2.5 seconds
    assert time.perf_counter() - started < 2


def test_a_version_can_be_pinned_and_a_broken_model_is_ignored(
    trained: tuple[Path, dict], tmp_path: Path
) -> None:
    directory, metadata = trained
    assert eta_model.load(directory, metadata["version"]) is not None
    assert eta_model.load(directory, "20200101-0000") is None
    assert eta_model.load(tmp_path) is None
    (tmp_path / "v1").mkdir()
    (tmp_path / "v1" / "metadata.json").write_text(json.dumps(metadata))
    (tmp_path / "v1" / "model.txt").write_text("broken")
    assert eta_model.load(tmp_path) is None


def test_the_shipped_model_loads() -> None:
    assert app.state.eta_model is not None
    assert app.state.eta_model.info.data_origin == "SYNTHETIC"


def test_metrics_and_an_honest_verdict() -> None:
    ferry = VesselFeatures.model_validate(VESSEL | {"mmsi": 2, "reported_eta_hours": None})
    test = [
        made("a", 1, data_origin="LIVE_DIGITRAFFIC", agent_eta_hours=22.0, typed_in=True),
        made("b", 2, data_origin="LIVE_DIGITRAFFIC", features=ferry),
    ]

    metrics = evaluate(test, [25.0, 21.0], ferries={2})

    # 240 nm at 12 knots are 20 hours, the arrival came after 21
    assert metrics["all"]["model"] == {"n": 2, "mae": 2.0, "p90": 3.6}
    assert metrics["all"]["distance_speed"]["mae"] == 1.0
    assert metrics["all"]["reported_eta"]["n"] == 1
    assert metrics["arrival time equals the ETA"]["agent_eta"]["mae"] == 1.0
    assert metrics["ferries"]["model"]["mae"] == 0.0
    assert "neither" not in metrics
    assert "does **not** beat distance_speed in the group 'all'" in verdict(metrics)


def test_frequent_ships() -> None:
    ferry = [made(f"f{i}", i % 14, mmsi=2) for i in range(12)]
    assert frequent([*ferry, made("a", 0), made("b", 14)]) == {2}


def test_a_real_sample() -> None:
    at = datetime(2026, 1, 3, 12, tzinfo=UTC)
    ata = at + timedelta(hours=30)

    result = sample(7, VESSEL, at, at + timedelta(hours=28), "LIVE_DIGITRAFFIC", ata, ata)

    assert (result.voyage, result.hours, result.agent_eta_hours) == ("port-call-7", 30, 28)
    assert result.typed_in
    assert not sample(7, VESSEL, at, None, "LIVE_DIGITRAFFIC", ata, at).typed_in


def test_auto_needs_enough_real_arrivals(monkeypatch: pytest.MonkeyPatch) -> None:
    few = [made(f"{i}", i, data_origin="LIVE_DIGITRAFFIC") for i in range(299)]
    monkeypatch.setattr(train_eta, "real", lambda: few)
    assert train_eta.load("auto", 20)[0].data_origin == "SYNTHETIC"
    with pytest.raises(SystemExit):
        train_eta.load("real", 20)

    monkeypatch.setattr(train_eta, "real", lambda: [*few, made("299", 299)])
    assert len(train_eta.load("auto", 20)) == 300
