# Build the offline fat JAR, portable ZIP, and (if present) Windows runtime ZIP.
# Usage (PowerShell, from any directory): .\packaging\build-dist.ps1
# Optional env: SAT_SKIP_BUILD=1 (skip Maven), SAT_VERSION=1.0.0, SAT_MVN=mvn.cmd
$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot
$Version = if ($env:SAT_VERSION) { $env:SAT_VERSION } else { '1.0.0' }
$Name = "seekey-agent-toolkit-$Version"
$DistDir = Join-Path $Root 'dist'
$TargetJar = Join-Path $Root "sat-cli\target\$Name.jar"
$FatJar = Join-Path $DistDir "$Name.jar"
$StageRoot = Join-Path $Root 'tmp\dist-stage'
$Stage = Join-Path $StageRoot $Name

$JarCmd = $null
if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\jar.exe'))) {
  $JarCmd = Join-Path $env:JAVA_HOME 'bin\jar.exe'
} else {
  $j = Get-Command jar.exe -ErrorAction SilentlyContinue
  if ($j) { $JarCmd = $j.Source }
}
if (-not $JarCmd) {
  Write-Error '[sat] jar tool not found. Set JAVA_HOME or PATH.'
  exit 1
}

if ($env:SAT_SKIP_BUILD -ne '1') {
  Write-Host '[sat] running Maven tests and package ...'
  $Mvn = if ($env:SAT_MVN) { $env:SAT_MVN } else { 'mvn.cmd' }
  Push-Location (Join-Path $Root 'sat-cli')
  try {
    & $Mvn -q package
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
  } finally {
    Pop-Location
  }
}

if (-not (Test-Path $TargetJar)) {
  Write-Error "[sat] fat JAR not found: $TargetJar (run mvn package or SAT_SKIP_BUILD=0)"
  exit 1
}

if (Test-Path $StageRoot) { Remove-Item -Recurse -Force $StageRoot }
New-Item -ItemType Directory -Force -Path $StageRoot, $DistDir, (Join-Path $Stage 'lib'), (Join-Path $Stage 'bin'), (Join-Path $Stage 'packaging') | Out-Null
Copy-Item $TargetJar $FatJar -Force
Copy-Item $TargetJar (Join-Path $Stage "lib\$Name.jar") -Force
Copy-Item (Join-Path $Root 'README.md') (Join-Path $Stage 'README.md') -Force
Copy-Item (Join-Path $Root 'LICENSE') (Join-Path $Stage 'LICENSE') -Force
Copy-Item (Join-Path $Root 'bin\sat') (Join-Path $Stage 'bin\sat') -Force
Copy-Item (Join-Path $Root 'bin\sat.cmd') (Join-Path $Stage 'bin\sat.cmd') -Force
Copy-Item (Join-Path $Root 'skills') (Join-Path $Stage 'skills') -Recurse -Force
Copy-Item (Join-Path $Root 'adapters') (Join-Path $Stage 'adapters') -Recurse -Force
Copy-Item (Join-Path $Root 'examples') (Join-Path $Stage 'examples') -Recurse -Force
Copy-Item (Join-Path $Root 'docs') (Join-Path $Stage 'docs') -Recurse -Force
Copy-Item (Join-Path $Root '.sat') (Join-Path $Stage '.sat') -Recurse -Force
Get-ChildItem (Join-Path $Stage '.sat\tasks') -Filter 'T-*.json' -File -ErrorAction SilentlyContinue | Remove-Item -Force
Get-ChildItem (Join-Path $Stage '.sat\evidence') -Directory -Filter 'T-*' -ErrorAction SilentlyContinue | Remove-Item -Recurse -Force
Copy-Item (Join-Path $Root 'packaging\README.md') (Join-Path $Stage 'packaging\README.md') -Force
Copy-Item (Join-Path $Root 'packaging\build-dist.sh') (Join-Path $Stage 'packaging\build-dist.sh') -Force
Copy-Item (Join-Path $Root 'packaging\build-runtime.sh') (Join-Path $Stage 'packaging\build-runtime.sh') -Force
Copy-Item (Join-Path $Root 'packaging\build-dist.ps1') (Join-Path $Stage 'packaging\build-dist.ps1') -Force
Copy-Item (Join-Path $Root 'packaging\build-runtime.ps1') (Join-Path $Stage 'packaging\build-runtime.ps1') -Force
Get-ChildItem $Stage -Recurse -Directory -Force | Where-Object { $_.Name -in @('tmp', '.git') } | Sort-Object FullName -Descending | ForEach-Object { Remove-Item -Recurse -Force $_.FullName }
Get-ChildItem $Stage -Recurse -File -Force | Where-Object { $_.Name -eq '.gitignore' } | Remove-Item -Force

$PortableZip = Join-Path $DistDir "$Name.zip"
if (Test-Path $PortableZip) { Remove-Item -Force $PortableZip }
Push-Location $StageRoot
try {
  & $JarCmd --create --file $PortableZip $Name
  if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
} finally { Pop-Location }
Write-Host "[sat] portable ZIP: $PortableZip"

$WinRuntime = Join-Path $DistDir 'win-runtime'
if (Test-Path (Join-Path $WinRuntime 'bin\java.exe')) {
  $WinName = "$Name-windows-x64"
  $WinStage = Join-Path $StageRoot $WinName
  Copy-Item $Stage $WinStage -Recurse -Force
  Copy-Item $WinRuntime (Join-Path $WinStage 'runtime') -Recurse -Force
  $WinZip = Join-Path $DistDir "$WinName.zip"
  if (Test-Path $WinZip) { Remove-Item -Force $WinZip }
  Push-Location $StageRoot
  try {
    & $JarCmd --create --file $WinZip $WinName
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
  } finally { Pop-Location }
  Write-Host "[sat] Windows runtime ZIP: $WinZip"
} else {
  Write-Host '[sat] dist\win-runtime not found; skipping Windows runtime ZIP (run packaging\build-runtime.ps1 first).'
}

Write-Host "[sat] outputs: $FatJar ; $PortableZip"
