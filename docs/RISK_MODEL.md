# Risk model

How a vessel gets its risk score. Model version: `rule-1`.

**The weights and thresholds below are design choices. They are not validated:** nobody has compared the scores with real
delays or incidents. A score ranks vessels for attention. It is not a probability.

## Score

Backend scores every vessel with a position in the last 10 minutes, once a minute. Six components between 0 and 1 are
multiplied by their weights and added up:

`score = round(100 × sum of weight × component)`, halves up.

| Component | Weight | Value from 0 to 1 |
|---|---|---|
| `congestion` | 0.25 | Severity of the queue at the destination. Without a voyage: at the port within 50 km where the vessel lies still |
| `weather` | 0.20 | The higher of (waves in m - 2) / 4 and (wind in m/s - 12) / 13, within 300 km in the next 24 hours |
| `chokepoint` | 0.20 | Highest severity of a chokepoint within 300 km of the vessel or its remaining route |
| `speed_drop` | 0.15 | How far the speed is below the mean of the last 6 hours. See below |
| `news` | 0.10 | Highest severity of news about a port or chokepoint within 300 km of the vessel or its remaining route |
| `disaster` | 0.10 | Highest severity of a disaster within 300 km of the vessel or its remaining route |

| Level | Score |
|---|---|
| LOW | 0 to 39 |
| MEDIUM | 40 to 69 |
| HIGH | 70 to 100 |

- **Unknown counts as 0.** A vessel without data therefore looks safe. The components in the vessel panel show what was found.
- **Severity** of each signal: [DATA_SOURCES.md](DATA_SOURCES.md#risk-signals).
- **Top reason:** a sentence about the component that adds the most points. When several are equal, the first in the table wins.
  Below 1 point it says "No risk factor found".
- **No HIGH from one cause:** the heaviest component adds 25 points, so HIGH needs at least four components.

**Speed drop.** It is `1 - speed / mean speed`, and becomes 1 from a drop of 50% for a vessel under way (`nav_status` 0) with a known
destination. It is 0 at anchor, moored, within 20 nm of the destination, and when the mean is below 2 knots: slowing down is
normal there.

**Remaining route.** The nearest precomputed shipping lane to the destination (table `sea_route`), if one passes within 100 nm.
Otherwise a straight line, which can cross land. What lies behind the vessel does not count.

**Disasters.** Forest fires and droughts are left out. They were 126 of the 188 valid events on 2026-12-25 and do not concern
ships.

**Simulated signals** count only for simulated vessels.

## Unusual behaviour

Shown next to the score. It never changes the score.

| Rule | Reason shown |
|---|---|
| More than 30 minutes between two reports in the last 3 hours | No AIS signal |
| More than 50 knots needed between two reports in the last 3 hours | Position jump |
| Under way, but within 2 nm for 3 hours with a mean speed of at least 0.5 knots | Stayed in one place |
| Draught changed by 2 m or more within 24 hours | Draught changed |

- The silence is only visible after the vessel reports again. A vessel that stays silent leaves the scoring after 10 minutes.
- Simulated vessels cover `SIM_SPEEDUP` times the distance they report, so backend divides their distances by it.

**Anomaly model.** ml adds "Unusual change of speed, course or position (statistical model)" when an IsolationForest finds the newest step of a vessel unusual. Inputs: change of
speed, change of course, minutes between the reports, and distance beyond what the speed explains. Without a model file, or in
backend's fallback, only the rules run.

- Version `iforest-20261225`, trained on 15,449 movements of 603 vessels: 45 minutes of live positions around Finland, recorded on 2026-12-25 and
  played back, so its origin is `REPLAY`. Source: Fintraffic / digitraffic.fi, license CC 4.0 BY.
- It flags 2% of ordinary movements by design (`contamination` 0.02). There are no labelled anomalies, so nobody knows how many flags are right.
- It knows only one winter afternoon in one region. Train it again with `ml/training/fit_anomaly.py` on a longer recording before relying on it.

## Who scores

| `scorer` | Meaning |
|---|---|
| `RULE` | ml used the formula above |
| `RULE_FALLBACK` | ml did not answer, so backend used its copy of the formula |
| `ML` | Reserved for a trained risk model. Not used yet |

Predicted ETA and delay stay empty until a model for them exists.

## Changing it

- **Weights in use:** `risk.weights` in the table `app_config`. Backend reads them for every run and sends them to ml. The change is
  recorded in `audit_log`. There is no endpoint for it, because the API has no login. Weights that do not add up to 1 are refused,
  and the defaults apply.
- **Default weights:** change this page, `contracts/test-vectors/rule_score.json`, `ml/app/services/rules.py` and `RiskWeights.java`
  together, add a changeset for `app_config`, and point `ml/tests/test_rules.py` at it. Tests fail when these differ.
- **Rules:** `ml/app/services/rules.py` and `JavaRuleScorer.java` are two copies. Both test suites run the same cases from
  `contracts/test-vectors/rule_score.json`. Raise the model version when a rule changes.
