# Data sources

## Vessel data (live, replayed and simulated)

`AIS_PROVIDER` in `.env` selects one or more, separated by commas.

| Provider | What it does | Origin | Network |
|---|---|---|---|
| `simulator` (default) | 12 invented vessels on four routes to India and Sri Lanka | `SIMULATED` | none |
| `replay` | Plays `data/replay/*.jsonl` in a loop, with current timestamps | `REPLAY` | none |
| `digitraffic` | Live AIS around Finland, plus port calls | `LIVE_DIGITRAFFIC` | needed |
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
- **Names of ship masters** in port calls are removed before storing.
- **Volume:** about 28 positions per second, which is about 1.3 GB for the 48 hours we keep.

Field handling:

| Field | Meaning |
|---|---|
| Location `time`, metadata `timestamp` | Seconds, milliseconds |
| `draught` | Decimetres |
| `sog` 102.2 or more, `cog` 360, `heading` 511 | Not available: null |
| `lat` 91, `lon` 181 | Not available: the position is dropped |
| `eta` | Packed month, day, hour, minute in UTC, without a year. We take the year nearest to the message time |

On 2026-12-25, 417 of 664 usable ETAs had already passed, because crews do not always update them. Taking the next occurrence
instead would have moved 317 of them about a year ahead.

### Files in data/replay

- `digitraffic-sample.jsonl`: 190 messages of 51 cargo ships and tankers, recorded on 2026-12-25 between 10:04 and 10:06
  UTC. Source: Fintraffic / digitraffic.fi, license CC 4.0 BY.
- `sim_routes.json`: made by `ml/training/make_sim_routes.py` with [searoute](https://pypi.org/project/searoute/) 1.7.1
  (Apache-2.0). Not for navigation.
- `recorded-*.jsonl`: written when `RECORD_REPLAY=true`. Git ignores them.

### Datalastic

**Unverified:** its API, limits and terms. Check them with a real key before writing the adapter.

### Not used

aisstream.io: the project brief says it shuts down on 2026-12-31.

## Map

| Data | Source | Terms |
|---|---|---|
| Detailed map | [OpenFreeMap](https://openfreemap.org), style `liberty`. No key and no request limit (checked 2026-12-25) | Credit on the map: "© OpenFreeMap © OpenMapTiles Data from OpenStreetMap", with links |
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
- PortWatch covers only the Oresund, not the Great Belt or Little Belt. `danish_straits` is therefore the Oresund.
- `wpi_number` is empty: the World Port Index site returned HTTP 503 on 2026-12-25.
- PortWatch layers are public ArcGIS services at
  `https://services9.arcgis.com/weJ1QsnbMYJlCHdG/arcgis/rest/services/<layer>/FeatureServer/0`.
