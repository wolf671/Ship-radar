@echo off
cd /d "%~dp0"
rem Without the profile, an optional Metabase would keep running
docker compose --profile bi down
if errorlevel 1 (
  pause
  exit /b 1
)
