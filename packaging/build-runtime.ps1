# Build a minimal jlink runtime for the current Windows environment into dist\win-runtime.
# Usage (PowerShell): $env:JAVA_HOME='C:\path\to\jdk-21'; .\packaging\build-runtime.ps1 [outDir]
# jlink can only create a runtime for the current OS/architecture.
# For Linux/macOS use packaging/build-runtime.sh.
$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot
$OutDir = if ($args.Count -ge 1) { $args[0] } else { Join-Path $Root 'dist\win-runtime' }

$Jlink = $null
if ($env:SAT_JLINK_HOME -and (Test-Path (Join-Path $env:SAT_JLINK_HOME 'bin\jlink.exe'))) {
  $Jlink = Join-Path $env:SAT_JLINK_HOME 'bin\jlink.exe'
} elseif ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\jlink.exe'))) {
  $Jlink = Join-Path $env:JAVA_HOME 'bin\jlink.exe'
} else {
  $cmd = Get-Command jlink.exe -ErrorAction SilentlyContinue
  if ($cmd) { $Jlink = $cmd.Source }
}
if (-not $Jlink) {
  Write-Error '[sat] jlink not found. Point JAVA_HOME or SAT_JLINK_HOME to a full JDK.'
  exit 1
}

if (Test-Path $OutDir) { Remove-Item -Recurse -Force $OutDir }
New-Item -ItemType Directory -Force -Path (Split-Path -Parent $OutDir) | Out-Null

Write-Host "[sat] using jlink: $Jlink"
& $Jlink --version
& $Jlink --add-modules java.base,java.logging,java.xml --strip-debug --no-header-files --no-man-pages --output $OutDir
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
Write-Host "[sat] runtime created: $OutDir"
& (Join-Path $OutDir 'bin\java.exe') -version
