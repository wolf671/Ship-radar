# Changelog

Format: [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

### Added
- `START_HERE.md`: how to start the project, for people who have never used Docker or GitHub.
- Open Waters AIS: live ships near India, Malacca, Hormuz, Bab el-Mandeb and Suez. Off until `OPENWATERS_CONTACT` is set, `OPENWATERS_TOKEN` is optional.
- Page "Coverage": ships per area and receiver network, and when they were last heard. `GET /api/v1/coverage`.
- `GET /api/v1/vessels/map?bbox=` with all ships of an area, and `q` to search in `GET /api/v1/vessels`.
- Column `position_source` in `vessel`, `vessel_position`, `voyage` and `risk_score`: who heard a `LIVE_OTHER` ship.
- `scripts/measure-coverage.py`, which counts the ships that Open Waters AIS hears. `docs/COVERAGE.md`.
- A dark control room as the new look, and a light theme that is remembered. `docs/UI_GUIDE.md`.
- Search with Ctrl+K for ships, ports and pages. A bell with alerts, and one health dot with details.
- A dock on the map for the layers and views, filters with a count, and arrows that show the course of ships.
- Loading, empty and error states with "Try again" on every page.
- One clock for simulated ships (`SimClock`, `fn_vessel_time()`). Their ETAs, hours to arrival, AIS gaps and implied speeds use it. The vessel panel shows
  the simulated date and "Simulated clock, 10x speed". API: `remainingNm` and `simulatedClock` in the vessel detail.
- Port of Suez, with an approximate anchorage and shipping lanes.
- Sanity tests of distance, speed and ETA for every demo voyage and for recorded real ships.

### Changed
- `start.bat --live` runs Digitraffic, Open Waters AIS and the simulator together. Simulated ships stay where fewer than 10 live ships are heard.
- The map loads the ships of the visible area only, and no longer at most 500. Fleet and search ask the server page by page.
- The reporting views leave out the position, speed and course of ships from Open Waters AIS, because these may not be passed on.
- Optimus UI replaces Angular Material. Inter and the icons come with the app.
- The ship panel is now a drawer with the tabs Overview, Why, Voyage and History. "Vessels" is now "Fleet" and "Dashboard" is "Insights". Addresses are the same.
- A label in the top bar replaces the orange strip about simulated data.
- A message about a ship that turned HIGH closes after 15 seconds. The bell keeps the alert.
- The remaining distance is unknown when it would be below the straight line, or when no shipping lane is near. The panel then says "Distance unknown".
- ETA model `20261226-1049`, with the same errors as before. Versions are `YYYYMMDD-HHMM`, without a Git hash.
- The note about the model: "Trained on synthetic voyages. Accuracy on real voyages has not been measured. Not for navigation."
- The migration empties the ETAs and predicted hours of simulated ships that were stored on the old clock.

### Fixed
- A download from GitHub did not build: `.gitignore` left out the source of the page "Coverage".
- The password of `app_readonly` is saved in a transaction of its own. Before, "Ask" failed in tests when another transaction was rolled back.
- The distance left of simulated ships was divided by `SIM_SPEEDUP`: 312 nm instead of 3,121 nm.
- The distance left of live ships could be a few nautical miles below the straight line to the port.
- "Average predicted delay" was -521 hours with live ships. Old ETAs that crews never updated were read as months ahead. They now count as
  unknown, for the delay and for the ETA model, which they misled too: 140 hours instead of 3 for a ship 10 nm from its port.

## [1.0.0] - 2026-12-26

### Added
- Phase 11: an offline demo that tells the same story after every start: a ship turns HIGH at Bab el-Mandeb, a queue at Nhava Sheva, a cyclone near
  Colombo. `data/replay/demo_timeline.json`, `docs/DEMO_SCRIPT.md`.
- Start options `--offline`, with a demo database of its own, and `--live`. Colours, a log per start in `logs/`, and clear messages for a full disk
  and failed downloads.
- A message on every page when a ship turns HIGH, with a link that moves the map there.
- Page "About": origins and badges, sources and licences, and what is not real.
- `scripts/check-all`: all tests and linters and a search for secrets, in Docker. A GitHub workflow runs it. `npm run lint` with angular-eslint.
- `/actuator/info` with the version.
- Dashboard section "Predicted and actual arrivals": how far the arrival model and the crew were off, 3 to 24 hours before each arrival of the
  last 7 days. Real and simulated ships are never mixed. `GET /api/v1/reports/eta-accuracy`, view `v_eta_accuracy`.
- Phase 10: dashboard with key figures, ships at risk by port, late ships per port that lead to the vessel panel, congestion per port, and average
  delay by route and chokepoint. Every chart names its data origins and has a table and a CSV download.
- `GET /api/v1/reports/*`: seven read-only reports, one of them CSV files of the reporting views.
- View `v_score_history_daily` and table `risk_daily`, which keep the daily risk per port after the scores are deleted.
- Database user `bi_reader` for Power BI and Metabase, off until `BI_READER_PASSWORD` is set, and an optional Metabase (`--profile bi`).
  `docs/BI.md`.
- Phase 9: questions in plain language. The page "Ask" and `POST /api/v1/ask` turn a question into SQL, check it and show a table, a chart and
  the SQL. Eight questions work without an LLM.
- One sentence that explains a MEDIUM or HIGH score in the vessel panel, from `GET /api/v1/vessels/{mmsi}/explanation`.
- News tags from ml: relevance, places, category and severity.
- Claude as an optional LLM: `LLM_PROVIDER`, `LLM_MODEL` and `ANTHROPIC_API_KEY`. The default is `none`, which contacts nobody.
- Schema `reporting` with five views, the only thing the database user `app_readonly` can read. `docs/SECURITY.md`.
- Phase 8: predicted arrival. A LightGBM model, trained on synthetic voyages, predicts the hours to arrival and names the three inputs that
  moved the prediction most. The vessel panel compares it with the reported ETA.
- `ml/training/train_eta.py`, which compares the model with two baselines and writes a model card.
- `POST /api/v1/admin/models`, protected by `ADMIN_TOKEN` and off without it. Backend records the model that ml uses by itself.
- Hourly training data of live vessels (`eta_sample`), readable by `ml_reader`. Settings `ADMIN_TOKEN`, `ML_READER_PASSWORD` and
  `ETA_MODEL_VERSION`.
- Phase 7: risk scores. ml scores with weighted rules and finds unusual behaviour (`/v1/score/batch`, `/v1/anomaly/batch`,
  `/v1/model/info`). Backend scores every active vessel once a minute and uses the same rules itself when ml is down.
- The vessel panel shows what adds to the score, unusual behaviour and who scored it. "Highest risk" shows the scorer.
- `docs/RISK_MODEL.md`, shared test cases in `contracts/test-vectors`, and shipping lanes to the demo ports (`sea_route`).
- Simulated storms, marked as such, where the simulated vessels have their incidents.
- Phase 6: risk signals from Open-Meteo, GDACS, GDELT and IMF PortWatch, and port congestion from our own vessel data. Page
  "Signals", signal layers on the map, "as of" dates for chokepoints, and the state of each source on the dashboard.
- `DEMO_MODE=offline` now also covers the signals: recorded and made-up data from `data/fixtures`, no outside request.
- Backend contract: `active` filter, `url` and `asOf` for signals, `asOf` for chokepoints.
- Phase 5: web app with a live map (vessels, ports, chokepoints, filters, vessel details with a 6 hour track), pages for
  vessels, ports, risk and service status, origin badges, a demo banner and the credits for map and data.
- A bundled map for use without internet access. It is also used when the online map does not load within 5 seconds.
- Backend contract: `lengthM` in vessel lists, and `predictedEta` in the vessel detail, null until scoring exists.
- Phase 4: REST API for vessels, tracks, scores, ports, congestion, chokepoints, top risk and signals, and the live stream
  `GET /api/v1/stream/vessels`. Errors are problem details that name the invalid parameter.
- View `v_vessel_latest`, and a test that compares the backend contract with the running API.
- `GET /api/v1/system/status` also reports the database, the active providers, every data source and `DEMO_MODE`.
- Phase 3: AIS ingest with simulator, replay and Digitraffic providers, Finnish port calls, voyage tracking, provider
  status and an hourly purge of old positions. The simulator is the default and needs no network.
- Settings: `REPLAY_SPEED`, `RECORD_REPLAY`, `DATALASTIC_API_KEY`. `AIS_PROVIDER`, `SIM_SPEEDUP` and `DIGITRAFFIC_USER`
  are now used.
- Phase 2: database schema (14 tables) with `data_origin` checks, change history in `audit_log`, position purge function,
  read-only roles and demo seed data.
- `LIQUIBASE_CONTEXTS` setting. Remove `demo` from it to start without demo data.
- `docs/SCHEMA.md`, generated by `scripts/schema-doc.sh`, and `docs/DATA_SOURCES.md`.
- Phase 1: hello-world backend, ml and web services with health checks, `docker-compose.yml`, and start, stop and reset
  scripts for Windows, Mac and Linux.
- `GET /api/v1/system/ping` in the backend contract.
- Phase 0: project rules, architecture document, ADRs 0001 to 0004, OpenAPI 3.1 contracts for ml and backend, folder
  stubs, editor, Git and environment templates.
- `LIVE_OTHER` data origin for live data from providers other than Digitraffic.

### Changed
- The backend switches off JIT in PostgreSQL: the scoring query took 1.8 seconds, now 0.3.
- Signals in the web app are loaded every 15 seconds instead of every minute.
- The region button "Baltic live" is now "Baltic", because it also shows replayed ships.
- Backend contract 0.6.0. The `reporting` views have new column names, for example `ships_total` instead of `inbound_ships`.
- stop and reset also cover the optional Metabase. reset deletes what was saved in it.
- ml contract 0.4.0: `/v1/explain`, `/v1/news/tag` and `/v1/ask/sql` have final requests and answers, and fall back to templates instead of
  answering 503.
- News that an LLM or the keyword rules call irrelevant no longer count in a score.
- Risk scores have a seventh component, `predicted_delay` (0.15). The other weights shrink to 85%. Weights in `app_config` that were changed by
  hand stay as they are, but are ignored until they name all seven components.
- Scores have `etaHours` and `delayHours`, also without the model: then from distance and mean speed.
- ml contract: up to 1,000 vessels per request, optional weights, movement data and the anomaly model.
- The simulator starts with 6 hours of history, and its slow vessel changes speed every hour.
- `port_congestion_daily` has one row per port, day and source, and `/ports/{locode}/congestion` returns them all.
- `DEMO_MODE` accepts only `auto` (new default) or `offline`. An existing `.env` with `offline` keeps the bundled map.
- The simulator moves its vessels every 4 seconds instead of 10.
- Backend contract: `/vessels/{mmsi}/scores` replaces `/risk/history`, `/stream/vessels` replaces `/stream`, `/vessels` is
  paged, the track is GeoJSON, and `ingestMode` is gone. Planned parts are marked `x-planned`.
- Requests fail after 5 seconds without a database instead of 30.
- Backend contract: `Port` and `Chokepoint` have a required `source`, and their `dataOrigin` may be null.
- ml contract: `/health` returns `"status": "ok"` instead of `"UP"`.
- Backend contract: `SystemStatus` requires only `mlAvailable` until ingest and scoring exist.

### Fixed
- Backend starts outside Docker with the default data folder.
