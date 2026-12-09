$ErrorActionPreference = "Stop"

$Root = (Resolve-Path "$PSScriptRoot\..\..").Path
$Dist = "$Root\dist"

Push-Location $Root
try {
    $PtZip = "$env:TEMP\platform-tools-win.zip"
    $PtDir = "$Root\desktop-studio\src\main\resources\bundled\windows"
    if (-not (Test-Path "$PtDir\adb.exe")) {
        New-Item -ItemType Directory -Force -Path $PtDir | Out-Null
        Invoke-WebRequest -Uri "https://dl.google.com/android/repository/platform-tools-latest-windows.zip" -OutFile $PtZip
        Expand-Archive -Path $PtZip -DestinationPath "$env:TEMP\pt-win" -Force
        Copy-Item "$env:TEMP\pt-win\platform-tools\adb.exe" "$PtDir\adb.exe" -Force
        Copy-Item "$env:TEMP\pt-win\platform-tools\AdbWinApi.dll" "$PtDir\AdbWinApi.dll" -Force
        Copy-Item "$env:TEMP\pt-win\platform-tools\AdbWinUsbApi.dll" "$PtDir\AdbWinUsbApi.dll" -Force
    }

    .\gradlew.bat :desktop-studio:packageExe --no-daemon
    if ($LASTEXITCODE -ne 0) { throw "Gradle packageExe failed with exit code $LASTEXITCODE" }

    New-Item -ItemType Directory -Force -Path $Dist | Out-Null
    $RootDrive = Split-Path -Qualifier $Root
    $SearchPaths = @(
        "$RootDrive\tmp\jaecoo-media-build\desktop-studio\compose\binaries\main\exe",
        "$env:SystemDrive\tmp\jaecoo-media-build\desktop-studio\compose\binaries\main\exe",
        "$Root\desktop-studio\build\compose\binaries\main\exe"
    ) | Where-Object { Test-Path $_ }
    $ExeFile = Get-ChildItem -Path $SearchPaths -Recurse -Filter "*.exe" -ErrorAction SilentlyContinue | Sort-Object Length -Descending | Select-Object -First 1
    if (-not $ExeFile) { throw "Built Windows .exe installer not found in: $($SearchPaths -join ', ')" }

    Write-Host "Found Windows Installer: $($ExeFile.FullName) ($([math]::Round($ExeFile.Length / 1MB, 1)) MB)"
    Get-ChildItem -Path $Dist -Filter "JaecooStudio-*.exe" -ErrorAction SilentlyContinue | Remove-Item -Force
    $DestExe = Join-Path $Dist $ExeFile.Name
    Copy-Item $ExeFile.FullName $DestExe -Force
    Write-Host "Built Standalone Windows Installer: $DestExe"
} finally {
    Pop-Location
}
