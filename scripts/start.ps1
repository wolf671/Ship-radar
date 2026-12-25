# Builds and starts Ship Risk Radar, waits until it is healthy and opens the browser. Safe to run again.
# Works with Windows PowerShell 5.1. Set NO_BROWSER=1 to skip opening the browser.
$ErrorActionPreference = 'Continue'   # docker writes progress to stderr, which must not stop the script
Set-Location (Split-Path $PSScriptRoot -Parent)
$project = 'ship-risk-radar'
$services = 'db', 'ml', 'backend', 'web'

function Stop-WithError([string]$message) {
    Write-Host "`nERROR: $message" -ForegroundColor Red
    exit 1
}

function Test-DockerRunning {
    docker info *> $null
    return $LASTEXITCODE -eq 0
}

# a) Docker CLI
if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
    Stop-WithError "Docker is not installed. Install Docker Desktop, then run start.bat again:`n  https://www.docker.com/products/docker-desktop/"
}

# b) Docker daemon
if (-not (Test-DockerRunning)) {
    $desktop = Join-Path $env:ProgramFiles 'Docker\Docker\Docker Desktop.exe'
    if (-not (Test-Path $desktop)) { Stop-WithError 'Docker is not running. Start it, then run start.bat again.' }
    Write-Host 'Starting Docker Desktop (up to 90 seconds) ' -NoNewline
    Start-Process $desktop
    $deadline = (Get-Date).AddSeconds(90)
    while (-not (Test-DockerRunning)) {
        if ((Get-Date) -gt $deadline) { Stop-WithError 'Docker Desktop did not start within 90 seconds. Open it, wait until it says "running", then run start.bat again.' }
        Write-Host '.' -NoNewline
        Start-Sleep -Seconds 3
    }
    Write-Host ' ready'
}

# c) Compose v2
docker compose version *> $null
if ($LASTEXITCODE -ne 0) { Stop-WithError 'Docker Compose v2 is missing. Update Docker Desktop.' }

# d) .env
if (-not (Test-Path .env)) {
    Copy-Item .env.example .env
    Write-Host 'Created .env from .env.example'
}
$settings = @{ WEB_PORT = '4200'; BACKEND_PORT = '8080'; ML_PORT = '8000'; DB_PORT = '5433' }
foreach ($line in Get-Content .env) {
    if ($line -match '^\s*([A-Z_]+)\s*=\s*(\S.*?)\s*$') { $settings[$Matches[1]] = $Matches[2] }
}

# e) The arm64 database image is only needed on Macs, see start.sh

# f) Ports
foreach ($name in 'WEB_PORT', 'BACKEND_PORT', 'ML_PORT', 'DB_PORT') {
    $port = $settings[$name]
    $listener = Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $listener) { continue }
    if (docker ps -q --filter "publish=$port" --filter "label=com.docker.compose.project=$project") { continue }
    $container = docker ps --filter "publish=$port" --format '{{.Names}}' | Select-Object -First 1
    if ($container) { $owner = "Docker container '$container'" }
    else { $owner = "process '$((Get-Process -Id $listener.OwningProcess -ErrorAction SilentlyContinue).ProcessName)' (PID $($listener.OwningProcess))" }
    Stop-WithError "Port $port is already used by $owner.`nStop it, or set $name to a free port in .env, then run start.bat again."
}

# g) Build and start. Compose's own wait is not used, so that a failure can show the right logs.
Write-Host 'Building and starting. The first run downloads images and can take several minutes.'
# Without this, every build gets a new image ID and unchanged containers are recreated
$env:BUILDX_NO_DEFAULT_ATTESTATIONS = '1'
docker compose up -d --build
$upFailed = $LASTEXITCODE -ne 0

# h) Wait for health. Migrations (and later the demo seed) run in backend at startup.
function Get-Health([string]$service) {
    $id = docker compose ps -aq $service
    if (-not $id) { return 'missing' }
    $state, $health = (docker inspect -f '{{.State.Status}} {{.State.Health.Status}}' $id) -split ' '
    if ($state -ne 'running') { return $state }
    return $health
}

$deadline = (Get-Date).AddSeconds(300)
if (-not $upFailed) { Write-Host 'Waiting for the services ' -NoNewline }
while ($true) {
    $notReady = @($services | Where-Object { (Get-Health $_) -ne 'healthy' })
    if ($notReady.Count -eq 0) { break }
    $stopped = @($notReady | Where-Object { (Get-Health $_) -in 'exited', 'dead', 'missing' })
    if ($upFailed -or $stopped.Count -gt 0 -or (Get-Date) -gt $deadline) {
        Write-Host ''
        docker compose ps -a
        foreach ($service in $notReady) {
            Write-Host "`n--- last 50 log lines: $service ---" -ForegroundColor Yellow
            docker compose logs --no-color --tail 50 $service
        }
        Stop-WithError "Not healthy: $($notReady -join ', '). See the output above."
    }
    Write-Host '.' -NoNewline
    Start-Sleep -Seconds 2
}
Write-Host ' all healthy' -ForegroundColor Green

# j) and k)
$ui = "http://localhost:$($settings.WEB_PORT)"
Write-Host "`n  UI       $ui"
Write-Host "  API      http://localhost:$($settings.BACKEND_PORT)/swagger-ui.html"
Write-Host "  ML docs  http://localhost:$($settings.ML_PORT)/docs"
Write-Host "`nStop with stop.bat. Delete all data and start fresh with reset.bat."
if (-not $env:NO_BROWSER) { Start-Process $ui }
exit 0
