from typing import Annotated

from fastapi import APIRouter, Depends, Request

from app.features.eta import FEATURES
from app.models.scoring import (
    AnomalyResponse,
    AnomalyResult,
    ModelInfo,
    ScoreRequest,
    ScoreResponse,
    ScoreResult,
    VesselBatch,
    VesselFeatures,
)
from app.services import rules
from app.services.anomaly_model import REASON, AnomalyModel
from app.services.eta_model import EtaModel, Prediction

router = APIRouter(prefix="/v1", tags=["scoring"])


def anomaly_model(request: Request) -> AnomalyModel | None:
    return request.app.state.anomaly_model


def eta_model(request: Request) -> EtaModel | None:
    return request.app.state.eta_model


Model = Annotated[AnomalyModel | None, Depends(anomaly_model)]
Eta = Annotated[EtaModel | None, Depends(eta_model)]


def find_anomalies(items: list[VesselFeatures], model: AnomalyModel | None) -> list[list[str]]:
    unusual = model.unusual(items) if model else [False] * len(items)
    return [
        rules.anomalies(v) + ([REASON] if flag else [])
        for v, flag in zip(items, unusual, strict=True)
    ]


@router.post("/score/batch")
def score_batch(request: ScoreRequest, model: Model, eta: Eta) -> ScoreResponse:
    weights = request.weights or rules.DEFAULT_WEIGHTS
    found = find_anomalies(request.items, model)
    predicted = eta.predict(request.items) if eta else [None] * len(request.items)
    return ScoreResponse(
        results=[
            ScoreResult(
                **rules.score(v, weights, p.hours if p else None).model_dump(),
                **source(eta, p),
                mmsi=v.mmsi,
                anomaly_flag=bool(reasons),
                anomaly_reasons=reasons,
            )
            for v, reasons, p in zip(request.items, found, predicted, strict=True)
        ]
    )


def source(eta: EtaModel | None, prediction: Prediction | None) -> dict:
    """ML only where the ETA model was used."""
    if eta is None or prediction is None:
        return {
            "eta_reasons": [],
            "eta_model_origin": None,
            "model_version": rules.MODEL_VERSION,
            "scorer": "RULE",
        }
    return {
        "eta_reasons": prediction.reasons,
        "eta_model_origin": eta.info.data_origin,
        "model_version": f"{rules.MODEL_VERSION}+{eta.info.version}",
        "scorer": "ML",
    }


@router.post("/anomaly/batch")
def detect_anomalies(request: VesselBatch, model: Model) -> AnomalyResponse:
    version = rules.ANOMALY_VERSION + (f"+{model.info.version}" if model else "")
    return AnomalyResponse(
        results=[
            AnomalyResult(
                mmsi=v.mmsi,
                anomaly_flag=bool(reasons),
                anomaly_reasons=reasons,
                model_version=version,
            )
            for v, reasons in zip(request.items, find_anomalies(request.items, model), strict=True)
        ]
    )


@router.get("/model/info", tags=["system"])
def get_model_info(model: Model, eta: Eta) -> ModelInfo:
    info = eta.info if eta else None
    rule_features = [
        "congestion_idx",
        "wave_height_m",
        "wind_speed_ms",
        "chokepoint_idx",
        "sog",
        "sog_mean_6h",
        "sog_drop_ratio",
        "nav_status",
        "remaining_nm",
        "news_idx",
        "disaster_idx",
        "reported_eta_hours",
    ]
    return ModelInfo(
        model_version=rules.MODEL_VERSION + (f"+{info.version}" if info else ""),
        scorer="ML" if info else "RULE",
        trained_at=info.trained_at if info else None,
        training_data_origins=[info.data_origin] if info else [],
        features=list(dict.fromkeys(rule_features + (FEATURES if info else []))),
        metrics=(
            {f"mae_hours_{name}": e.mae for name, e in info.metrics_vs_baselines["all"].items()}
            if info
            else {}
        ),
        weights=rules.DEFAULT_WEIGHTS,
        eta_model=info,
        anomaly_model=model.info if model else None,
    )
