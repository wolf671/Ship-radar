"""Trains the ETA model and compares it with two baselines. From ml/:
    uv run --group training --env-file ../.env python training/train_eta.py --source auto

auto uses real arrivals when there are at least 300, otherwise made-up voyages. The errors of a
model trained on made-up voyages say nothing about real ones.

The test set is the last 20% of the arrival dates. It is used once, after everything is chosen:
the size of the trees by cross-validation with whole ships left out, and the number of trees on
the last arrivals before the test set.
"""

import argparse
import json
import os
import subprocess
import sys
import urllib.error
import urllib.request
from collections import Counter
from collections.abc import Callable
from datetime import UTC, datetime
from pathlib import Path

import lightgbm
import numpy as np
from sklearn.model_selection import GroupKFold

sys.path.insert(0, str(Path(__file__).parents[1]))

from app.features.eta import CATEGORICAL, FEATURES, row  # noqa: E402
from training import make_synthetic  # noqa: E402
from training.samples import Sample  # noqa: E402

OUTPUT = Path(__file__).parents[1] / "models" / "eta_lgbm"
MIN_ARRIVALS = 300
TEST_SHARE = 0.2
STOPPING_SHARE = 0.15
SEED = 42
MAX_TREES = 2000
LEAVES = [15, 31, 63]
PARAMS = {
    "objective": "l1",
    "learning_rate": 0.05,
    "min_data_in_leaf": 30,
    "feature_fraction": 0.9,
    "seed": SEED,
    "deterministic": True,
    "force_row_wise": True,
    "verbosity": -1,
}
BUCKETS = [(0, 50), (50, 200), (200, 1000), (1000, float("inf"))]
# From the least to the most real, as in DataOrigin.java
ORIGINS = ["SYNTHETIC", "SIMULATED", "REPLAY", "PAID_TRIAL", "LIVE_OTHER", "LIVE_DIGITRAFFIC"]

Metrics = dict[str, dict[str, dict[str, float]]]


def load(source: str, voyages: int) -> list[Sample]:
    if source != "synthetic":
        found = real()
        arrivals = len({s.voyage for s in found})
        if arrivals >= MIN_ARRIVALS:
            print(f"Training on {arrivals} real arrivals")
            return found
        if source == "real":
            raise SystemExit(f"Only {arrivals} real arrivals, at least {MIN_ARRIVALS} are needed")
        print(f"{arrivals} real arrivals, fewer than {MIN_ARRIVALS}: using SYNTHETIC voyages")
    return make_synthetic.make(voyages)


def real() -> list[Sample]:
    if not os.environ.get("ML_READER_PASSWORD"):
        print("ML_READER_PASSWORD is not set, so real arrivals cannot be read")
        return []
    import psycopg

    from training.export_training_data import export

    try:
        return export()
    except psycopg.Error as error:
        print(f"Real arrivals cannot be read: {error}")
        return []


def split(samples: list[Sample], share: float) -> tuple[list[Sample], list[Sample]]:
    """The last share of the arrival dates goes to the second list. A voyage has one arrival, so
    it is never in both."""
    dates = sorted({s.arrived_at.date() for s in samples})
    first = dates[min(len(dates) - 1, round(len(dates) * (1 - share)))]
    before = [s for s in samples if s.arrived_at.date() < first]
    after = [s for s in samples if s.arrived_at.date() >= first]
    if not before:
        raise SystemExit("All arrivals are on one day, that is not enough")
    return before, after


def fit(
    train: list[Sample], stop: list[Sample], leaves: int, destinations: list[str]
) -> lightgbm.Booster:
    def dataset(samples: list[Sample], reference: lightgbm.Dataset | None) -> lightgbm.Dataset:
        return lightgbm.Dataset(
            matrix(samples, destinations),
            [s.hours for s in samples],
            feature_name=FEATURES,
            categorical_feature=CATEGORICAL,
            reference=reference,
        )

    data = dataset(train, None)
    return lightgbm.train(
        PARAMS | {"num_leaves": leaves},
        data,
        MAX_TREES,
        valid_sets=[dataset(stop, data)],
        callbacks=[lightgbm.early_stopping(50, verbose=False)],
    )


def matrix(samples: list[Sample], destinations: list[str]) -> np.ndarray:
    return np.array([row(s.features, destinations) for s in samples])


def choose_leaves(samples: list[Sample], destinations: list[str]) -> int:
    """Leaves out whole ships, so that the model cannot win by remembering one."""
    ships = [s.features.mmsi for s in samples]
    errors: dict[int, list[float]] = {leaves: [] for leaves in LEAVES}
    for train, held_out in GroupKFold(n_splits=4).split(samples, groups=ships):
        a, b = [samples[i] for i in train], [samples[i] for i in held_out]
        for leaves in LEAVES:
            errors[leaves].append(fit(a, b, leaves, destinations).best_score["valid_0"]["l1"])
    return min(LEAVES, key=lambda leaves: np.mean(errors[leaves]))


