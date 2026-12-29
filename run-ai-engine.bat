@echo off
REM ---- Starts the Python AI engine (Flask on localhost:5000) ----
cd /d "%~dp0"
set "PY=python"
where py >nul 2>nul && set "PY=py -3"
if not exist ".venv\Scripts\python.exe" (
    echo Creating virtual environment...
    %PY% -m venv .venv
)
echo Installing / checking Python packages (first time takes a few minutes)...
".venv\Scripts\python.exe" -m pip install -q -r ai_engine\requirements.txt
cd ai_engine
"..\.venv\Scripts\python.exe" app.py
pause
