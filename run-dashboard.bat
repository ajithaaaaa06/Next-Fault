@echo off
REM ---- Starts the Java Swing dashboard with the configured telemetry source ----
cd /d "%~dp0"
call mvn -q compile exec:java
pause
