"""The trained IsolationForest. Without one, only the rules find anomalies."""

import json
import logging
import warnings
from dataclasses import dataclass
from pathlib import Path

import joblib
from sklearn.ensemble import IsolationForest
from sklearn.exceptions import InconsistentVersionWarning

from app.models.scoring import AnomalyModelInfo, MovementStep, VesselFeatures

log = logging.getLogger(__name__)

FEATURES = ["speed_delta_kn", "course_delta_deg", "gap_minutes", "distance_jump_nm"]
REASON = "Unusual change of speed, course or position (statistical model)"


def row(step: MovementStep) -> list[float]:
    return [getattr(step, name) for name in FEATURES]


@dataclass(frozen=True)
class AnomalyModel:
    forest: IsolationForest
    info: AnomalyModelInfo

    def unusual(self, vessels: list[VesselFeatures]) -> list[bool]:
        known = [i for i, v in enumerate(vessels) if v.step is not None]
        result = [False] * len(vessels)
        if known:
            predicted = self.forest.predict([row(vessels[i].step) for i in known])
            for i, value in zip(known, predicted, strict=True):
                result[i] = bool(value == -1)
        return result


def load(directory: Path) -> AnomalyModel | None:
    """The newest version, or None. A model that cannot be used must not stop the service.

    joblib files can run code when they are loaded, so the folder must hold only our own files.
    """
    versions = sorted(directory.glob("*/meta.json"))
    if not versions:
        log.warning("No anomaly model in %s: only the rules are used", directory)
        return None
    try:
        info = AnomalyModelInfo.model_validate(json.loads(versions[-1].read_text("utf-8")))
        if info.features != FEATURES:
            raise ValueError("trained on other features")
        with warnings.catch_warnings():
            warnings.simplefilter("error", InconsistentVersionWarning)
            forest = joblib.load(versions[-1].with_name("model.joblib"))
    except Exception:
        log.exception("The anomaly model in %s cannot be used", versions[-1].parent)
        return None
    log.info("Loaded anomaly model %s", info.version)
    return AnomalyModel(forest, info)
