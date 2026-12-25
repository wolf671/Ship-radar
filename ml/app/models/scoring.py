"""Requests and responses of the scoring endpoints. They match contracts/ml-api.yaml."""

from datetime import date
from typing import Annotated, Literal, Self

from pydantic import AwareDatetime, BaseModel, ConfigDict, Field, model_validator

# NaN and infinity would pass the comparisons in the rules without meaning anything
STRICT = ConfigDict(allow_inf_nan=False)

Index = Annotated[float | None, Field(ge=0, le=1)]
NotNegative = Annotated[float | None, Field(ge=0)]
Weight = Annotated[float, Field(ge=0, le=1)]
Locode = Annotated[str | None, Field(pattern=r"^[A-Z]{2}[A-Z2-9]{3}$")]


class MovementStep(BaseModel):
    model_config = STRICT

    speed_delta_kn: float = Field(ge=0)
    course_delta_deg: float = Field(ge=0, le=180)
    gap_minutes: float = Field(ge=0)
    distance_jump_nm: float = Field(ge=0)


class VesselFeatures(BaseModel):
    """None means unknown, never zero."""

    model_config = STRICT

    mmsi: int = Field(ge=1, le=999_999_999)
    ts: AwareDatetime
    lat: float = Field(ge=-90, le=90)
    lon: float = Field(ge=-180, le=180)
    sog: NotNegative = None
    cog: float | None = Field(default=None, ge=0, lt=360)
    nav_status: int | None = Field(default=None, ge=0, le=15)
    ship_type: int | None = Field(default=None, ge=0, le=255)
    length_m: NotNegative = None
    draught_m: NotNegative = None
    dest_locode: Locode = None
    remaining_nm: NotNegative = None
    sog_mean_6h: NotNegative = None
    sog_std_6h: NotNegative = None
    sog_drop_ratio: float | None = None
    congestion_idx: Index = None
    congestion_locode: Locode = None
    vessels_waiting: int | None = Field(default=None, ge=0)
    vessels_usual: NotNegative = None
    wave_height_m: NotNegative = None
    wind_speed_ms: NotNegative = None
    chokepoint_idx: Index = None
    chokepoint_name: str | None = Field(default=None, max_length=100)
    news_idx: Index = None
    disaster_idx: Index = None
    reported_eta_hours: float | None = None
    gap_minutes: NotNegative = None
    implied_speed_kn: NotNegative = None
    sog_mean_3h: NotNegative = None
    radius_nm_3h: NotNegative = None
    draught_change_m: NotNegative = None
    step: MovementStep | None = None


class Weights(BaseModel):
    """How much each component counts. Design choices, not validated: see docs/RISK_MODEL.md."""

    model_config = ConfigDict(extra="forbid", frozen=True, allow_inf_nan=False)

    congestion: Weight
    weather: Weight
    chokepoint: Weight
    speed_drop: Weight
    news: Weight
    disaster: Weight
    predicted_delay: Weight

    @model_validator(mode="after")
    def add_up_to_one(self) -> Self:
        if abs(sum(self.model_dump().values()) - 1) > 0.001:
            raise ValueError("weights must add up to 1")
        return self


class VesselBatch(BaseModel):
    items: list[VesselFeatures] = Field(min_length=1, max_length=1000)


class ScoreRequest(VesselBatch):
    weights: Weights | None = None


RiskLevel = Literal["LOW", "MEDIUM", "HIGH"]
Scorer = Literal["RULE", "ML", "RULE_FALLBACK"]
DataOrigin = Literal[
    "LIVE_DIGITRAFFIC", "LIVE_OTHER", "REPLAY", "SIMULATED", "SYNTHETIC", "PAID_TRIAL"
]


class RuleScore(BaseModel):
    risk_score: int
    risk_level: RiskLevel
    components: dict[str, float]
    top_reason: str
    eta_hours: float | None
    delay_hours: float | None


class ScoreResult(RuleScore):
    model_config = ConfigDict(protected_namespaces=())

    mmsi: int
    eta_reasons: list[str]
    eta_model_origin: DataOrigin | None
    anomaly_flag: bool
    anomaly_reasons: list[str]
    model_version: str
    scorer: Scorer


class ScoreResponse(BaseModel):
    results: list[ScoreResult]


class AnomalyResult(BaseModel):
    model_config = ConfigDict(protected_namespaces=())

    mmsi: int
    anomaly_flag: bool
    anomaly_reasons: list[str]
    model_version: str


class AnomalyResponse(BaseModel):
    results: list[AnomalyResult]


class AnomalyModelInfo(BaseModel):
    version: str
    trained_at: AwareDatetime
    training_data_origins: list[DataOrigin]
    features: list[str]
    metrics: dict[str, float]


class PredictorError(BaseModel):
    n: int
    mae: float
    p90: float


class EtaModelInfo(BaseModel):
    """The part of metadata.json that others may see."""

    version: str
    trained_at: AwareDatetime
    data_origin: DataOrigin
    train_window: tuple[date, date]
    n_samples: int
    features: list[str]
    metrics_vs_baselines: dict[str, dict[str, PredictorError]]
    lightgbm_version: str


class ModelInfo(BaseModel):
    model_config = ConfigDict(protected_namespaces=())

    model_version: str
    scorer: Scorer
    trained_at: AwareDatetime | None
    training_data_origins: list[DataOrigin]
    features: list[str]
    metrics: dict[str, float]
    weights: Weights
    eta_model: EtaModelInfo | None
    anomaly_model: AnomalyModelInfo | None
