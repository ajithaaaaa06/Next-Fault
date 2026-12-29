#!/usr/bin/env bash
# Starts the Python AI engine (Flask on localhost:5000)
cd "$(dirname "$0")"
if [ ! -x ".venv/bin/python" ]; then
  echo "Creating virtual environment..."
  python3 -m venv .venv
fi
echo "Installing / checking Python packages (first time takes a few minutes)..."
.venv/bin/python -m pip install -q -r ai_engine/requirements.txt
cd ai_engine && ../.venv/bin/python app.py
