@echo off
cd /d "%~dp0"
java -cp "lib/*" MainKt
if errorlevel 1 pause
