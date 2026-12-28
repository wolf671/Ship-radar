# Reports and BI tools

The dashboard, the CSV files and BI tools read the same views in the schema `reporting`, so they show the same numbers. Columns:
[SCHEMA.md](SCHEMA.md).

| View | One row per | Good for |
|---|---|---|
| `v_risk_flat` | ship with a score in the last 24 hours | Tables, maps (`lat`, `lon`), filters |
| `v_port_risk_summary` | port | Ships at risk by destination, waiting ships |
| `v_congestion_trend` | port, day and source, 90 days | Lines per port. Filter on `source` |
| `v_delay_by_route` | route or chokepoint | Average delay. Filter on `kind` |
| `v_score_history_daily` | port and day | Risk over time |
| `v_eta_accuracy` | arrival and time before it (3, 6, 12, 24 hours), 7 days | Error of the arrival model against the crew's ETA |
| `v_vessel_latest` | ship seen in the last 24 hours | Latest position |

## Read the numbers correctly

- **Every row has `data_origin`.** Show it in each report, or filter on it. Never present `SIMULATED` or `SYNTHETIC` rows as real.
  `origin_mix` counts the origins behind a total, like `LIVE_DIGITRAFFIC 20, SIMULATED 1`.
- **Ships from Open Waters AIS** (`LIVE_OTHER`) have no `lat`, `lon`, speed or course here, because its positions may be shown but not passed on.
  They count in all totals except the arrival accuracy and the daily risk history.
- **Predicted delays** come from a model trained on synthetic voyages while `eta_model_origin` is `SYNTHETIC`. Also show the number of voyages
  (`n`): with one or two, an average says little.
- **`v_eta_accuracy`: only the `LIVE_*` rows measure the model.** Simulated ships are never slowed down by queues or storms, so the model predicts them
  too late.
- **Simulated ships have their own clock.** Their `reported_eta` and `predicted_eta`, and all times and hours in `v_eta_accuracy`, are on it.
  `ts`, `scored_at` and all other times are real. Do not subtract one from the other.
- Do not add up `n` over `v_delay_by_route`: a voyage counts in its route and in every chokepoint on it.
- Only 13 ports are known. Ships to other places have no `dest_locode` and are missing in the views per port.
- `median_wait_hours` is always empty. Nothing calculates it yet.
- The history starts when the app first runs. Days on which it did not run are missing. Days are in UTC.

## CSV

"Table" below each chart has a link. Or open `http://localhost:8080/api/v1/reports/v_risk_flat.csv`, with any view of the table above. Text that
a spreadsheet would run as a formula, such as a ship name that starts with `=`, gets an apostrophe in front.

## Switch the login on

BI tools log in as `bi_reader`. It can read these seven views and nothing else. The login is off until it has a password:

1. Set `BI_READER_PASSWORD` in `.env` to a password of your own.
2. Run start again.

To switch it off, empty the setting and run start. Connections that are already open stay until they close.

## Power BI Desktop

**Not verified:** Power BI was not available here. The same login was tested with `psql` and Metabase.

1. Get data > PostgreSQL database.
2. Server `localhost:5433`, database `shipradar`. Choose Import, and refresh by hand.
3. Sign in under "Database", not "Windows", with `bi_reader` and your password.
4. If it complains about encryption, switch off the encrypted connection for this source. The local database has no certificate.
5. Pick the views under `reporting`.

## Metabase (optional)

Metabase is not part of the normal start. The first time it downloads about 900 MB:

```
docker compose --profile bi up -d metabase
```

1. Open http://localhost:3000. To use another port, set `METABASE_PORT` in `.env`.
2. Create your administrator account. It exists only in this Metabase.
3. Add a PostgreSQL database: host `db`, port `5432`, database `shipradar`, user `bi_reader` and your password. Limit the schemas to `reporting`.

The host is `db` and not `localhost`, because Metabase runs next to the database in Docker. It listens on this computer only, and usage tracking
and update checks are off. Metabase keeps its settings, and with them the database password, in the volume `metabase-data`.

stop also stops Metabase. **reset also deletes what you saved in it.**
