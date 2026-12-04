@echo off
setlocal
cd /d "%~dp0"
if exist "converter_app\.venv\Scripts\pythonw.exe" (
    start "" "converter_app\.venv\Scripts\pythonw.exe" "converter_app\main.py"
) else (
    "converter_app\.venv\Scripts\python.exe" "converter_app\main.py"
)
