# Changelog

Format: [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

### Added
- Phase 1: hello-world backend, ml and web services with health checks, `docker-compose.yml`, and start, stop and reset
  scripts for Windows, Mac and Linux.
- `GET /api/v1/system/ping` in the backend contract.
- Phase 0: project rules, architecture document, ADRs 0001 to 0004, OpenAPI 3.1 contracts for ml and backend, folder
  stubs, editor, Git and environment templates.
- `LIVE_OTHER` data origin for live data from providers other than Digitraffic.

### Changed
- ml contract: `/health` returns `"status": "ok"` instead of `"UP"`.
- Backend contract: `SystemStatus` requires only `mlAvailable` until ingest and scoring exist.
