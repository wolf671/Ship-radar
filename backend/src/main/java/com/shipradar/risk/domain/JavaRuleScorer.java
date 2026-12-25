package com.shipradar.risk.domain;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The rules of ml, for when ml is down. ml/app/services/rules.py is the other copy: change both, together with
 * docs/RISK_MODEL.md and contracts/test-vectors/rule_score.json. The anomaly model and
 * the ETA model exist only in ml.
 */
public final class JavaRuleScorer {

    static final String MODEL_VERSION = "rule-2";

    private static final int UNDER_WAY = 0;
    private static final int AT_ANCHOR = 1;
    private static final int MOORED = 5;

    private JavaRuleScorer() {
    }

    public static Score score(VesselFeatures v, RiskWeights weights) {
        // The first of several equal components gives the reason
        Map<String, Double> points = new LinkedHashMap<>();
        points.put("congestion", 100 * weights.congestion() * orZero(v.congestionIdx()));
        points.put("weather", 100 * weights.weather() * weather(v));
        points.put("chokepoint", 100 * weights.chokepoint() * orZero(v.chokepointIdx()));
        points.put("speed_drop", 100 * weights.speedDrop() * speedDrop(v));
        points.put("news", 100 * weights.news() * orZero(v.newsIdx()));
        points.put("disaster", 100 * weights.disaster() * orZero(v.disasterIdx()));
        Double etaHours = estimatedHours(v);
        Double delayHours = delay(v, etaHours);
        points.put("predicted_delay", 100 * weights.predictedDelay() * Math.clamp(orZero(delayHours) / 24, 0.0, 1.0));

        double total = 0;
        String top = "congestion";
        for (Map.Entry<String, Double> component : points.entrySet()) {
            total += component.getValue();
            if (component.getValue() > points.get(top)) {
                top = component.getKey();
            }
        }
        double score = rounded(Math.min(total, 100), 0);
        String reason = points.get(top) >= 1 ? reason(top, v, delayHours) : "No risk factor found";
        points.replaceAll((name, value) -> rounded(value, 2));
        List<String> anomalies = anomalies(v);
        return new Score(v.mmsi(), score, RiskLevel.of(score), points, reason, etaHours, delayHours,
                List.of(), null, !anomalies.isEmpty(), anomalies, MODEL_VERSION, Scorer.RULE_FALLBACK);
    }

    /** The arrival without the ETA model: the remaining distance at the mean speed. */
    private static Double estimatedHours(VesselFeatures v) {
        if (v.remainingNm() == null || v.sogMean6h() == null || is(v, MOORED)) {
            return null;
        }
        return rounded(v.remainingNm() / Math.max(v.sogMean6h(), 1), 2);
    }

    /** An ETA that passed more than a day ago was most likely never updated. */
    private static Double delay(VesselFeatures v, Double etaHours) {
        Double reported = v.reportedEtaHours();
        return etaHours == null || reported == null || reported < -24 ? null : rounded(etaHours - reported, 2);
    }

    private static double weather(VesselFeatures v) {
        double waves = v.waveHeightM() == null ? 0 : Math.clamp((v.waveHeightM() - 2) / 4, 0.0, 1.0);
        double wind = v.windSpeedMs() == null ? 0 : Math.clamp((v.windSpeedMs() - 12) / 13, 0.0, 1.0);
        return Math.max(waves, wind);
    }

    private static double speedDrop(VesselFeatures v) {
        if (v.sogDropRatio() == null || is(v, AT_ANCHOR) || is(v, MOORED)) {
            return 0;
        }
        if (v.remainingNm() != null && v.remainingNm() <= 20) {
            return 0;
        }
        if (v.sogDropRatio() >= 0.5 && is(v, UNDER_WAY) && v.remainingNm() != null) {
            return 1;
        }
        return Math.clamp(v.sogDropRatio(), 0.0, 1.0);
    }

    private static String reason(String component, VesselFeatures v, Double delayHours) {
        return switch (component) {
            case "congestion" -> congestionReason(v);
            case "weather" -> {
                List<String> parts = new ArrayList<>();
                if (v.waveHeightM() != null) {
                    parts.add("waves up to " + text(v.waveHeightM(), 1) + " m");
                }
                if (v.windSpeedMs() != null) {
                    parts.add("wind up to " + text(v.windSpeedMs(), 0) + " m/s");
                }
                yield "Rough weather: " + String.join(", ", parts);
            }
            case "chokepoint" -> "Traffic disruption at %s, on or near the route"
                    .formatted(v.chokepointName() == null ? "a strait" : v.chokepointName());
            case "speed_drop" -> "Speed dropped to %s knots, %s%% below the average of the last 6 hours"
                    .formatted(text(orZero(v.sog()), 1), text(100 * v.sogDropRatio(), 0));
            case "news" -> "Disruptive news about the route or destination";
            case "predicted_delay" -> "Predicted to arrive %s hours after the reported ETA"
                    .formatted(text(orZero(delayHours), 0));
            default -> "Disaster alert near the vessel or its route";
        };
    }

    private static String congestionReason(VesselFeatures v) {
        if (v.congestionLocode() == null || v.vesselsWaiting() == null) {
            return "Port congestion";
        }
        int waiting = v.vesselsWaiting();
        String ships = waiting + (waiting == 1 ? " ship" : " ships");
        String text = is(v, AT_ANCHOR) ? "Waiting at %s anchorage: %s queued".formatted(v.congestionLocode(), ships)
                : "Queue at %s: %s waiting".formatted(v.congestionLocode(), ships);
        double usual = orZero(v.vesselsUsual());
        return usual > 0 && waiting / usual >= 1.5 ? text + ", " + text(waiting / usual, 0) + "x normal" : text;
    }

    static List<String> anomalies(VesselFeatures v) {
        List<String> reasons = new ArrayList<>();
        if (v.gapMinutes() != null && v.gapMinutes() > 30) {
            reasons.add("No AIS signal for " + text(v.gapMinutes(), 0) + " minutes");
        }
        if (v.impliedSpeedKn() != null && v.impliedSpeedKn() > 50) {
            reasons.add("Position jump: " + text(v.impliedSpeedKn(), 0) + " knots needed between two reports");
        }
        // Many ships lie still without changing their status, so the speed counts too
        if (is(v, UNDER_WAY) && v.radiusNm3h() != null && v.radiusNm3h() < 2
                && v.sogMean3h() != null && v.sogMean3h() >= 0.5) {
            reasons.add("Under way for 3 hours, but stayed within 2 nm");
        }
        if (v.draughtChangeM() != null && v.draughtChangeM() >= 2) {
            reasons.add("Draught changed by " + text(v.draughtChangeM(), 1) + " m within 24 hours");
        }
        return List.copyOf(reasons);
    }

    private static boolean is(VesselFeatures v, int navStatus) {
        return v.navStatus() != null && v.navStatus() == navStatus;
    }

    private static double orZero(Double value) {
        return value == null ? 0 : value;
    }

    /** Halves go up, as in ml. The tiny addition repairs sums such as 39.49999999999999. */
    private static double rounded(double value, int digits) {
        double factor = Math.pow(10, digits);
        return Math.floor(value * factor + 0.5 + 1e-9) / factor;
    }

    private static String text(double value, int digits) {
        return String.format(Locale.ROOT, "%." + digits + "f", rounded(value, digits));
    }
}
