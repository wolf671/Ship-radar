#!/usr/bin/env bash
# Builds and starts Ship Risk Radar, waits until it is healthy and opens the browser. Safe to run again.
# Works with the bash 3.2 that ships with macOS. Set NO_BROWSER=1 to skip opening the browser.
set -u
cd "$(dirname "$0")" || exit 1
project=ship-risk-radar

fail() { printf '\nERROR: %b\n' "$1" >&2; exit 1; }
docker_running() { docker info >/dev/null 2>&1; }

# a) Docker CLI
command -v docker >/dev/null 2>&1 ||
  fail "Docker is not installed. Install Docker Desktop, then run this again:\n  https://www.docker.com/products/docker-desktop/"

# b) Docker daemon
if ! docker_running; then
  [ "$(uname -s)" = Darwin ] && open -a Docker 2>/dev/null ||
    fail "Docker is not running. Start it, then run this again."
  printf 'Starting Docker Desktop (up to 90 seconds) '
  deadline=$((SECONDS + 90))
  until docker_running; do
    [ "$SECONDS" -lt "$deadline" ] ||
      fail 'Docker Desktop did not start within 90 seconds. Open it, wait until it says "running", then run this again.'
    printf '.'; sleep 3
  done
  echo ' ready'
fi

# c) Compose v2
docker compose version >/dev/null 2>&1 || fail "Docker Compose v2 is missing. Update Docker Desktop."

# d) .env
if [ ! -f .env ]; then
  cp .env.example .env
  echo 'Created .env from .env.example'
fi
setting() { # name, default
  value=$(sed -n "s/^[[:space:]]*$1[[:space:]]*=[[:space:]]*//p" .env | tail -n 1 | tr -d '\r' | sed 's/[[:space:]]*$//')
  echo "${value:-$2}"
}

# e) postgis/postgis has no arm64 build
if [ "$(uname -s)" = Darwin ] && [ "$(sysctl -n hw.optional.arm64 2>/dev/null)" = 1 ] &&
   [ -z "${DB_IMAGE:-}" ] && [ -z "$(setting DB_IMAGE '')" ]; then
  export DB_IMAGE=imresamu/postgis:18-3.6
fi

# f) Ports
port_used() { (exec 3<>"/dev/tcp/127.0.0.1/$1") 2>/dev/null; }
check_port() { # name, default
  port=$(setting "$1" "$2")
  port_used "$port" || return 0
  [ -z "$(docker ps -q --filter "publish=$port" --filter "label=com.docker.compose.project=$project")" ] || return 0
  container=$(docker ps --filter "publish=$port" --format '{{.Names}}' | head -n 1)
  if [ -n "$container" ]; then
    owner="Docker container '$container'"
  else
    owner=$(lsof -nP -iTCP:"$port" -sTCP:LISTEN 2>/dev/null | awk 'NR==2 {print "process \047" $1 "\047 (PID " $2 ")"}')
  fi
  fail "Port $port is already used by ${owner:-another process}.\nStop it, or set $1 to a free port in .env, then run this again."
}
check_port WEB_PORT 4200
check_port BACKEND_PORT 8080
check_port ML_PORT 8000
check_port DB_PORT 5433

# g) Build and start. Compose's own wait is not used, so that a failure can show the right logs.
echo 'Building and starting. The first run downloads images and can take several minutes.'
# Without this, every build gets a new image ID and unchanged containers are recreated
export BUILDX_NO_DEFAULT_ATTESTATIONS=1
up_failed=0
docker compose up -d --build || up_failed=1

# h) Wait for health. Migrations (and later the demo seed) run in backend at startup.
health() {
  id=$(docker compose ps -aq "$1")
  [ -n "$id" ] || { echo missing; return; }
  docker inspect -f '{{if eq .State.Status "running"}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' "$id"
}
deadline=$((SECONDS + 300))
[ "$up_failed" = 1 ] || printf 'Waiting for the services '
while :; do
  not_ready='' give_up=$up_failed
  for service in db ml backend web; do
    state=$(health "$service")
    [ "$state" = healthy ] && continue
    not_ready="$not_ready $service"
    case $state in exited|dead|missing) give_up=1 ;; esac
  done
  [ -n "$not_ready" ] || break
  if [ "$give_up" = 1 ] || [ "$SECONDS" -ge "$deadline" ]; then
    echo
    docker compose ps -a
    for service in $not_ready; do
      printf '\n--- last 50 log lines: %s ---\n' "$service"
      docker compose logs --no-color --tail 50 "$service"
    done
    fail "Not healthy:$not_ready. See the output above."
  fi
  printf '.'; sleep 2
done
echo ' all healthy'

# j) and k)
ui="http://localhost:$(setting WEB_PORT 4200)"
cat <<EOF

  UI       $ui
  API      http://localhost:$(setting BACKEND_PORT 8080)/swagger-ui.html
  ML docs  http://localhost:$(setting ML_PORT 8000)/docs

Stop with ./stop.sh. Delete all data and start fresh with ./reset.sh.
EOF
if [ -z "${NO_BROWSER:-}" ]; then
  if [ "$(uname -s)" = Darwin ]; then open "$ui"; else xdg-open "$ui" >/dev/null 2>&1 || true; fi
fi
