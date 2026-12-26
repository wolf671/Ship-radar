@echo off
cd /d "%~dp0"
echo This deletes the local Ship Risk Radar database and, if you use it, everything saved in Metabase. Then it starts again.
set "answer="
set /p "answer=Type y to continue: "
if /i not "%answer%"=="y" (
  echo Cancelled. Nothing was changed.
  exit /b 0
)
docker compose --profile bi down -v
if errorlevel 1 (
  pause
  exit /b 1
)
call "%~dp0start.bat"