def distance_speed(s: Sample) -> float | None:
    v = s.features
    return None if v.sog_mean_6h is None else v.remaining_nm / max(v.sog_mean_6h, 1)


def frequent(samples: list[Sample]) -> set[int]:
    """Ships with more than 5 arrivals a week: ferries on a timetable, much easier to predict."""
    arrivals = Counter(mmsi for _, mmsi in {(s.voyage, s.features.mmsi) for s in samples})
    dates = [s.arrived_at for s in samples]
    weeks = max(1.0, (max(dates) - min(dates)).days / 7)
    return {mmsi for mmsi, count in arrivals.items() if count / weeks > 5}


def evaluate(test: list[Sample], predicted: list[float], ferries: set[int]) -> Metrics:
    predictors: dict[str, list[float | None]] = {
        "model": list(predicted),
        "distance_speed": [distance_speed(s) for s in test],
        "reported_eta": [s.features.reported_eta_hours for s in test],
        "agent_eta": [s.agent_eta_hours for s in test],
    }
    groups: dict[str, Callable[[Sample], bool]] = {"all": lambda s: True}
    for low, high in BUCKETS:
        name = f"{low}-{high:.0f} nm" if high < float("inf") else f"over {low} nm"
        groups[name] = lambda s, low=low, high=high: low <= s.features.remaining_nm < high
    groups["with a reported ETA"] = lambda s: s.features.reported_eta_hours is not None
    if any(s.data_origin != "SYNTHETIC" for s in test):
        groups["with an agent ETA"] = lambda s: s.agent_eta_hours is not None
        groups["arrival time equals the ETA"] = lambda s: s.typed_in
        groups["ferries"] = lambda s: s.features.mmsi in ferries
        groups["neither"] = lambda s: not s.typed_in and s.features.mmsi not in ferries
    result: Metrics = {}
    for name, belongs in groups.items():
        members = [i for i, s in enumerate(test) if belongs(s)]
        scores = {}
        for predictor, values in predictors.items():
            errors = [abs(values[i] - test[i].hours) for i in members if values[i] is not None]
            if errors:
                scores[predictor] = {
                    "n": len(errors),
                    "mae": round(float(np.mean(errors)), 2),
                    "p90": round(float(np.percentile(errors, 90)), 2),
                }
        if scores:
            result[name] = scores
    return result


def table(metrics: Metrics) -> str:
    names = ["model", "distance_speed", "reported_eta"]
    if any("agent_eta" in scores for scores in metrics.values()):
        names.append("agent_eta")
    lines = [
        "| Test samples | n | " + " | ".join(f"{n} MAE / P90 (h)" for n in names) + " |",
        "|---|---|" + "---|" * len(names),
    ]
    for group, scores in metrics.items():
        cells = [
            f"{scores[n]['mae']:.1f} / {scores[n]['p90']:.1f}" if n in scores else "-"
            for n in names
        ]
        lines.append(f"| {group} | {scores['model']['n']} | " + " | ".join(cells) + " |")
    return "\n".join(lines)


def verdict(metrics: Metrics) -> str:
    lost = [
        f"{baseline} in the group '{group}'"
        for group, scores in metrics.items()
        for baseline, errors in scores.items()
        if baseline != "model" and errors["mae"] <= scores["model"]["mae"]
    ]
    if lost:
        return "By mean error the model does **not** beat " + ", ".join(lost) + "."
    return "By mean error the model beats every baseline in every group of the test samples."


def git(*arguments: str) -> str:
    try:
        return subprocess.run(  # noqa: S603
            ["git", *arguments],  # noqa: S607
            cwd=Path(__file__).parent,
            capture_output=True,
            text=True,
            check=True,
        ).stdout.strip()
    except (OSError, subprocess.CalledProcessError):
        return ""


def train(samples: list[Sample], output: Path) -> dict:
    known = {s.features.dest_locode for s in samples}
    destinations = sorted(known)
    rest, test = split(samples, TEST_SHARE)
    leaves = choose_leaves(rest, destinations)
    fitting, stopping = split(rest, STOPPING_SHARE)
    booster = fit(fitting, stopping, leaves, destinations)
    predicted = np.maximum(booster.predict(matrix(test, destinations)), 0)
    metrics = evaluate(test, predicted.tolist(), frequent(samples))

    now = datetime.now(UTC)
    commit = git("rev-parse", "--short", "HEAD") or "nogit"
    version = f"{now:%Y%m%d-%H%M}-{commit}"
    arrivals = [s.arrived_at.date().isoformat() for s in rest]
    metadata = {
        "version": version,
        "trained_at": now.isoformat(timespec="seconds"),
        "data_origin": min({s.data_origin for s in samples}, key=ORIGINS.index),
        "train_window": [min(arrivals), max(arrivals)],
        "n_samples": len(rest),
        "features": FEATURES,
        "metrics_vs_baselines": metrics,
        "lightgbm_version": lightgbm.__version__,
        "n_voyages": len({s.voyage for s in rest}),
        "n_test_samples": len(test),
        "n_test_voyages": len({s.voyage for s in test}),
        "destinations": destinations,
        "params": PARAMS | {"num_leaves": leaves, "trees": booster.best_iteration},
        "uncommitted_changes": bool(git("status", "--porcelain", "--", "..")) or commit == "nogit",
    }
    directory = output / version
    directory.mkdir(parents=True)
    # write_text keeps Unix line ends on Windows too, LightGBM would not
    text = booster.model_to_string(num_iteration=booster.best_iteration)
    (directory / "model.txt").write_text(text, encoding="utf-8", newline="\n")
    (directory / "metadata.json").write_text(
        json.dumps(metadata, indent=2) + "\n", encoding="utf-8", newline="\n"
    )
    (directory / "MODEL_CARD.md").write_text(card(metadata), encoding="utf-8", newline="\n")
    return metadata


