# Data sources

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
