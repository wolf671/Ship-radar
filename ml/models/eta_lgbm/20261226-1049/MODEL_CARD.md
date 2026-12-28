# ETA model 20261226-1049

**Not for navigation.** Predicts the hours until a ship is at its berth, to find ships that will be
later than their crew reports. It feeds `predicted_delay` in the risk score and the vessel panel.

## Data

Origin: `SYNTHETIC`

**Every voyage is made up** by `ml/training/make_synthetic.py`, which describes
the recipe. There were fewer than 300 real arrivals with an earlier position. The model learned that
recipe, so the errors below show that the training works.
**They are not an estimate of the errors at sea.**

- Training: 19760 samples of 2470 voyages, arrivals from 2026-01-03 to 2026-10-16
- Test: 4240 samples of 530 voyages that arrived later.
  Used once, after all choices
- Destinations: AEJEA, FIHEL, FIHMN, FIKTK, FIRAU, FITKU, INMAA, INMUN, INNSA, LKCMB, OMSLL, SGSIN

## Errors on the test voyages

| Test samples | n | model MAE / P90 (h) | distance_speed MAE / P90 (h) | reported_eta MAE / P90 (h) |
|---|---|---|---|---|
| all | 4240 | 5.6 / 14.5 | 8.9 / 18.8 | 8.8 / 20.8 |
| 0-50 nm | 872 | 2.8 / 7.2 | 4.4 / 10.2 | 6.2 / 14.3 |
| 50-200 nm | 1011 | 1.8 / 4.5 | 4.1 / 9.5 | 5.6 / 10.6 |
| 200-1000 nm | 951 | 2.6 / 6.5 | 5.0 / 9.6 | 5.6 / 10.8 |
| over 1000 nm | 1406 | 12.2 / 26.3 | 17.8 / 31.1 | 14.9 / 31.6 |
| with a reported ETA | 4037 | 5.5 / 14.4 | 9.0 / 18.7 | 8.8 / 20.8 |

By mean error the model beats every baseline in every group of the test samples.

- MAE is the mean absolute error, P90 the error that 90% of the samples stay below.
- `distance_speed`: remaining distance / mean speed of the last 6 hours, at least 1 knot.
  The distance is always real nautical miles along the sea route, for simulated ships too.
- `reported_eta`: what the crew entered in AIS. Only for samples that have one.

## Limits

- Do not quote the errors as accuracy. On real ships the model may be far worse
  than the baselines.
- The noise in the data is our own guess, and the model could learn exactly that guess.
- It knows only ships on the way to the destinations above, and nothing about tides or pilots.
- A sentence such as "3.0 h longer" is a SHAP value: how far that input moved the prediction from
  the average of the training data. It is not a cause.

## Details

- LightGBM 4.7.0, objective l1, 63 leaves,
  613 trees, seed 42
- Trained at 2026-12-26T10:49:22+00:00
