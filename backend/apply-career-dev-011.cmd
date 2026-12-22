@echo off
setlocal
cd /d "%~dp0"
set "MYSQL=C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe"
if not exist "%MYSQL%" (
  echo MySQL client not found.
  exit /b 1
)
echo Applying 011 to existing career_dev. No tables or data are deleted.
"%MYSQL%" --host=127.0.0.1 --port=3306 --user=ssafy -p --default-character-set=utf8mb4 career_dev < "db\011-guide-experience-interviews.sql"
if errorlevel 1 (
  echo Migration not applied completely. Check existing tables and errors before retry.
  exit /b 1
)
echo 011 migration applied successfully.

