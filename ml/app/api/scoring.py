from typing import Annotated

from fastapi import APIRouter, Depends, Request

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

router = APIRouter(prefix="/v1", tags=["scoring"])


def anomaly_model(request: Request) -> AnomalyModel | None:
    return request.app.state.anomaly_model


Model = Annotated[AnomalyModel | None, Depends(anomaly_model)]


def find_anomalies(items: list[VesselFeatures], model: AnomalyModel | None) -> list[list[str]]:
    unusual = model.unusual(items) if model else [False] * len(items)
    return [
        rules.anomalies(v) + ([REASON] if flag else [])
        for v, flag in zip(items, unusual, strict=True)
    ]


@router.post("/score/batch")
def score_batch(request: ScoreRequest, model: Model) -> ScoreResponse:
    weights = request.weights or rules.DEFAULT_WEIGHTS
    found = find_anomalies(request.items, model)
    return ScoreResponse(
        results=[
            ScoreResult(
                **rules.score(v, weights).model_dump(),
                mmsi=v.mmsi,
                anomaly_flag=bool(reasons),
                anomaly_reasons=reasons,
                model_version=rules.MODEL_VERSION,
                scorer="RULE",
            )
            for v, reasons in zip(request.items, found, strict=True)
        ]
    )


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
def get_model_info(model: Model) -> ModelInfo:
    return ModelInfo(
        model_version=rules.MODEL_VERSION,
        scorer="RULE",
        trained_at=None,
        training_data_origins=[],
        features=[
            "congestion_idx",
            "wave_height_m",
            "wind_speed_ms",
            "chokepoint_idx",
            "sog_drop_ratio",
            "nav_status",
            "remaining_nm",
            "news_idx",
            "disaster_idx",
        ],
        metrics={},
        weights=rules.DEFAULT_WEIGHTS,
        anomaly_model=model.info if model else None,
    )
