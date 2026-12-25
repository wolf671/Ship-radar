"""The rule score and the anomaly rules, as pure functions.

backend has the same rules in JavaRuleScorer.java, for when this service is down. Change both,
together with docs/RISK_MODEL.md and contracts/test-vectors/rule_score.json.
"""

import math

from app.models.scoring import RiskLevel, RuleScore, VesselFeatures, Weights

MODEL_VERSION = "rule-2"
ANOMALY_VERSION = "anomaly-rules-1"
DEFAULT_WEIGHTS = Weights(
    congestion=0.2125,
    weather=0.17,
    chokepoint=0.17,
    speed_drop=0.1275,
    news=0.085,
    disaster=0.085,
    predicted_delay=0.15,
)

UNDER_WAY = 0
AT_ANCHOR = 1
MOORED = 5


def clamp(value: float) -> float:
    return min(max(value, 0.0), 1.0)


def rounded(value: float, digits: int = 0) -> float:
    """Halves go up, as in Java. The tiny addition repairs sums such as 39.49999999999999."""
    factor = 10**digits
    return math.floor(value * factor + 0.5 + 1e-9) / factor


def congestion(v: VesselFeatures) -> float:
    return v.congestion_idx or 0.0


def weather(v: VesselFeatures) -> float:
    waves = 0.0 if v.wave_height_m is None else clamp((v.wave_height_m - 2) / 4)
    wind = 0.0 if v.wind_speed_ms is None else clamp((v.wind_speed_ms - 12) / 13)
    return max(waves, wind)


def chokepoint(v: VesselFeatures) -> float:
    return v.chokepoint_idx or 0.0


def speed_drop(v: VesselFeatures) -> float:
    if v.sog_drop_ratio is None or v.nav_status in (AT_ANCHOR, MOORED):
        return 0.0
    if v.remaining_nm is not None and v.remaining_nm <= 20:
        return 0.0
    if v.sog_drop_ratio >= 0.5 and v.nav_status == UNDER_WAY and v.remaining_nm is not None:
        return 1.0
    return clamp(v.sog_drop_ratio)


def news(v: VesselFeatures) -> float:
    return v.news_idx or 0.0


def disaster(v: VesselFeatures) -> float:
    return v.disaster_idx or 0.0


def estimated_hours(v: VesselFeatures) -> float | None:
    """The arrival without the ETA model: the remaining distance at the mean speed."""
    if v.remaining_nm is None or v.sog_mean_6h is None or v.nav_status == MOORED:
        return None
    return v.remaining_nm / max(v.sog_mean_6h, 1)


def delay(v: VesselFeatures, eta_hours: float | None) -> float | None:
    """An ETA that passed more than a day ago was most likely never updated."""
    reported = v.reported_eta_hours
    if eta_hours is None or reported is None or reported < -24:
        return None
    return rounded(eta_hours - reported, 2)


# The first of several equal components gives the reason
COMPONENTS = {
    "congestion": congestion,
    "weather": weather,
    "chokepoint": chokepoint,
    "speed_drop": speed_drop,
    "news": news,
    "disaster": disaster,
}


def level(score: float) -> RiskLevel:
    return "HIGH" if score >= 70 else "MEDIUM" if score >= 40 else "LOW"


def score(
    v: VesselFeatures, weights: Weights = DEFAULT_WEIGHTS, predicted_hours: float | None = None
) -> RuleScore:
    """predicted_hours comes from the ETA model. Without it, distance and speed give an estimate."""
    eta_hours = estimated_hours(v) if predicted_hours is None else predicted_hours
    eta_hours = None if eta_hours is None else rounded(eta_hours, 2)
    delay_hours = delay(v, eta_hours)
    points = {name: 100 * getattr(weights, name) * c(v) for name, c in COMPONENTS.items()}
    points["predicted_delay"] = 100 * weights.predicted_delay * clamp((delay_hours or 0) / 24)
    total = int(rounded(min(sum(points.values()), 100.0)))
    top = max(points, key=points.__getitem__)
    return RuleScore(
        risk_score=total,
        risk_level=level(total),
        components={name: rounded(value, 2) for name, value in points.items()},
        top_reason=reason(top, v, delay_hours) if points[top] >= 1 else "No risk factor found",
        eta_hours=eta_hours,
        delay_hours=delay_hours,
    )


def reason(component: str, v: VesselFeatures, delay_hours: float | None) -> str:
    match component:
        case "congestion":
            return congestion_reason(v)
        case "weather":
            parts = []
            if v.wave_height_m is not None:
                parts.append(f"waves up to {rounded(v.wave_height_m, 1):.1f} m")
            if v.wind_speed_ms is not None:
                parts.append(f"wind up to {rounded(v.wind_speed_ms):.0f} m/s")
            return "Rough weather: " + ", ".join(parts)
        case "chokepoint":
            return f"Traffic disruption at {v.chokepoint_name or 'a strait'}, on or near the route"
        case "speed_drop":
            drop = f"{rounded(100 * (v.sog_drop_ratio or 0)):.0f}%"
            return (
                f"Speed dropped to {rounded(v.sog or 0, 1):.1f} knots, "
                f"{drop} below the average of the last 6 hours"
            )
        case "news":
            return "Disruptive news about the route or destination"
        case "predicted_delay":
            late = rounded(delay_hours or 0)
            return f"Predicted to arrive {late:.0f} hours after the reported ETA"
        case _:
            return "Disaster alert near the vessel or its route"


def congestion_reason(v: VesselFeatures) -> str:
    if v.congestion_locode is None or v.vessels_waiting is None:
        return "Port congestion"
    ships = f"{v.vessels_waiting} {'ship' if v.vessels_waiting == 1 else 'ships'}"
    text = (
        f"Waiting at {v.congestion_locode} anchorage: {ships} queued"
        if v.nav_status == AT_ANCHOR
        else f"Queue at {v.congestion_locode}: {ships} waiting"
    )
    if v.vessels_usual and v.vessels_waiting / v.vessels_usual >= 1.5:
        text += f", {rounded(v.vessels_waiting / v.vessels_usual):.0f}x normal"
    return text


def anomalies(v: VesselFeatures) -> list[str]:
    reasons = []
    if v.gap_minutes is not None and v.gap_minutes > 30:
        reasons.append(f"No AIS signal for {rounded(v.gap_minutes):.0f} minutes")
    if v.implied_speed_kn is not None and v.implied_speed_kn > 50:
        reasons.append(
            f"Position jump: {rounded(v.implied_speed_kn):.0f} knots needed between two reports"
        )
    if (
        v.nav_status == UNDER_WAY
        and v.radius_nm_3h is not None
        and v.radius_nm_3h < 2
        # Many ships lie still without changing their status
        and v.sog_mean_3h is not None
        and v.sog_mean_3h >= 0.5
    ):
        reasons.append("Under way for 3 hours, but stayed within 2 nm")
    if v.draught_change_m is not None and v.draught_change_m >= 2:
        reasons.append(f"Draught changed by {rounded(v.draught_change_m, 1):.1f} m within 24 hours")
    return reasons
