# Build standalone universal MN TV APK into dist/MN-TV-universal.apk
$ErrorActionPreference = "Stop"
$RepoRoot = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$DistDir = Join-Path $RepoRoot "dist"
New-Item -ItemType Directory -Force -Path $DistDir | Out-Null

Write-Host "Building MN TV Universal APK..." -ForegroundColor Cyan
Push-Location (Join-Path $RepoRoot "launchers\mn-tv")
if (Test-Path ".\gradlew.bat") { .\gradlew.bat --no-daemon assembleRelease --console=plain }
else { gradle --no-daemon assembleRelease --console=plain }
if ($LASTEXITCODE -ne 0) { Pop-Location; exit $LASTEXITCODE }
Copy-Item "app\build\outputs\apk\release\app-release.apk" (Join-Path $DistDir "MN-TV-universal.apk") -Force
Copy-Item "app\build\outputs\apk\release\app-release.apk" (Join-Path $RepoRoot "MN-TV-universal.apk") -Force
Pop-Location

Write-Host "Built APK:" -ForegroundColor Green
Get-ChildItem (Join-Path $RepoRoot "MN-TV-universal.apk") | Select-Object Name, Length
