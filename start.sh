#!/usr/bin/env bash
# Builds and starts Ship Risk Radar, waits until it is healthy and opens the browser. Safe to run again.
#   --offline  the demo without internet: made-up and recorded data, in a database of its own that starts empty every time
#   --live     live ships around Finland, India and the main chokepoints, and live risk signals
# Without either, .env decides. Works with the bash 3.2 of macOS. Set NO_BROWSER=1 to skip opening the browser.
set -u
cd "$(dirname "$0")" || exit 1
project=${COMPOSE_PROJECT_NAME:-ship-risk-radar}

mkdir -p logs
log=logs/start-$(date +%Y%m%d-%H%M%S).log
red='' green='' cyan='' gray='' plain=''
if [ -t 1 ] && [ -z "${NO_COLOR:-}" ]; then
  red=$'\033[31m' green=$'\033[32m' cyan=$'\033[36m' gray=$'\033[90m' plain=$'\033[0m'
fi
step() { printf '%s%b%s\n' "$cyan" "$1" "$plain"; printf '%b\n' "$1" >>"$log"; }
fail() {
  printf '\n%sERROR: %b%s\nDetails: %s\n' "$red" "$1" "$plain" "$log" >&2
  printf 'ERROR: %b\n' "$1" >>"$log"
  exit 1
}
docker_running() { docker info >/dev/null 2>&1; }

offline='' live=''
for argument in "$@"; do
  case $argument in
    --offline) offline=1 ;;
    --live) live=1 ;;
    *) fail "Unknown option $argument. Use --offline, --live or nothing." ;;
  esac
done
[ -z "$offline" ] || [ -z "$live" ] || fail "Use either --offline or --live."

# a) Docker CLI
command -v docker >/dev/null 2>&1 ||
  fail "Docker is not installed. Install Docker Desktop, then run this again (needs internet):\n  https://www.docker.com/products/docker-desktop/"

# b) Docker daemon
if ! docker_running; then
  [ "$(uname -s)" = Darwin ] && open -a Docker 2>/dev/null ||
    fail "Docker is not running. Start it, then run this again."
  printf 'Docker is not running. Starting Docker Desktop (up to 90 seconds) '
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
  step 'Created .env from .env.example'
fi
setting() { # name, default
  value=$(sed -n "s/^[[:space:]]*$1[[:space:]]*=[[:space:]]*//p" .env | tail -n 1 | tr -d '\r' | sed 's/[[:space:]]*$//')
  echo "${value:-$2}"
}

# The environment wins over .env
if [ -n "$offline" ]; then
  export DEMO_MODE=offline AIS_PROVIDER=simulator,replay LLM_PROVIDER=none DB_VOLUME=demo-data
  step 'Mode: offline demo. Simulated and recorded data only'
elif [ -n "$live" ]; then
  export DEMO_MODE=live
  step 'Mode: live data. Needs internet'
else
  step 'Mode: as set in .env'
fi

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

# g) Disk space. Docker Desktop keeps its data in the home folder unless somebody moved it
missing=''
for image in $(docker compose config --images); do
  docker image inspect "$image" >/dev/null 2>&1 || missing=1
done
needed_gb=2; [ -z "$missing" ] || needed_gb=10
free_gb=$(df -Pk "$HOME" | awk 'NR==2 {print int($4 / 1048576)}')
[ "${free_gb:-999}" -ge "$needed_gb" ] ||
  fail "Only $free_gb GB are free on the disk of $HOME, and $needed_gb GB are needed.\nMake room, for example with 'docker builder prune' (deletes the build cache of all projects), then run this again."

# h) Build and start. Compose's own wait is not used, so that a failure can show the right logs.
# Without this, every build gets a new image ID and unchanged containers are recreated
export BUILDX_NO_DEFAULT_ATTESTATIONS=1
if [ -n "$offline" ]; then
  # The story of the demo starts with backend, on an empty database. Only demo data is deleted here
  docker compose rm -sf web backend db >/dev/null 2>&1
  docker volume rm "${project}_demo-data" >/dev/null 2>&1
fi
if [ -n "$offline" ] && [ -z "$missing" ]; then
  step 'Starting the existing images. After a change to the code, run ./start.sh once without --offline.'
  how='--no-build --pull never'
else
  if [ -n "$missing" ]; then step 'Building and starting. The first run downloads images and can take several minutes.'
  else step 'Building and starting'; fi
  how=--build
fi
# Everything goes to the log, only the steps to the screen
# shellcheck disable=SC2086
docker compose --progress plain up -d $how 2>&1 | tee -a "$log" | awk -v on="$gray" -v off="$plain" \
  '/^#[0-9]+ \[[^]]+ [0-9]+\/[0-9]+\] / { print "  " on $0 off; fflush() }'
up_failed=${PIPESTATUS[0]}; [ "$up_failed" = 0 ] || up_failed=1
if [ "$up_failed" = 1 ] && grep -qE 'no such host|name resolution|failed to resolve|failed to do request|failed to copy|TLS handshake|i/o timeout|dial tcp|toomanyrequests|ENOTFOUND|EAI_AGAIN|ETIMEDOUT|ECONNRESET|Unknown host|dns error|error sending request|ENETUNREACH' "$log"; then
  fail "A download failed. Check the internet connection. On good Wi-Fi, run this once, then ./start.sh again:\n  docker compose pull && docker compose build\nIf it worked before on this computer, ./start.sh --offline needs no internet."
fi

# i) Wait for health. Migrations (and later the demo seed) run in backend at startup.
health() {
  id=$(docker compose ps -aq "$1")
  [ -n "$id" ] || { echo missing; return; }
  docker inspect -f '{{if eq .State.Status "running"}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' "$id"
}
deadline=$((SECONDS + 300))
[ "$up_failed" = 1 ] || printf '%sWaiting for the services %s' "$cyan" "$plain"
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
    [ "$up_failed" = 0 ] || tail -n 30 "$log"
    docker compose ps -a | tee -a "$log"
    for service in $not_ready; do
      printf '\n--- last 50 log lines: %s ---\n' "$service"
      docker compose logs --no-color --tail 50 "$service" 2>&1 | tee -a "$log"
    done
    fail "Not healthy:$not_ready. See the output above."
  fi
  printf '.'; sleep 2
done
echo " ${green}all healthy${plain}"
echo 'All healthy' >>"$log"

# j) and k)
ui="http://localhost:$(setting WEB_PORT 4200)"
cat <<EOF

  ${green}UI       $ui${plain}
  API      http://localhost:$(setting BACKEND_PORT 8080)/swagger-ui.html
  ML docs  http://localhost:$(setting ML_PORT 8000)/docs

Stop with ./stop.sh. Delete all data and start fresh with ./reset.sh.
EOF
[ -z "$offline" ] ||
  echo 'The story runs now: minute 1 a ship turns HIGH, minute 3 a queue, minute 5 a cyclone. See docs/DEMO_SCRIPT.md'
if [ -z "${NO_BROWSER:-}" ]; then
  if [ "$(uname -s)" = Darwin ]; then open "$ui"; else xdg-open "$ui" >/dev/null 2>&1 || true; fi
fi
