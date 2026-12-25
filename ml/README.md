# ml

Stateless FastAPI service: scoring, anomalies, ETA, explanations, news tagging, SQL drafting. Port 8000, prefix `/v1`.
Contract: [ml-api.yaml](../contracts/ml-api.yaml). So far: `/health`, `/v1/score/batch`,
`/v1/anomaly/batch` and `/v1/model/info`. How the score works: [RISK_MODEL.md](../docs/RISK_MODEL.md).

`training/` holds scripts that run by hand. Their packages are in the group `training` and not in the image.
