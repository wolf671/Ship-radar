# 0001. Use PostGIS, not TimescaleDB

Status: Accepted (2026-12-25)

## Context
We store vessel positions and ask mostly spatial questions: which vessels are in this area, how far is this vessel from a
port or chokepoint. The data volume is one region over a short demo period.

## Decision
PostgreSQL 18 with PostGIS 3.6, using the `postgis/postgis:18-3.6` image. Spatial columns get GiST indexes. Position
history gets a B-tree index on `(mmsi, ts)`.

## Consequences
- One extension, one maintained image, standard SQL.
- No automatic time partitioning, compression or continuous aggregates.
- If position history outgrows plain indexes, use native PostgreSQL partitioning by time first, then revisit TimescaleDB.
