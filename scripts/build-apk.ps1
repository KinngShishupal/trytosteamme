<#
  build-apk.ps1 — build a signed RELEASE APK (for direct install / sideloading).

  Output: android/app/build/outputs/apk/release/app-release.apk
  Signed with your release key if android/keystore.properties exists
  (run scripts/make-keystore.ps1 first), otherwise with the debug key.

  Usage (from the project root):
    powershell -ExecutionPolicy Bypass -File scripts/build-apk.ps1
#>
param([switch]$Clean)
$ErrorActionPreference = "Stop"
$androidDir = Join-Path $PSScriptRoot "..\android"

Push-Location $androidDir
try {
  if ($Clean) { & ".\gradlew.bat" clean }
  & ".\gradlew.bat" assembleRelease
  if ($LASTEXITCODE -ne 0) { throw "Gradle build failed (exit $LASTEXITCODE)" }
} finally {
  Pop-Location
}

$apk = Join-Path $androidDir "app\build\outputs\apk\release\app-release.apk"
Write-Host ""
if (Test-Path $apk) {
  $size = [math]::Round((Get-Item $apk).Length / 1MB, 1)
  Write-Host "APK ready: $apk ($size MB)" -ForegroundColor Green
} else {
  Write-Host "Build finished but APK not found at $apk" -ForegroundColor Yellow
}
