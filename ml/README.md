# ml

Stateless FastAPI service: scoring, anomalies, ETA, explanations, news tagging, SQL drafting. Port 8000, prefix `/v1`.
Contract: [ml-api.yaml](../contracts/ml-api.yaml). So far: `/health`, `/v1/score/batch`,
`/v1/anomaly/batch` and `/v1/model/info`. How the score works: [RISK_MODEL.md](../docs/RISK_MODEL.md).

`training/` holds scripts that run by hand. Their packages are in the group `training` and not in the image.

## Train the ETA model

```
uv run --group training python training/train_eta.py --source auto
```

It prints the errors next to both baselines and writes `models/eta_lgbm/<version>/` with a model card. The newest one is used after the
next start (`ETA_MODEL_VERSION` in `.env` names another).

`auto` uses real arrivals when there are at least 300, otherwise made-up voyages. To read the real ones, set `ML_READER_PASSWORD` in `.env`,
run start again, and set the same variable in the terminal for training. Never quote errors on made-up voyages as accuracy.
