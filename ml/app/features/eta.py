"""Inputs of the ETA model. Training and serving both use `row`, so they cannot drift apart."""

import math
from datetime import UTC

from app.models.scoring import VesselFeatures

FEATURES = [
    "remaining_nm",
    "sog",
    "sog_mean_6h",
    "sog_std_6h",
    "ship_type",
    "length_m",
    "draught_m",
    "hour_of_day",
    "day_of_week",
    "dest_locode",
    "congestion_idx",
    "wave_height_m",
    "wind_speed_ms",
    "chokepoint_idx",
    "reported_eta_hours",
]
CATEGORICAL = ["ship_type", "dest_locode"]
SHIP_TYPES = {6: "passenger ship", 7: "cargo ship", 8: "tanker"}
MOORED = 5


def can_predict(v: VesselFeatures) -> bool:
    return v.remaining_nm is not None and v.dest_locode is not None and v.nav_status != MOORED


def row(v: VesselFeatures, destinations: list[str]) -> list[float]:
    """Unknown values are NaN. So are destinations that the model has never seen."""
    ts = v.ts.astimezone(UTC)
    special = {
        "ship_type": None if v.ship_type is None else ship_type(v.ship_type),
        "hour_of_day": ts.hour,
        "day_of_week": ts.weekday(),
        "dest_locode": (
            destinations.index(v.dest_locode) if v.dest_locode in destinations else None
        ),
    }
    values = [special[name] if name in special else getattr(v, name) for name in FEATURES]
    return [math.nan if value is None else float(value) for value in values]


def ship_type(code: int) -> int:
    """The first digit of the AIS code for passenger, cargo and tanker, 0 for everything else."""
    return code // 10 if code // 10 in SHIP_TYPES else 0


def reason(feature: str, v: VesselFeatures, hours: float) -> str:
    """One SHAP value in words: how far the feature moved the prediction from the average."""
    return f"{fact(feature, v)}: {abs(hours):.1f} h {'longer' if hours > 0 else 'shorter'}"


def fact(feature: str, v: VesselFeatures) -> str:
    value = None if feature in ("hour_of_day", "day_of_week") else getattr(v, feature)
    match feature:
        case "hour_of_day":
            return f"Time of day ({v.ts.astimezone(UTC):%H}:00 UTC)"
        case "day_of_week":
            return f"Day of the week ({v.ts.astimezone(UTC):%A})"
        case "ship_type":
            kind = "unknown" if value is None else SHIP_TYPES.get(ship_type(value), "other ship")
            return f"Type of ship ({kind})"
        case "dest_locode":
            return f"Destination {value}"
        case "reported_eta_hours" if value is not None and value < 0:
            return f"Reported ETA passed {-value:.1f} h ago"
    if value is None:
        return f"{UNKNOWN[feature]} not known"
    return KNOWN[feature].format(value)


KNOWN = {
    "remaining_nm": "{:.0f} nm left to sail",
    "sog": "Speed now {:.1f} knots",
    "sog_mean_6h": "Mean speed of the last 6 hours {:.1f} knots",
    "sog_std_6h": "Speed varied by {:.1f} knots in the last 6 hours",
    "length_m": "Ship length {:.0f} m",
    "draught_m": "Draught {:.1f} m",
    "congestion_idx": "Queue at the destination, severity {:.2f}",
    "wave_height_m": "Waves up to {:.1f} m",
    "wind_speed_ms": "Wind up to {:.0f} m/s",
    "chokepoint_idx": "Disruption at a strait on the route, severity {:.2f}",
    "reported_eta_hours": "Crew reports arrival in {:.1f} h",
}
UNKNOWN = {
    "remaining_nm": "Distance",
    "sog": "Speed",
    "sog_mean_6h": "Mean speed",
    "sog_std_6h": "Variation of speed",
    "length_m": "Ship length",
    "draught_m": "Draught",
    "congestion_idx": "Queue at the destination",
    "wave_height_m": "Waves",
    "wind_speed_ms": "Wind",
    "chokepoint_idx": "Disruption on the route",
    "reported_eta_hours": "Reported ETA",
}
