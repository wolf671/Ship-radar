# Data sources

## Vessel data (live, replayed and simulated)

`AIS_PROVIDER` in `.env` selects one or more, separated by commas. `DEMO_MODE=live` (`start.bat --live`) runs `digitraffic`, `openwaters` and
`simulator` together, whatever `AIS_PROVIDER` says.

| Provider | What it does | Origin | Network |
|---|---|---|---|
| `simulator` (default) | 12 invented vessels on four routes to India and Sri Lanka | `SIMULATED` | none |
| `replay` | Plays `data/replay/*.jsonl` in a loop, with current timestamps | `REPLAY` | none |
| `digitraffic` | Live AIS around Finland, plus port calls | `LIVE_DIGITRAFFIC` | needed |
| `openwaters` | Live AIS near India and the main chokepoints. Needs `OPENWATERS_CONTACT` | `LIVE_OTHER` | needed |
| `datalastic` | Placeholder, never contacts the provider | `PAID_TRIAL` | none |

`replay` and `digitraffic` cannot run together, because both write positions for the same real vessels.

### Digitraffic (Fintraffic)

Checked against the live service on 2026-12-25. Docs: [marine traffic](https://www.digitraffic.fi/en/marine-traffic/),
[instructions](https://www.digitraffic.fi/en/support/instructions/), [Swagger](https://meri.digitraffic.fi/swagger/).

| Use | Endpoint | How often |
|---|---|---|
| Positions, vessel data | MQTT 3.1.1, `wss://meri.digitraffic.fi:443/mqtt`, topics `vessels-v2/+/location`, `vessels-v2/+/metadata`, `vessels-v2/status` | stream |
| State at the start | `GET https://meri.digitraffic.fi/api/ais/v1/vessels` and `/api/ais/v1/locations` | once per start |
| Port calls | `GET https://meri.digitraffic.fi/api/port-call/v1/port-calls` | every 15 minutes |

- **Licence:** CC BY 4.0. Show "Source: Fintraffic / digitraffic.fi, license CC 4.0 BY" with a link to the
  [licence](https://creativecommons.org/licenses/by/4.0/). The map shows it for live and replayed
  vessels.
- **Headers:** `Accept-Encoding: gzip` is mandatory (406 without it). `Digitraffic-User` names the application: set
  `DIGITRAFFIC_USER` in `.env`, without personal data.
- **Limits:** 60 REST requests per minute and address without the user header, more with it, then HTTP 429. 5 MQTT requests
  per minute. We wait at least 15 seconds between connection attempts, and up to 5 minutes after repeated failures.
- **Port calls v1** will be removed after 2027-07-01. `/api/port-call/v2/visits` is the pilot successor.
- **History of port calls:** v1 accepts date filters (`from`, `to`, `ataFrom`, `ataTo`, `etaFrom`, `etaTo` and more, also `mmsi`, `imo` and
  `locode`) and answered back to June 2023. It returns at most 1,000 calls, and only the last 24 hours without a filter. v2 has
  `fromDateTime` and `toDateTime`. **AIS has no history:** it returns only the newest position. Old port calls can therefore not be used to
  train an ETA model.
- **ATA equal to ETA:** 194 of 546 calls from 14 to 21 December 2026 have exactly the same time for both, so somebody may have typed in the
  estimate. Training reports these arrivals separately, and ferries too: 390 of the calls were ships with more than 5 calls that week.
- **Names of ship masters** in port calls are removed before storing.
- **Anomaly model** in `ml/models/anomaly`: trained on 45 minutes of recorded positions. Only the model is in Git, not the recording.
- **Volume:** about 28 positions per second, which is about 1.3 GB for the 48 hours we keep.

Field handling:

| Field | Meaning |
|---|---|
| Location `time`, metadata `timestamp` | Seconds, milliseconds |
| `draught` | Decimetres |
| `sog` 102.2 or more, `cog` 360, `heading` 511 | Not available: null |
| `lat` 91, `lon` 181 | Not available: the position is dropped |
| `eta` | Packed month, day, hour, minute in UTC, without a year. We take the year nearest to the message time, but never more than 60 days ahead |

On 2026-12-25, 417 of 664 usable ETAs had already passed, because crews do not always update them. Taking the next occurrence
instead would have moved 317 of them about a year ahead.

An ETA more than 60 days ahead is an old one of last year. On 2026-12-28, 165 of 989 live ETAs that had not passed by more than a day were that far
ahead, and only one of those ships was over 100 m long and under way. Its destination was "NA".

### Open Waters AIS

Checked on 2026-12-26 against its [documentation](https://openwaters.io/api/ais/) and `/openapi.json`. How many ships it hears: [COVERAGE.md](COVERAGE.md).

| Use | Endpoint | How often |
|---|---|---|
| Ships of an area | `GET https://ais.openwaters.io/v1/vessels?kind=vessel&max_age=30m&bbox=minLat,minLon,maxLat,maxLon` | each part once a minute |
| Details of a ship | `GET https://ais.openwaters.io/v1/vessels/{mmsi}` | when a user opens the ship, then not again for 24 hours |

- **Switch it on:** Open Waters asks every app who runs it. Put an email or web address in `OPENWATERS_CONTACT` in `.env`. It is sent to
  ais.openwaters.io in the `User-Agent` of every request, and to nobody else. Without it, or with `DEMO_MODE=offline`, nothing is requested, and
  the page "Coverage" says why.
- **Areas:** India west, India east and Sri Lanka, Malacca and Singapore, Hormuz and Gulf, Aden and Bab el-Mandeb, Suez and north Red Sea. One
  call may cover 100 square degrees, or 400 with a token. `Area.split` cuts the six areas into 10 parts, or 6 with a token.
- **Limits:** 20 area calls a minute, 60 with a token, 120 of any kind. `CallLimit` counts them all. If the parts did not fit, they would take
  turns. After HTTP 429 nothing is sent until `Retry-After` has passed, because each further call makes the lock-out longer.
- **Token:** optional, `OPENWATERS_TOKEN`. One only: the terms forbid several to get past the limits.
- **Origin:** `LIVE_OTHER`, and `position_source` names the receiver network: `aishub`, `station`, `udp`, `barentswatch`, `kystverket`.
- **Left out:** records that Open Waters has from Digitraffic, because we get those ourselves, and from aisstream.io (see [Not used](#not-used)).
  Buoys, base stations and aircraft too.
- **The same ship from two providers:** the newest position wins, so a ship is on the map once. Its name and destination stay those of the other
  provider while that one heard it in the last hour.
- **Storage:** one row per ship and 5 minutes, which moves with the ship until the next 5 minutes begin. Rows and scores are kept for 72 hours.
  Digitraffic positions keep their 48 hours. These ships are scored every 5 minutes.
- **Simulated ships** stay, with their badge, where fewer than 10 live ships are heard.

**Licence and credit.** Free for non-commercial use, with a credit wherever the data is shown. Not for navigation.
See the [licence page](https://openwaters.io/ais/faq/license/).

| Network | Credit or licence |
|---|---|
| all | "Open Waters AIS" with a link to https://openwaters.io/ais/ |
| `aishub` | "AISHub" with a link to https://www.aishub.net |
| `barentswatch`, `kystverket` | Norwegian licence for Open Government data (NLOD) 2.0 |
| `station`, `udp` | Volunteers of Open Waters, Open Database License (ODbL) 1.0 |

The map, "Coverage" and "About" show the credits.

**Do not pass the positions on.** AISHub forbids that from 2027-01-01 and allows credited displays and statistics. So `lat`, `lon`, speed and
course are empty for these ships in the reporting views, which feed the CSV files, BI tools and the page "Ask". There is no download of them.

### Files in data/replay

- `digitraffic-sample.jsonl`: 190 messages of 51 cargo ships and tankers, recorded on 2026-12-25 between 10:04 and 10:06
  UTC. Source: Fintraffic / digitraffic.fi, license CC 4.0 BY.
- `sim_routes.json`: made by `ml/training/make_sim_routes.py` with [searoute](https://pypi.org/project/searoute/) 1.7.1
  (Apache-2.0). Not for navigation.
- `recorded-*.jsonl`: written when `RECORD_REPLAY=true`. Git ignores them.

### Sea routes

`sea_route`: 192 shipping lanes from the demo ports and from Suez, Rotterdam, Shanghai, Cape Town and Fremantle to the first 12 demo ports, made by
`ml/training/make_sea_routes.py` with searoute 1.7.1 (Apache-2.0). Not for navigation. The 12 lanes to Suez are those from Suez, reversed.

### Datalastic

**Unverified:** its API, limits and terms. Check them with a real key before writing the adapter.

### Not used

aisstream.io: it shuts down on 2026-12-31, and we found no terms for reuse. Positions that Open Waters has from there are dropped.

## Risk signals

Backend polls these sources (`com.shipradar.signal`). Checked against the live services on 2026-12-25. None needs a key.

| Source | Endpoint | How often | Licence and credit |
|---|---|---|---|
| `open-meteo` | `GET https://marine-api.open-meteo.com/v1/marine` and `https://api.open-meteo.com/v1/forecast` | hourly | CC BY 4.0: "Weather data by Open-Meteo.com" with a link. The free API is for **non-commercial use only** |
| `gdacs` | `GET https://www.gdacs.org/gdacsapi/api/events/geteventlist/SEARCH` | every 30 minutes | Credit "GDACS" with a link. **Unverified:** its terms page has a disclaimer, but no clear licence |
| `gdelt` | `GET https://api.gdeltproject.org/api/v2/doc/doc` | one of 6 queries every 5 minutes | Free use with the credit "The GDELT Project" and a link to https://www.gdeltproject.org |
| `portwatch` | `GET https://services9.arcgis.com/weJ1QsnbMYJlCHdG/arcgis/rest/services/<layer>/FeatureServer/0/query` | every 12 hours | See [Attribution](#attribution) |
| `ais` | none: we count vessels in our own data | every 10 minutes | That of the vessel data |

Severity runs from 0 to 1:

| Type | Severity |
|---|---|
| `WEATHER` | (highest waves of the next 24 hours - 2 m) / 4 |
| `DISASTER` | Red 1.0, Orange 0.6, Green 0.2 |
| `NEWS` | 0.3 if the title contains strike, attack, closure, congestion, storm or delay, else 0.1. Interim, until ml tags the news |
| `CHOKEPOINT` | How far the ships per day of the last 7 days are below normal, divided by 0.5. Normal is the mean of the last 28 days, or of the same 28 days one year earlier. The higher result counts |
| `CONGESTION` | Waiting vessels / the larger of 3 and the 90th percentile of the last 7 days |

- **Every request** has a 10 second timeout (GDELT 30) and up to 2 retries after a timeout or a server error, 2 and 4
  seconds later (GDELT 10 and 20). Refusals such as 429 are not retried.
- **After a restart** a source is asked again only when its interval has passed since the last success.
- **`DEMO_MODE=offline`:** nothing is requested. `data/fixtures/<source>.json` is read instead, with its times moved to the
  present.
- **With `auto` and no internet**, a source shows its error on the dashboard and its last signals stay until they expire.
  Fixtures are not used.

**Open-Meteo.** Limits: 600 calls per minute, 5,000 per hour, 10,000 per day. Each place counts as one call. We ask for at
most 150 cells of 1 degree, so at most 7,200 calls a day. A cell with a demo port uses the position of the port, others the
centre. `cell_selection=sea` is needed, or most coastal points have no waves.

**GDACS.** 100 events per page, so we read all pages. Always send `alertlevel`: without it, green events are missing. An
answer can contain an event twice. Times are UTC without saying so. Events that GDACS calls current stay valid for 24 hours
after each run, however long ago they started (droughts last months).

**GDELT.** It asks for at most one request every 5 seconds, but answered 429 to 4 of 5 requests sent 5 minutes apart. The TLS handshake
alone took 12 to 14 seconds. Titles are untrusted text written by others: control characters are removed, only http and https
links are kept, and the web app shows them as text. Some results have nothing to do with the query. A port or chokepoint is
linked only when the title names it.

**IMF PortWatch.** Layers: `Daily_Chokepoints_Data` (`date`, `portid`, `n_total`), `Daily_Ports_Data` (`date`, `portid`,
`portcalls`), and `PortWatch_chokepoints_database` and `PortWatch_ports_database` to check the ids. The fields are read and
logged first. Rows are fetched again only when `dataLastEditDate` changes. Data is updated weekly, ends some days ago, and
the newest days are provisional, so the web app shows "As of".
- Ids: Hormuz `chokepoint6`, Bab el-Mandeb `chokepoint4`, Malacca `chokepoint5`, Suez `chokepoint1`, INNSA `port776`, INMUN
  `port777`, INMAA `port235`, LKCMB `port254`. None is missing. Search by id: a search by name (`LIKE`) timed out.
- Why last year counts too: Hormuz fell from 53 to about 3 ships a day in March 2026. Compared with the last 28 days only,
  its severity would be 0. The same comparison raises Oresund from 0.10 to 0.41 and Malacca from 0.06 to 0.20, which can
  also be ordinary change between years.
- `Daily_Trade_Data` no longer exists.

**Congestion.** Vessels slower than 0.5 knots whose latest position is inside an anchorage rectangle. The origin is the least
real among the vessels within 50 km, so ports in India are `SIMULATED` in the demo. Ports without any vessel nearby in the last
24 hours have no signal. `port_congestion_daily` keeps the highest count of each day (`ais`) and the port calls of PortWatch
(`portwatch`) in separate rows.

**Simulated incidents.** While the simulator runs, backend adds six made-up signals (`simulated-incidents`): a storm, a cyclone, a closure
and news at Bab el-Mandeb, and a storm and a smaller cyclone off Nhava Sheva. They are marked `SIMULATED`, their titles start with
"[Simulated]", and they count only for simulated vessels. The made-up closure replaces the live value of Bab el-Mandeb on the map and
the Ports page, with a badge.

**The story of the offline demo.** With `DEMO_MODE=offline` and the simulator, these incidents wait for their minute in
`data/replay/demo_timeline.json`, counted from the start of backend: the strait at minute 1, the queue at minute 3 (without the made-up storm off Nhava
Sheva), and a storm and a cyclone near Colombo at minute 5. See [DEMO_SCRIPT.md](DEMO_SCRIPT.md).

### Files in data/fixtures

`open-meteo.json`, `gdacs.json` and `portwatch.json` are real answers of 2026-12-25, shortened, and marked `REPLAY`. The headlines in
`gdelt.json` are made up, start with "[Demo]" and are marked `SYNTHETIC`.

## Map

| Data | Source | Terms |
|---|---|---|
| Detailed map | [OpenFreeMap](https://openfreemap.org), style `dark`, recoloured in the browser. No key and no request limit (checked 2026-12-25) | Credit on the map: "© OpenFreeMap © OpenMapTiles Data from OpenStreetMap", with links |
| Bundled map, `web/public/assets/geo/ne_110m_land.geojson` | [Natural Earth](https://www.naturalearthdata.com) 1:110m land, v5.1.2, from the `nvkelso/natural-earth-vector` repository | Public domain |

With the detailed map, the browser contacts `tiles.openfreemap.org`, which sees the user's IP address and the map area.
`DEMO_MODE=offline` prevents that.

## Demo reference data

| Data | Source | Fetched | Terms |
|---|---|---|---|
| Demo port coordinates and `portwatch_id` | [IMF PortWatch](https://portwatch.imf.org), layer `PortWatch_ports_database` | 2026-12-25 | See below |
| Chokepoint centres and `portwatch_id` | IMF PortWatch, layer `PortWatch_chokepoints_database` | 2026-12-25 | See below |
| Chokepoint radii | Our own estimates | - | - |
| Anchorage rectangles | Made up for the demo, 3 to 15 km from each port. Not official anchorages | - | - |
| Vessels 999000001 to 999000012 | Made up. Stored as `SIMULATED` | - | - |

## Attribution

"Source: International Monetary Fund, PortWatch", with a link to https://portwatch.imf.org. Show it in the UI wherever these
ports or chokepoints appear.

The [IMF's general terms](https://www.imf.org/en/About/copyright-and-terms) allow reuse of its statistical data with
attribution, and ask for permission before commercial use. **Unverified:** whether PortWatch has terms of its own. Check
that before any commercial use.

## Notes

- Coordinates are rounded to 5 decimals (about 1 metre).
- PortWatch gives Nhava Sheva the code `IN BOM` and Chennai no code. We use the UN/LOCODEs `INNSA` and `INMAA`.
- Suez is `As Suways` (`port71`) there, looked up on 2026-12-26. Its UN/LOCODE is `EGSUZ`.
- PortWatch covers only the Oresund, not the Great Belt or Little Belt. `danish_straits` is therefore the Oresund.
- `wpi_number` is empty: the World Port Index site returned HTTP 503 on 2026-12-25.
- PortWatch layers are public ArcGIS services at
  `https://services9.arcgis.com/weJ1QsnbMYJlCHdG/arcgis/rest/services/<layer>/FeatureServer/0`.
