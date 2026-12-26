# Builds and starts Ship Risk Radar, waits until it is healthy and opens the browser. Safe to run again.
#   --offline  the demo without internet: made-up and recorded data, in a database of its own that starts empty every time
#   --live     live ships around Finland and live risk signals
# Without either, .env decides. Works with Windows PowerShell 5.1. Set NO_BROWSER=1 to skip opening the browser.
$ErrorActionPreference = 'Continue'   # docker writes progress to stderr, which must not stop the script
Set-Location (Split-Path $PSScriptRoot -Parent)
$project = if ($env:COMPOSE_PROJECT_NAME) { $env:COMPOSE_PROJECT_NAME } else { 'ship-risk-radar' }
$services = 'db', 'ml', 'backend', 'web'

$log = "logs\start-$(Get-Date -Format 'yyyyMMdd-HHmmss').log"
New-Item -ItemType Directory -Force logs | Out-Null
try { [Console]::OutputEncoding = [Text.Encoding]::UTF8 } catch { }   # docker writes UTF-8

function Write-Log([string]$text) { [IO.File]::AppendAllText("$PWD\$log", "$text`n") }

function Write-Step([string]$text, [string]$color = 'Cyan') {
    Write-Host $text -ForegroundColor $color
    Write-Log $text
}

function Stop-WithError([string]$message) {
    Write-Step "`nERROR: $message" Red
    Write-Host "Details: $log"
    exit 1
}

$offline = $live = $false
foreach ($argument in $args) {
    switch ($argument) {
        '--offline' { $offline = $true }
        '--live' { $live = $true }
        default { Stop-WithError "Unknown option $argument. Use --offline, --live or nothing." }
    }
}
if ($offline -and $live) { Stop-WithError 'Use either --offline or --live.' }

function Test-DockerRunning {
    docker info *> $null
    return $LASTEXITCODE -eq 0
}

# a) Docker CLI
if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
    Stop-WithError "Docker is not installed. Install Docker Desktop, then run start.bat again (needs internet):`n  https://www.docker.com/products/docker-desktop/"
}

# b) Docker daemon
if (-not (Test-DockerRunning)) {
    $desktop = Join-Path $env:ProgramFiles 'Docker\Docker\Docker Desktop.exe'
    if (-not (Test-Path $desktop)) { Stop-WithError 'Docker is not running. Start it, then run start.bat again.' }
    Write-Host 'Docker is not running. Starting Docker Desktop (up to 90 seconds) ' -ForegroundColor Cyan -NoNewline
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
    Write-Step 'Created .env from .env.example'
}
$settings = @{ WEB_PORT = '4200'; BACKEND_PORT = '8080'; ML_PORT = '8000'; DB_PORT = '5433' }
foreach ($line in Get-Content .env) {
    if ($line -match '^\s*([A-Z_]+)\s*=\s*(\S.*?)\s*$') { $settings[$Matches[1]] = $Matches[2] }
}

