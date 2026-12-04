@echo off
setlocal enabledelayedexpansion
cd /d "%~dp0"

if "%GEODE_SDK%"=="" set "GEODE_SDK=%USERPROFILE%\GeodeSDK"
if exist "%USERPROFILE%\GeodeBindings" if "%GEODE_BINDINGS_REPO_PATH%"=="" set "GEODE_BINDINGS_REPO_PATH=%USERPROFILE%\GeodeBindings"

set "VSWHERE=%ProgramFiles(x86)%\Microsoft Visual Studio\Installer\vswhere.exe"
if not exist "%VSWHERE%" (
    echo [ERROR] No se encontro Visual Studio Build Tools 2022 ^(vswhere.exe^).
    echo Instala "Desktop development with C++" en Visual Studio Build Tools 2022 y vuelve a ejecutar este script.
    exit /b 1
)

for /f "usebackq tokens=*" %%i in (`"%VSWHERE%" -latest -products * -requires Microsoft.VisualStudio.Component.VC.Tools.x86.x64 -property installationPath`) do (
    set "VS_PATH=%%i"
)

if "%VS_PATH%"=="" (
    echo [ERROR] No se encontro la carga de trabajo de C++ ^(VCTools^) en Visual Studio.
    exit /b 1
)

call "%VS_PATH%\VC\Auxiliary\Build\vcvars64.bat"
if errorlevel 1 exit /b 1

if exist "C:\Program Files\LLVM\bin\clang++.exe" (
    set "PATH=C:\Program Files\LLVM\bin;%PATH%"
    set "CC=clang.exe"
    set "CXX=clang++.exe"
)

cd /d "%~dp0geode_mod"
cmake -B build -G Ninja -DCMAKE_BUILD_TYPE=RelWithDebInfo
if errorlevel 1 exit /b 1

cmake --build build --config RelWithDebInfo
if errorlevel 1 exit /b 1

echo.
echo [OK] Mod compilado en: %~dp0geode_mod\build\meowl.video2gd.geode
