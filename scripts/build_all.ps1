# Build both MN TV (Primary) and CleanFrame (Backup) APKs into dist/
$ErrorActionPreference = "Stop"
$RepoRoot = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$DistDir = Join-Path $RepoRoot "dist"
New-Item -ItemType Directory -Force -Path $DistDir | Out-Null

Write-Host "Building MN TV..." -ForegroundColor Cyan
Push-Location (Join-Path $RepoRoot "launchers\mn-tv")
if (Test-Path ".\gradlew.bat") { .\gradlew.bat --no-daemon assembleRelease --console=plain }
else { gradle --no-daemon assembleRelease --console=plain }
if ($LASTEXITCODE -ne 0) { Pop-Location; exit $LASTEXITCODE }
Copy-Item "app\build\outputs\apk\release\app-release.apk" (Join-Path $DistDir "MN-TV-universal.apk") -Force
Pop-Location

Write-Host "Building CleanFrame for Android TV..." -ForegroundColor Cyan
Push-Location (Join-Path $RepoRoot "launchers\cleanframe-android")
if (Test-Path ".\gradlew.bat") { .\gradlew.bat --no-daemon assembleRelease --console=plain }
else { gradle --no-daemon assembleRelease --console=plain }
if ($LASTEXITCODE -ne 0) { Pop-Location; exit $LASTEXITCODE }
Copy-Item "app\build\outputs\apk\release\app-release.apk" (Join-Path $DistDir "CleanFrame-AndroidTV.apk") -Force
Pop-Location

Write-Host "Built APKs in $DistDir :" -ForegroundColor Green
Get-ChildItem $DistDir | Select-Object Name, Length
