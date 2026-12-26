#!/usr/bin/env bash
# Runs every check of the project: backend, ml, web, contracts and secrets. Needs only Docker.
set -u
cd "$(dirname "$0")/.." || exit 1
check() { docker compose -f scripts/check-all.yml "$@"; }
docker info >/dev/null 2>&1 || { echo 'ERROR: Docker is not running.' >&2; exit 1; }

check down >/dev/null 2>&1
check up --build ml web contracts secrets
# On its own: some of its tests measure time
check up backend

failed=0
echo
for service in backend ml web contracts secrets; do
  code=$(check ps -a --format '{{.ExitCode}}' "$service")
  if [ "$code" = 0 ]; then echo "  ok      $service"; else echo "  FAILED  $service"; failed=1; fi
done
check down >/dev/null 2>&1
exit $failed