def card(m: dict) -> str:
    if m["data_origin"] == "SYNTHETIC":
        data = """**Every voyage is made up** by `ml/training/make_synthetic.py`, which describes
the recipe. There were fewer than 300 real arrivals with an earlier position. The model learned that
recipe, so the errors below show that the training works.
**They are not an estimate of the errors at sea.**"""
        limits = """- Do not quote the errors as accuracy. On real ships the model may be far worse
  than the baselines.
- The noise in the data is our own guess, and the model could learn exactly that guess."""
    else:
        data = """Hourly samples of live vessels from the table `eta_sample`, with the actual
arrival of the port call. Source: Fintraffic / digitraffic.fi, license CC 4.0 BY."""
        limits = """- Port calls whose arrival equals the ETA may hold a typed-in time, not a
  measured one. They have their own row, and so do ferries, which are easy to predict.
- Only ships that report a destination we know."""
    start, end = m["train_window"]
    params = m["params"]
    return f"""# ETA model {m["version"]}

**Not for navigation.** Predicts the hours until a ship is at its berth, to find ships that will be
later than their crew reports. It feeds `predicted_delay` in the risk score and the vessel panel.

## Data

Origin: `{m["data_origin"]}`

{data}

- Training: {m["n_samples"]} samples of {m["n_voyages"]} voyages, arrivals from {start} to {end}
- Test: {m["n_test_samples"]} samples of {m["n_test_voyages"]} voyages that arrived later.
  Used once, after all choices
- Destinations: {", ".join(m["destinations"])}

## Errors on the test voyages

{table(m["metrics_vs_baselines"])}

{verdict(m["metrics_vs_baselines"])}

- MAE is the mean absolute error, P90 the error that 90% of the samples stay below.
- `distance_speed`: remaining distance / mean speed of the last 6 hours, at least 1 knot.
- `reported_eta`: what the crew entered in AIS. Only for samples that have one.

## Limits

{limits}
- It knows only ships on the way to the destinations above, and nothing about tides or pilots.
- A sentence such as "3.0 h longer" is a SHAP value: how far that input moved the prediction from
  the average of the training data. It is not a cause.

## Details

- LightGBM {m["lightgbm_version"]}, objective {params["objective"]}, {params["num_leaves"]} leaves,
  {params["trees"]} trees, seed {params["seed"]}
- Trained at {m["trained_at"]}
- Uncommitted changes in `ml/` during training: {"yes" if m["uncommitted_changes"] else "no"}
"""


def register(url: str, m: dict) -> None:
    body = {
        "version": m["version"],
        "kind": "eta_lgbm",
        "trainedAt": m["trained_at"],
        "dataOrigin": m["data_origin"],
        "metrics": m["metrics_vs_baselines"],
        "featureList": m["features"],
    }
    if not url.startswith(("http://", "https://")):
        raise SystemExit("--register needs an http address")
    request = urllib.request.Request(  # noqa: S310
        url.rstrip("/") + "/api/v1/admin/models",
        json.dumps(body).encode(),
        {
            "Content-Type": "application/json",
            "Authorization": f"Bearer {os.environ.get('ADMIN_TOKEN', '')}",
        },
    )
    try:
        with urllib.request.urlopen(request, timeout=10):  # noqa: S310
            print(f"Registered {m['version']}")
    except urllib.error.HTTPError as error:
        raise SystemExit(f"Not registered: {error.code} {error.read().decode()}") from None
    except OSError as error:
        raise SystemExit(f"Not registered: {error}") from None


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", choices=["auto", "real", "synthetic"], default="auto")
    parser.add_argument("--voyages", type=int, default=3000, help="made-up voyages")
    parser.add_argument("--register", metavar="URL", help="backend, needs ADMIN_TOKEN")
    arguments = parser.parse_args()
    metadata = train(load(arguments.source, arguments.voyages), OUTPUT)
    print(f"\nModel {metadata['version']}, trained on {metadata['data_origin']} data\n")
    print(table(metadata["metrics_vs_baselines"]))
    print("\n" + verdict(metadata["metrics_vs_baselines"]))
    if metadata["data_origin"] == "SYNTHETIC":
        print("The voyages are made up: these errors say nothing about real ships.")
    if arguments.register:
        register(arguments.register, metadata)


if __name__ == "__main__":
    main()
