# Installs Energia EX2 onto the Geely EX2 (Flyme Auto) head unit via ADB.
#
# The "car" APK is signed with the AOSP platform key (test-keys), allowing it
# to receive signature|privileged VHAL permissions under its own isolated UID
# as a regular /data/app install (no /system modifications, no reboot required).
#
# Usage:  .\instalar_no_carro.ps1
#         .\instalar_no_carro.ps1 -Serial 192.168.1.157:5555

param([string]$Serial = "")

$adb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
if (-not (Test-Path $adb)) { $adb = "adb" }
$apk = Join-Path $PSScriptRoot "releases\Ex2-Energia-v1.2.0-car.apk"
if (-not (Test-Path $apk)) { Write-Error "APK not found: $apk"; exit 1 }

$dev = @()
if ($Serial) { $dev = @("-s", $Serial) }

Write-Host "Connected devices:"
& $adb devices
Write-Host "Installing $apk ..."
& $adb @dev install -r $apk
if ($LASTEXITCODE -ne 0) { Write-Error "Installation failed."; exit 1 }

Write-Host "Compiling ART profile (speed) for 60 FPS Compose..."
& $adb @dev shell cmd package compile -m speed -f com.energiaex2.app

& $adb @dev shell am start -n com.energiaex2.app/.MainActivity
Write-Host "Done! Energia EX2 is running on the head unit."
