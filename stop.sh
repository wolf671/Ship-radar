#!/usr/bin/env bash
cd "$(dirname "$0")" || exit 1
# Without the profile, an optional Metabase would keep running
exec docker compose --profile bi down
