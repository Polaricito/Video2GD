@echo off
setlocal
cd /d "%~dp0"
set "PY=%~dp0converter_app\.venv\Scripts\python.exe"
if not exist "%PY%" (
    echo [ERROR] No se encontro el entorno virtual en converter_app\.venv
    exit /b 1
)
"%PY%" "%~dp0converter_app\build_exe.py"
