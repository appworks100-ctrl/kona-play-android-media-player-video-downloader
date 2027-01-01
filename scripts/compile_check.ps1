# Compiles the debug Kotlin sources only (fast check). Log: scripts\compile.log
$ErrorActionPreference = 'Continue'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root
$env:JAVA_HOME = Join-Path $env:USERPROFILE '.gradle\jdks\jetbrains_s_r_o_-21-amd64-windows.2'
& .\gradlew.bat :app:compileDebugKotlin --console=plain *> (Join-Path $PSScriptRoot 'compile.log')
"COMPILE EXIT: $LASTEXITCODE" | Add-Content (Join-Path $PSScriptRoot 'compile.log')
Write-Host 'KONA COMPILE DONE'
