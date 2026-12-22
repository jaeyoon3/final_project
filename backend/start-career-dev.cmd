@echo off
setlocal
cd /d "%~dp0"
if not exist ".env" (
  echo Missing backend\.env. Restore local configuration first.
  exit /b 1
)
set "profiles=local-services"
if defined GMS_API_KEY set "profiles=local-services,guide-api"
if "%profiles%"=="local-services" (
  findstr /R /C:"^GMS_API_KEY=." ".env" >nul
  if not errorlevel 1 set "profiles=local-services,guide-api"
)
echo Active profiles: %profiles%
call gradlew.bat --console=plain bootRun --args="--spring.profiles.active=%profiles% --server.port=18196"
if errorlevel 1 pause
