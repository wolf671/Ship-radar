# 0004. Ingest runs in the Spring backend

Status: Accepted (2026-12-25)

## Context
Provider data could be ingested by backend, by ml or by a separate worker with a queue.

## Decision
Provider adapters run as scheduled jobs inside backend. Each implements a port in the feature's `application/` package.
Live and replay sources implement the same port.

## Alternatives
- Ingest in ml: gives the database a second writer and makes ml stateful.
- Separate worker with Kafka: more to run and debug than one region's traffic justifies.

## Consequences
- One writer, and one place for validation, unit conversion and `data_origin`.
- Ingest and API share a process, so a slow provider must not block requests. Timeouts are mandatory.
- Running two backend instances would ingest twice. Run one, or add a database lock first.
