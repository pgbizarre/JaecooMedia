@echo off
setlocal enabledelayedexpansion
title Jaecoo Studio Launcher

set "STUDIO_HOME=%USERPROFILE%\.jaecoo-studio"
if not exist "%STUDIO_HOME%" mkdir "%STUDIO_HOME%"

REM Auto-download official Google Windows adb.exe if not present yet
if not exist "%STUDIO_HOME%\adb.exe" (
  echo Downloading Android Platform-Tools adb.exe for Wi-Fi ADB...
  powershell -NoProfile -ExecutionPolicy Bypass -Command ^
    "$ProgressPreference='SilentlyContinue'; Invoke-WebRequest -Uri 'https://dl.google.com/android/repository/platform-tools-latest-windows.zip' -OutFile '%STUDIO_HOME%\pt.zip'; Expand-Archive -Path '%STUDIO_HOME%\pt.zip' -DestinationPath '%STUDIO_HOME%\pt' -Force; Copy-Item '%STUDIO_HOME%\pt\platform-tools\adb.exe','%STUDIO_HOME%\pt\platform-tools\AdbWinApi.dll','%STUDIO_HOME%\pt\platform-tools\AdbWinUsbApi.dll' '%STUDIO_HOME%\' -Force; Remove-Item '%STUDIO_HOME%\pt.zip','%STUDIO_HOME%\pt' -Recurse -Force"
)

set "JAR_PATH=%~dp0JaecooStudio.jar"
if not exist "%JAR_PATH%" (
  echo JaecooStudio.jar not found next to JaecooStudio.bat
  pause
  exit /b 1
)

java -jar "%JAR_PATH%"
