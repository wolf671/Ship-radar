--liquibase formatted sql

--changeset shipradar:0018-1
--comment: The predicted delay counts 0.15 and the others give up 15% each. Weights that somebody changed stay as they are, but backend then ignores them and uses the defaults
UPDATE app_config
SET value = '{"congestion": 0.2125, "weather": 0.17, "chokepoint": 0.17, "speed_drop": 0.1275, "news": 0.085, "disaster": 0.085, "predicted_delay": 0.15}'
WHERE key = 'risk.weights'
  AND value = '{"congestion": 0.25, "weather": 0.20, "chokepoint": 0.20, "speed_drop": 0.15, "news": 0.10, "disaster": 0.10}';
--rollback UPDATE app_config SET value = '{"congestion": 0.25, "weather": 0.20, "chokepoint": 0.20, "speed_drop": 0.15, "news": 0.10, "disaster": 0.10}' WHERE key = 'risk.weights' AND value = '{"congestion": 0.2125, "weather": 0.17, "chokepoint": 0.17, "speed_drop": 0.1275, "news": 0.085, "disaster": 0.085, "predicted_delay": 0.15}';
