<#
  make-keystore.ps1 — create a RELEASE signing keystore for tryToStealMe.

  Generates android/app/release.keystore and writes android/keystore.properties
  (both are gitignored). The release build is signed with this automatically.

  Usage (from the project root):
    powershell -ExecutionPolicy Bypass -File scripts/make-keystore.ps1
    # or pass your own values:
    powershell -ExecutionPolicy Bypass -File scripts/make-keystore.ps1 -StorePassword "myPass" -KeyPassword "myPass"

  If you don't pass passwords, a strong random one is generated and saved into
  keystore.properties. BACK UP release.keystore AND keystore.properties somewhere
  safe — if you lose them you can never update this app on the Play Store again.
#>
param(
  [string]$Alias = "trytostealme",
  # Keystore path, relative to the android/ folder.
  [string]$Keystore = "app/release.keystore",
  [string]$StorePassword = "",
  [string]$KeyPassword = "",
  [int]$Validity = 10000,
  [string]$Dname = "CN=tryToStealMe, OU=Mobile, O=tryToStealMe, L=NA, ST=NA, C=IN",
  [switch]$Force
)

$ErrorActionPreference = "Stop"
$androidDir = Join-Path $PSScriptRoot "..\android"
$ksAbs = Join-Path $androidDir $Keystore
$propsPath = Join-Path $androidDir "keystore.properties"

if ((Test-Path $ksAbs) -and -not $Force) {
  Write-Host "Keystore already exists at $ksAbs" -ForegroundColor Yellow
  Write-Host "Re-run with -Force to overwrite (this DESTROYS the old signing key)." -ForegroundColor Yellow
  exit 1
}

function New-Password {
  $chars = (48..57) + (65..90) + (97..122)
  -join ($chars | Get-Random -Count 24 | ForEach-Object { [char]$_ })
}
if (-not $StorePassword) { $StorePassword = New-Password }
if (-not $KeyPassword) { $KeyPassword = $StorePassword }

if ($Force -and (Test-Path $ksAbs)) { Remove-Item $ksAbs -Force }

Write-Host "Creating keystore at $ksAbs ..." -ForegroundColor Cyan
& keytool -genkeypair -v `
  -keystore $ksAbs `
  -alias $Alias `
  -keyalg RSA -keysize 2048 -validity $Validity `
  -storepass $StorePassword -keypass $KeyPassword `
  -dname $Dname
if ($LASTEXITCODE -ne 0) { throw "keytool failed (exit $LASTEXITCODE). Is the JDK's keytool on PATH?" }

$props = @"
storeFile=$Keystore
storePassword=$StorePassword
keyAlias=$Alias
keyPassword=$KeyPassword
"@
# Write WITHOUT a BOM. PowerShell 5.1's `-Encoding utf8` prepends a UTF-8 BOM,
# which corrupts the first key when Java's Properties.load() reads the file
# (storeFile -> \uFEFFstoreFile), making Gradle fall back to debug signing.
[System.IO.File]::WriteAllText($propsPath, $props, (New-Object System.Text.UTF8Encoding $false))

Write-Host ""
Write-Host "Done." -ForegroundColor Green
Write-Host "  keystore : $ksAbs"
Write-Host "  settings : $propsPath"
Write-Host ""
Write-Host "SHA-1 (add this to your Google OAuth client for release Drive login):" -ForegroundColor Cyan
& keytool -list -v -keystore $ksAbs -alias $Alias -storepass $StorePassword |
  Select-String "SHA1:|SHA-1:|SHA256:"
Write-Host ""
Write-Host "IMPORTANT: back up release.keystore AND keystore.properties. Losing them" -ForegroundColor Yellow
Write-Host "means you can never update this app on the Play Store again." -ForegroundColor Yellow