# The environment wins over .env
if ($offline) {
    $env:DEMO_MODE = 'offline'; $env:AIS_PROVIDER = 'simulator,replay'; $env:LLM_PROVIDER = 'none'; $env:DB_VOLUME = 'demo-data'
    Write-Step 'Mode: offline demo. Simulated and recorded data only'
} elseif ($live) {
    $env:DEMO_MODE = 'auto'; $env:AIS_PROVIDER = 'digitraffic'
    Write-Step 'Mode: live data. Needs internet'
} else {
    Write-Step 'Mode: as set in .env'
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

# g) Disk space. Docker Desktop keeps its data on the system drive unless somebody moved it
$images = @(docker compose config --images)
$missing = @($images | Where-Object { docker image inspect $_ *> $null; $LASTEXITCODE -ne 0 })
$neededGb = if ($missing.Count -gt 0) { 10 } else { 2 }
$freeGb = [math]::Round((Get-PSDrive $env:SystemDrive[0]).Free / 1GB, 1)
if ($freeGb -lt $neededGb) {
    Stop-WithError "Only $freeGb GB are free on drive $env:SystemDrive, and $neededGb GB are needed.`nMake room, for example with 'docker builder prune' (deletes the build cache of all projects), then run start.bat again."
}

# h) Build and start. Compose's own wait is not used, so that a failure can show the right logs.
# Without this, every build gets a new image ID and unchanged containers are recreated
$env:BUILDX_NO_DEFAULT_ATTESTATIONS = '1'
$up = 'compose', '--progress', 'plain', 'up', '-d'
if ($offline) {
    # The story of the demo starts with backend, on an empty database. Only demo data is deleted here
    docker compose rm -sf web backend db *> $null
    docker volume rm "${project}_demo-data" *> $null
}
if ($offline -and $missing.Count -eq 0) {
    Write-Step 'Starting the existing images. After a change to the code, run start.bat once without --offline.'
    $up += '--no-build', '--pull', 'never'
} else {
    if ($missing.Count -gt 0) { Write-Step 'Building and starting. The first run downloads images and can take several minutes.' }
    else { Write-Step 'Building and starting' }
    $up += '--build'
}
# Everything goes to the log, only the steps to the screen
$downloadFailed = $false
docker @up 2>&1 | ForEach-Object {
    $line = "$_"
    Write-Log $line
    if ($line -match '^#\d+ \[[^\]]+ \d+/\d+\]' ) { Write-Host "  $line" -ForegroundColor DarkGray }
    if ($line -match 'no such host|name resolution|failed to resolve|failed to do request|failed to copy|TLS handshake|i/o timeout|dial tcp|toomanyrequests|ENOTFOUND|EAI_AGAIN|ETIMEDOUT|ECONNRESET|Unknown host|dns error|error sending request|ENETUNREACH') { $downloadFailed = $true }
}
$upFailed = $LASTEXITCODE -ne 0
if ($upFailed -and $downloadFailed) {
    Stop-WithError "A download failed. Check the internet connection. On good Wi-Fi, run these once, then start.bat again:`n  docker compose pull`n  docker compose build`nIf it worked before on this computer, start.bat --offline needs no internet."
}

# i) Wait for health. Migrations (and later the demo seed) run in backend at startup.
function Get-Health([string]$service) {
    $id = docker compose ps -aq $service
    if (-not $id) { return 'missing' }
    $state, $health = (docker inspect -f '{{.State.Status}} {{.State.Health.Status}}' $id) -split ' '
    if ($state -ne 'running') { return $state }
    return $health
}

$deadline = (Get-Date).AddSeconds(300)
if (-not $upFailed) { Write-Host 'Waiting for the services ' -ForegroundColor Cyan -NoNewline }
while ($true) {
    $notReady = @($services | Where-Object { (Get-Health $_) -ne 'healthy' })
    if ($notReady.Count -eq 0) { break }
    $stopped = @($notReady | Where-Object { (Get-Health $_) -in 'exited', 'dead', 'missing' })
    if ($upFailed -or $stopped.Count -gt 0 -or (Get-Date) -gt $deadline) {
        Write-Host ''
        if ($upFailed) { Get-Content $log -Tail 30 }
        docker compose ps -a | ForEach-Object { Write-Host $_; Write-Log $_ }
        foreach ($service in $notReady) {
            Write-Host "`n--- last 50 log lines: $service ---" -ForegroundColor Yellow
            docker compose logs --no-color --tail 50 $service 2>&1 | ForEach-Object { Write-Host "$_"; Write-Log "$_" }
        }
        Stop-WithError "Not healthy: $($notReady -join ', '). See the output above."
    }
    Write-Host '.' -NoNewline
    Start-Sleep -Seconds 2
}
Write-Host ' all healthy' -ForegroundColor Green
Write-Log 'All healthy'

# j) and k)
$ui = "http://localhost:$($settings.WEB_PORT)"
Write-Host "`n  UI       $ui" -ForegroundColor Green
Write-Host "  API      http://localhost:$($settings.BACKEND_PORT)/swagger-ui.html"
Write-Host "  ML docs  http://localhost:$($settings.ML_PORT)/docs"
if ($offline) { Write-Host "`nThe story runs now: minute 1 a ship turns HIGH, minute 3 a queue, minute 5 a cyclone. See docs/DEMO_SCRIPT.md" }
Write-Host "`nStop with stop.bat. Delete all data and start fresh with reset.bat."
if (-not $env:NO_BROWSER) { Start-Process $ui }
exit 0
