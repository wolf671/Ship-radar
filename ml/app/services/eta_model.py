"""The trained LightGBM model for the hours to arrival. Without one, the rules estimate them."""

import json
import logging
from dataclasses import dataclass
from pathlib import Path

import lightgbm

from app.features.eta import FEATURES, can_predict, reason, row
from app.models.scoring import EtaModelInfo, VesselFeatures

log = logging.getLogger(__name__)

REASONS = 3


@dataclass(frozen=True)
class Prediction:
    hours: float
    reasons: list[str]


@dataclass(frozen=True)
class EtaModel:
    booster: lightgbm.Booster
    info: EtaModelInfo
    destinations: list[str]

    def predict(self, vessels: list[VesselFeatures]) -> list[Prediction | None]:
        """None for vessels without a destination or remaining distance, and for moored ones."""
        result: list[Prediction | None] = [None] * len(vessels)
        known = [i for i, v in enumerate(vessels) if can_predict(v)]
        if known:
            rows = [row(vessels[i], self.destinations) for i in known]
            # The same values as shap.TreeExplainer, but faster and without that package.
            # The last column is the average prediction, and every row adds up to its prediction
            contributions = self.booster.predict(rows, pred_contrib=True)
            for i, values in zip(known, contributions, strict=True):
                top = sorted(range(len(FEATURES)), key=lambda f: -abs(values[f]))[:REASONS]
                result[i] = Prediction(
                    max(0.0, float(values.sum())),
                    [
                        reason(FEATURES[f], vessels[i], float(values[f]))
                        for f in top
                        if abs(values[f]) >= 0.05
                    ],
                )
        return result


def load(directory: Path, version: str = "") -> EtaModel | None:
    """The given version or the newest. A model that cannot be used must not stop the service."""
    found = sorted(directory.glob("*/metadata.json"))
    if version:
        found = [path for path in found if path.parent.name == version]
    if not found:
        log.warning("No ETA model %s in %s: arrival times are estimates", version, directory)
        return None
    try:
        metadata = json.loads(found[-1].read_text("utf-8"))
        info = EtaModelInfo.model_validate(metadata)
        if info.features != FEATURES:
            raise ValueError("trained on other features")
        booster = lightgbm.Booster(model_file=found[-1].with_name("model.txt"))
        model = EtaModel(booster, info, metadata["destinations"])
    except Exception:
        log.exception("The ETA model in %s cannot be used", found[-1].parent)
        return None
    log.info("Loaded ETA model %s", info.version)
    return model
