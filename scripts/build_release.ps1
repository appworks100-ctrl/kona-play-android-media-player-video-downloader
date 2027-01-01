# Unit tests (no live tests) + release APK. Logs: scripts\last_test.log, scripts\last_build.log
$ErrorActionPreference = 'Continue'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root
$env:JAVA_HOME = Join-Path $env:USERPROFILE '.gradle\jdks\jetbrains_s_r_o_-21-amd64-windows.2'
& .\gradlew.bat :app:testDebugUnitTest --console=plain *> (Join-Path $PSScriptRoot 'last_test.log')
"TEST EXIT: $LASTEXITCODE" | Add-Content (Join-Path $PSScriptRoot 'last_test.log')
& .\gradlew.bat :app:assembleRelease --console=plain *> (Join-Path $PSScriptRoot 'last_build.log')
"BUILD EXIT: $LASTEXITCODE" | Add-Content (Join-Path $PSScriptRoot 'last_build.log')
Write-Host 'KONA DONE'
