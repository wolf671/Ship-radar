# AIS coverage near India and the chokepoints

Measured on 2026-12-26 at 13:09 UTC by `scripts/measure-coverage.py`, without a token, in 10 calls to [Open Waters AIS](https://openwaters.io/ais/).

**This app shows ships heard by free shore receivers. It is not every ship at sea.** One measurement is one moment: receivers go on and off.

| Area | minLat,minLon,maxLat,maxLon | Ships, last 30 min | aishub | udp | station | Stopped, heard up to 7 days ago |
|---|---|---|---|---|---|---|
| India west | 8,66,24,78 | **191** | 75 | 0 | 116 | 461 or more |
| India east and Sri Lanka | 5,78,23,92 | **33** | 33 | 0 | 0 | 81 |
| Malacca and Singapore | 0,95,8,106 | **1337** | 640 | 697 | 0 | 499 or more |
| Hormuz and Gulf | 22,48,30,60 | **335** | 159 | 0 | 176 | 500 or more |
| Aden and Bab el-Mandeb | 10,38,20,52 | **0** | 0 | 0 | 0 | 1 |
| Suez and north Red Sea | 20,32,32,40 | **50** | 50 | 0 | 0 | 164 |

- A ship is counted once per area, under the source of its last message. Buoys, base stations, rescue aircraft and fishing gear are left out.
- "Stopped" ships were moored, anchored or slower than 1 knot when last heard. Open Waters sends at most 500 of them per call.

Credits that Open Waters asks for:
- `aishub`: Open Waters AIS (https://openwaters.io/ais/). AISHub (https://www.aishub.net)
- `aisstream`: Open Waters AIS (https://openwaters.io/ais/). aisstream.io
- `barentswatch`: Open Waters AIS (https://openwaters.io/ais/). Data delivered by BarentsWatch. Contains data under the Norwegian licence for Open Government data (NLOD) distributed by the Norwegian Coastal Administration.
- `station`: Open Waters AIS (https://openwaters.io/ais/)
- `udp`: Open Waters AIS (https://openwaters.io/ais/)
