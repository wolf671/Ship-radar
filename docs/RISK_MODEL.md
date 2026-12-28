# Risk model

How a vessel gets its risk score. Version of the rules: `rule-2`. With a predicted
arrival the version also names the ETA model, for example `rule-2+20261226-1049`.

**The weights and thresholds below are design choices. They are not validated:** nobody has compared the scores with real
delays or incidents. A score ranks vessels for attention. It is not a probability.

## Score

Backend scores every vessel with a position in the last 10 minutes, once a minute. Seven components between 0 and 1 are
multiplied by their weights and added up:

`score = round(100 × sum of weight × component)`, halves up.

| Component | Weight | Value from 0 to 1 |
|---|---|---|
| `congestion` | 0.2125 | Severity of the queue at the destination. Without a voyage: at the port within 50 km where the vessel lies still |
| `weather` | 0.17 | The higher of (waves in m - 2) / 4 and (wind in m/s - 12) / 13, within 300 km in the next 24 hours |
| `chokepoint` | 0.17 | Highest severity of a chokepoint within 300 km of the vessel or its remaining route |
| `speed_drop` | 0.1275 | How far the speed is below the mean of the last 6 hours. See below |
| `news` | 0.085 | Highest severity of news about a port or chokepoint within 300 km of the vessel or its remaining route |
| `disaster` | 0.085 | Highest severity of a disaster within 300 km of the vessel or its remaining route |
| `predicted_delay` | 0.15 | Hours that the predicted arrival is later than the reported ETA, divided by 24. See [below](#predicted-arrival) |

| Level | Score |
|---|---|
| LOW | 0 to 39 |
| MEDIUM | 40 to 69 |
| HIGH | 70 to 100 |

- **Unknown counts as 0.** A vessel without data therefore looks safe. The components in the vessel panel show what was found.
- **Severity** of each signal: [DATA_SOURCES.md](DATA_SOURCES.md#risk-signals).
- **Top reason:** a sentence about the component that adds the most points. When several are equal, the first in the table wins.
  Below 1 point it says "No risk factor found".
- **No HIGH from one cause:** the heaviest component adds 21.25 points, so HIGH needs at least four components.

**Speed drop.** It is `1 - speed / mean speed`, and becomes 1 from a drop of 50% for a vessel under way (`nav_status` 0) with a known
destination. It is 0 at anchor, moored, within 20 nm of the destination, and when the mean is below 2 knots: slowing down is
normal there.

**Remaining route.** The nearest precomputed shipping lane to the destination (table `sea_route`), if one passes within 100 nm.
What lies behind the vessel does not count.

**Remaining distance** (`remaining_nm`). Real nautical miles, also for simulated vessels: from the vessel to that lane, along the rest of
it, and from its end to the port. It is unknown (null) when no lane passes within 100 nm, or when the result is below the straight line
to the port, because then something is wrong. Without a distance there is no predicted arrival, and the panel says "Distance unknown". A vessel
that waits off its port has a distance in the panel but no prediction, because its voyage has ended.

**Disasters.** Forest fires and droughts are left out. They were 126 of the 188 valid events on 2026-12-25 and do not concern
ships.

**Simulated signals** count only for simulated vessels.

## Predicted arrival

`delay = predicted hours - hours to the ETA that the crew entered`. The hours come from one of two sources:

| Source | When | Shown in the vessel panel |
|---|---|---|
| ETA model (LightGBM) | ml is up, the vessel is not moored, and its destination and remaining distance are known | The three inputs that moved the prediction most |
| Remaining distance / mean speed of the last 6 hours, at least 1 knot | Otherwise, and always in backend's fallback | That it is only this estimate |

- No delay is computed without a reported ETA. An outdated one counts as unknown, for the delay and for the ETA model: it passed more than
  24 hours ago, or it is over 7 days later than the remaining distance takes at 8 knots. The crew most likely forgot to update it. Both
  limits are our own choice. Backend applies them in `JdbcFeatureBuilder.currentEta`.
- Moored vessels have no prediction.

**The model in Git is trained on synthetic data.** `ml/training/make_synthetic.py` makes up 3,000 voyages on our shipping lanes and
adds weather, queues, slow vessels and wrong ETAs. The noise is our own guess, and the model could learn exactly that guess. **Its errors
are therefore not an accuracy for real ships, and nobody knows that accuracy.** The table with both baselines is in the `MODEL_CARD.md`
of each model in `ml/models/eta_lgbm/`. The vessel panel says "Trained on synthetic voyages. Accuracy on real voyages has not
been measured. Not for navigation."

Version `20261226-1049` on 530 made-up test voyages. Mean absolute error / error that 90% stay below, in hours:

| Test samples | n | Model | Distance / mean speed | Reported ETA |
|---|---|---|---|---|
| all | 4240 | 5.6 / 14.5 | 8.9 / 18.8 | 8.8 / 20.8 |
| 0-50 nm | 872 | 2.8 / 7.2 | 4.4 / 10.2 | 6.2 / 14.3 |
| 50-200 nm | 1011 | 1.8 / 4.5 | 4.1 / 9.5 | 5.6 / 10.6 |
| 200-1000 nm | 951 | 2.6 / 6.5 | 5.0 / 9.6 | 5.6 / 10.8 |
| over 1000 nm | 1406 | 12.2 / 26.3 | 17.8 / 31.1 | 14.9 / 31.6 |
| with a reported ETA | 4037 | 5.5 / 14.4 | 9.0 / 18.7 | 8.8 / 20.8 |

- **Why synthetic:** training needs at least 300 arrivals with an earlier position, and there are none yet. Backend now keeps the features
  of live vessels once an hour (`eta_sample`), with the port agent's ETA as it was at that moment. This needs `AIS_PROVIDER=digitraffic`.
- **Train again:** see [ml/README.md](../ml/README.md). `--source auto` takes real arrivals as soon as there are 300.
- **Test:** the last 20% of the arrival dates, used once after all choices. The settings were chosen with `GroupKFold` by vessel. No voyage is
  in both parts.
- **Check it on real arrivals:** "Predicted and actual arrivals" on the dashboard. It takes the last prediction made at least 3, 6, 12 and 24 hours
  before each arrival (at most an hour earlier) and compares it with the ETA that the crew reported at that moment. Live ships arrive when their
  port says so, and only the five Finnish ports report that. Read it from about 30 arrivals on. It covers 7 days, because scores are deleted after that.
- **Reasons** are SHAP values: how far an input moved the prediction from the average of the training data. They are not causes.
- `data_origin` of a score says where the vessel's data comes from. The origin of the model is separate: `eta_model_origin`.

## Unusual behaviour

Shown next to the score. It never changes the score.

| Rule | Reason shown |
|---|---|
| More than 30 minutes between two reports in the last 3 hours | No AIS signal |
| More than 50 knots needed between two reports in the last 3 hours | Position jump |
| Under way, but within 2 nm for 3 hours with a mean speed of at least 0.5 knots | Stayed in one place |
| Draught changed by 2 m or more within 24 hours | Draught changed |

- The silence is only visible after the vessel reports again. A vessel that stays silent leaves the scoring after 10 minutes.
- For simulated vessels all these times are on their simulated clock. See "Simulator" in [ARCHITECTURE.md](ARCHITECTURE.md).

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
| `ML` | ml used the formula above, with the arrival from the ETA model |
| `RULE` | ml used the formula above, without a prediction of the ETA model |
| `RULE_FALLBACK` | ml did not answer, so backend used its copy of the formula |

The score itself is always the weighted sum. No model was trained to predict risk.

## Changing it

- **Weights in use:** `risk.weights` in the table `app_config`. Backend reads them for every run and sends them to ml. The change is
  recorded in `audit_log`. There is no endpoint for it, because the API has no login. Weights that do not add up to 1, or do not name
  all seven components, are refused, and the defaults apply. This includes weights that were changed by hand before `predicted_delay`
  existed: add it to them.
- **Default weights:** change this page, `contracts/test-vectors/rule_score.json`, `ml/app/services/rules.py` and `RiskWeights.java`
  together, add a changeset for `app_config`, and point `ml/tests/test_rules.py` at it. Tests fail when these differ.
- **Rules:** `ml/app/services/rules.py` and `JavaRuleScorer.java` are two copies. Both test suites run the same cases from
  `contracts/test-vectors/rule_score.json`. Raise the model version when a rule changes.
