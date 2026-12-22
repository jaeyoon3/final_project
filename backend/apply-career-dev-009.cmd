@echo off
setlocal
cd /d "%~dp0"
set "MYSQL=C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe"
if not exist "%MYSQL%" (
  echo MySQL client not found: %MYSQL%
  exit /b 1
)
echo Apply 009 to existing career_dev only. If the table already exists, MySQL will refuse the CREATE; existing data is preserved.
"%MYSQL%" --host=127.0.0.1 --port=3306 --user=ssafy -p --default-character-set=utf8mb4 career_dev < "db\009-disclosure-interpretations.sql"
if errorlevel 1 (
  echo Migration not applied. Check the error above.
  exit /b 1
)
echo 009 migration applied successfully.
