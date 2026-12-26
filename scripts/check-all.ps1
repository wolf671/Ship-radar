# Runs every check of the project: backend, ml, web, contracts and secrets. Needs only Docker. The same as check-all.sh.
$ErrorActionPreference = 'Continue'
Set-Location (Split-Path $PSScriptRoot -Parent)
$compose = 'compose', '-f', 'scripts/check-all.yml'
docker info *> $null
if ($LASTEXITCODE -ne 0) { Write-Host 'ERROR: Docker is not running.' -ForegroundColor Red; exit 1 }

docker @compose down *> $null
docker @compose up --build ml web contracts secrets
# On its own: some of its tests measure time
docker @compose up backend

$failed = 0
Write-Host ''
foreach ($service in 'backend', 'ml', 'web', 'contracts', 'secrets') {
    $code = docker @compose ps -a --format '{{.ExitCode}}' $service
    if ($code -eq '0') { Write-Host "  ok      $service" -ForegroundColor Green }
    else { Write-Host "  FAILED  $service" -ForegroundColor Red; $failed = 1 }
}
docker @compose down *> $null
exit $failed
