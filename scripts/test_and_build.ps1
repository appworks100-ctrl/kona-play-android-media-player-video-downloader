# Runs all unit tests (including the live provider smoke test) and builds the release APK.
# Logs: scripts\last_test.log and scripts\last_build.log
$ErrorActionPreference = 'Continue'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root
$env:JAVA_HOME = Join-Path $env:USERPROFILE '.gradle\jdks\jetbrains_s_r_o_-21-amd64-windows.2'
$env:KONA_LIVE = '1'
& .\gradlew.bat :app:testDebugUnitTest --rerun --console=plain *> (Join-Path $PSScriptRoot 'last_test.log')
"TEST EXIT: $LASTEXITCODE" | Add-Content (Join-Path $PSScriptRoot 'last_test.log')
& .\gradlew.bat :app:assembleRelease --console=plain *> (Join-Path $PSScriptRoot 'last_build.log')
"BUILD EXIT: $LASTEXITCODE" | Add-Content (Join-Path $PSScriptRoot 'last_build.log')
Write-Host 'KONA DONE'
