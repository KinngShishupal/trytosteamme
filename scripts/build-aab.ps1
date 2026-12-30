<#
  build-aab.ps1 — build a signed RELEASE App Bundle (.aab) for the Play Store.

  Output: android/app/build/outputs/bundle/release/app-release.aab
  Signed with your release key if android/keystore.properties exists
  (run scripts/make-keystore.ps1 first), otherwise with the debug key.

  Upload the .aab to the Google Play Console. (Play re-signs it for delivery;
  add the Play "App signing" SHA-1 to your OAuth client for Drive login in
  production — see README.)

  Usage (from the project root):
    powershell -ExecutionPolicy Bypass -File scripts/build-aab.ps1
#>
param([switch]$Clean)
$ErrorActionPreference = "Stop"
$androidDir = Join-Path $PSScriptRoot "..\android"

Push-Location $androidDir
try {
  if ($Clean) { & ".\gradlew.bat" clean }
  & ".\gradlew.bat" bundleRelease
  if ($LASTEXITCODE -ne 0) { throw "Gradle build failed (exit $LASTEXITCODE)" }
} finally {
  Pop-Location
}

$aab = Join-Path $androidDir "app\build\outputs\bundle\release\app-release.aab"
Write-Host ""
if (Test-Path $aab) {
  $size = [math]::Round((Get-Item $aab).Length / 1MB, 1)
  Write-Host "AAB ready: $aab ($size MB)" -ForegroundColor Green
} else {
  Write-Host "Build finished but AAB not found at $aab" -ForegroundColor Yellow
}
