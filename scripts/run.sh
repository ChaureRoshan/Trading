#!/bin/bash
cd ~/Trading
source .venv/bin/activate
exec uvicorn backend.app.main:app --host 127.0.0.1 --port 8000
