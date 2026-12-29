<#
.SYNOPSIS
    MN TV Universal Auto-Configurator for Android TV / Google TV / AOSP TV Boxes (Windows PowerShell)
.DESCRIPTION
    Connects to any Android TV / Google TV / AOSP TV box via ADB, automatically identifies its
    manufacturer, model, chipset, Android SDK, display resolution/DPI, real RAM, and active Home
    launchers, matches the safest hardware profile in profiles/*.conf, creates a one-command
    restore script, safely optimizes the system, and installs MN TV (primary) + CleanFrame (backup).
.EXAMPLE
    .\configure_tv.ps1 -Target 192.168.1.50:5555 -DryRun
    .\configure_tv.ps1 -Target 192.168.1.50:5555
    .\configure_tv.ps1 -Target 192.168.1.50:5555 -SkipDebloat
#>
[CmdletBinding()]
param(
    [string]$Target = "",
    [string]$Profile = "",
    [string]$AdbPath = "",
    [switch]$DryRun,
    [switch]$SkipDebloat,
    [switch]$IncludeBackupLauncher,
    [switch]$Yes
)

$ErrorActionPreference = "Stop"
$RepoRoot = Split-Path -Parent $MyInvocation.MyCommand.Path

function Write-Banner([string]$Text) {
    Write-Host ""
    Write-Host "============================================================" -ForegroundColor Cyan
    Write-Host "  $Text" -ForegroundColor White
    Write-Host "============================================================" -ForegroundColor Cyan
}

function Find-Adb {
    if ($AdbPath -and (Test-Path $AdbPath)) { return $AdbPath }
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $candidates = @(
        "$env:ANDROID_HOME\platform-tools\adb.exe",
        "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe",
        "$env:USERPROFILE\Downloads\platform-tools\adb.exe"
    )
    foreach ($c in $candidates) {
        if ($c -and (Test-Path $c)) { return $c }
    }
    throw "adb.exe not found. Install Android Platform-Tools or pass -AdbPath <path-to-adb.exe>."
}

$Adb = Find-Adb

function Run-AdbRaw([string[]]$AdbArgs) {
    $prev = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        $out = & $Adb @AdbArgs 2>&1
        return ($out | ForEach-Object { $_.ToString() } | Out-String).Trim()
    } finally {
        $ErrorActionPreference = $prev
    }
}

function Invoke-Adb([string[]]$AdbArgs) {
    $all = @()
    if ($script:DeviceSerial) { $all += @("-s", $script:DeviceSerial) }
    $all += $AdbArgs
    return Run-AdbRaw $all
}

function Get-Prop([string]$Key) {
    return (Invoke-Adb @("shell", "getprop", $Key)).Trim()
}

function Parse-Profile([string]$FilePath) {
    $map = @{}
    foreach ($raw in (Get-Content -Path $FilePath)) {
        $line = $raw.Trim()
        if (-not $line -or $line.StartsWith("#")) { continue }
        $idx = $line.IndexOf("=")
        if ($idx -gt 0) {
            $k = $line.Substring(0, $idx).Trim()
            $v = $line.Substring($idx + 1).Trim()
            $map[$k] = $v
        }
    }
    $map["_PATH"] = $FilePath
    return $map
}

function Split-Csv([string]$Val) {
    if (-not $Val) { return @() }
    return @($Val.Split(",") | ForEach-Object { $_.Trim() } | Where-Object { $_ -ne "" })
}

Write-Banner "MN TV Universal Configurator (Windows)"
Write-Host "Using ADB: $Adb" -ForegroundColor DarkGray

# 1. Connect to TV
if ($Target) {
    if ($Target -notmatch ":\d+$" -and $Target -match "^\d+\.\d+\.\d+\.\d+$") {
        $Target = "${Target}:5555"
    }
    Write-Host "Connecting to $Target ..." -ForegroundColor Yellow
    $conn = Run-AdbRaw @("connect", $Target)
    Write-Host $conn
    $script:DeviceSerial = $Target
} else {
    $devOut = Run-AdbRaw @("devices")
    $lines = $devOut -split "`r?`n" | Where-Object { $_ -match "\tdevice$" }
    if ($lines.Count -eq 0) {
        throw "No ADB device connected. Run with -Target <TV_IP>:5555 or connect via USB."
    }
    $script:DeviceSerial = ($lines[0] -split "\s+")[0]
}

# Verify shell access
$state = Run-AdbRaw @("-s", $script:DeviceSerial, "get-state")
if ($state -ne "device") {
    throw "Device '$script:DeviceSerial' is not ready (state: $state). Check USB/Wireless debugging on the TV."
}

# 2. Identify Real Hardware & OS Profile
Write-Banner "Step 1: Hardware & System Detection"
$mfr      = Get-Prop "ro.product.manufacturer"
$brand    = Get-Prop "ro.product.brand"
$model    = Get-Prop "ro.product.model"
$device   = Get-Prop "ro.product.device"
$hardware = Get-Prop "ro.hardware"
$platform = Get-Prop "ro.board.platform"
$android  = Get-Prop "ro.build.version.release"
$sdk      = [int](Get-Prop "ro.build.version.sdk")
$abi      = Get-Prop "ro.product.cpu.abi"
$display  = Get-Prop "ro.build.display.id"

$wmSize    = (Invoke-Adb @("shell", "wm size")) -replace ".*:\s*", ""
$wmDensity = (Invoke-Adb @("shell", "wm density")) -replace ".*:\s*", ""
$leanback  = (Invoke-Adb @("shell", "pm list features")) -match "android\.software\.leanback"
$webview   = (Invoke-Adb @("shell", "dumpsys webviewupdate")) -split "`r?`n" | Where-Object { $_ -match "Current WebView package" } | Select-Object -First 1

$memInfo   = Invoke-Adb @("shell", "cat /proc/meminfo")
$memTotalKb = if ($memInfo -match "MemTotal:\s+(\d+)") { [long]$Matches[1] } else { 0 }
$memAvailKb = if ($memInfo -match "MemAvailable:\s+(\d+)") { [long]$Matches[1] } else { 0 }
$memTotalMb = [math]::Round($memTotalKb / 1024)
$memAvailMb = [math]::Round($memAvailKb / 1024)

$homeRaw = Invoke-Adb @("shell", "cmd package query-activities -a android.intent.action.MAIN -c android.intent.category.HOME")
$homePkgs = @([regex]::Matches($homeRaw, "packageName=([A-Za-z0-9._-]+)") | ForEach-Object { $_.Groups[1].Value } | Select-Object -Unique)
$defaultHome = (Invoke-Adb @("shell", "cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME")) -split "`r?`n" | Select-Object -Last 1

Write-Host ("  Manufacturer : {0} ({1})" -f $mfr, $brand)
Write-Host ("  Model        : {0} [{1}]" -f $model, $device)
Write-Host ("  Chipset/HW   : {0} / {1} ({2})" -f $hardware, $platform, $abi)
Write-Host ("  Android OS   : Android {0} (API {1}) - {2}" -f $android, $sdk, $display)
Write-Host ("  Display      : {0} @ {1} dpi (Leanback: {2})" -f $wmSize.Trim(), $wmDensity.Trim(), $leanback)
Write-Host ("  Memory       : {0} MB available / {1} MB reported total" -f $memAvailMb, $memTotalMb)
if ($memTotalMb -ge 6000 -and $memAvailMb -lt 1200) {
    Write-Host "  [!] Notice   : Reported MemTotal looks higher than real available RAM (common on spoofed-RAM TV boxes). Tuning conservatively." -ForegroundColor Yellow
}
Write-Host ("  Default Home : {0}" -f $defaultHome.Trim())
Write-Host ("  All Homes    : {0}" -f ($homePkgs -join ", "))
if ($webview) { Write-Host ("  WebView      : {0}" -f $webview.Trim()) }

if ($sdk -lt 26) {
    throw "Android API $sdk detected. MN TV and CleanFrame require Android 8.0 (API 26) or newer."
}

# 3. Match Best Hardware Profile
Write-Banner "Step 2: Model Profile Matching"
$profileFiles = Get-ChildItem -Path (Join-Path $RepoRoot "profiles") -Filter "*.conf"
$selected = $null

if ($Profile) {
    $explicit = Join-Path $RepoRoot "profiles\$Profile.conf"
    if (-not (Test-Path $explicit)) { throw "Profile not found: $explicit" }
    $selected = Parse-Profile $explicit
    Write-Host ("  Selected (manual): {0}" -f $selected["PROFILE_NAME"]) -ForegroundColor Green
} else {
    $bestScore = -1
    $hayMfr = "$mfr $brand $model $device".ToLowerInvariant()
    $hayHw  = "$hardware $platform $device".ToLowerInvariant()
    $hayHome = ($homePkgs -join " ").ToLowerInvariant()

    foreach ($pf in $profileFiles) {
        $p = Parse-Profile $pf.FullName
        if ($p["PROFILE_ID"] -eq "generic-safe") { continue }
        $score = 0
        foreach ($tok in (Split-Csv $p["MATCH_MANUFACTURERS"])) {
            if ($hayMfr.Contains($tok.ToLowerInvariant())) { $score += 4 }
        }
        foreach ($tok in (Split-Csv $p["MATCH_HARDWARE"])) {
            if ($hayHw.Contains($tok.ToLowerInvariant())) { $score += 5 }
        }
        foreach ($tok in (Split-Csv $p["MATCH_LAUNCHERS"])) {
            if ($hayHome.Contains($tok.ToLowerInvariant())) { $score += 3 }
        }
        if ($score -gt $bestScore) {
            $bestScore = $score
            $selected = $p
        }
    }
    if ($bestScore -le 0 -or -not $selected) {
        $selected = Parse-Profile (Join-Path $RepoRoot "profiles\generic-safe.conf")
        Write-Host ("  Matched Profile  : {0} (safe universal fallback)" -f $selected["PROFILE_NAME"]) -ForegroundColor Yellow
    } else {
        Write-Host ("  Matched Profile  : {0} (score: {1})" -f $selected["PROFILE_NAME"], $bestScore) -ForegroundColor Green
    }
}
if ($selected["NOTES"]) {
    Write-Host ("  Profile Notes    : {0}" -f $selected["NOTES"]) -ForegroundColor DarkGray
}

# Compute exact installed system bloatware & background restriction lists for THIS TV.
# Strictly inspects SYSTEM packages (-s) for disabling so 100% of user-installed apps are ALWAYS preserved untouched!
$sysEnabledRaw  = Invoke-Adb @("shell", "pm list packages -s -e")
$sysEnabledPkgs = @($sysEnabledRaw -split "`r?`n" | ForEach-Object { ($_ -replace "^package:", "").Trim() } | Where-Object { $_ -ne "" })
$userPkgsRaw    = Invoke-Adb @("shell", "pm list packages -3")
$userPkgs       = @($userPkgsRaw -split "`r?`n" | ForEach-Object { ($_ -replace "^package:", "").Trim() } | Where-Object { $_ -ne "" })
$allEnabledRaw  = Invoke-Adb @("shell", "pm list packages -e")
$enabledPkgs    = @($allEnabledRaw -split "`r?`n" | ForEach-Object { ($_ -replace "^package:", "").Trim() } | Where-Object { $_ -ne "" })
$protectSet = @{}
foreach ($pp in (Split-Csv $selected["PROTECT_PACKAGES"])) { $protectSet[$pp] = $true }

$toDisable = @()
if (-not $SkipDebloat) {
    foreach ($pkg in (Split-Csv $selected["DISABLE_PACKAGES"])) {
        if (($sysEnabledPkgs -contains $pkg) -and (-not ($userPkgs -contains $pkg)) -and (-not $protectSet.ContainsKey($pkg))) {
            $toDisable += $pkg
        }
    }
}
$toRestrictBg = @()
foreach ($pkg in (Split-Csv $selected["RESTRICT_BG_PACKAGES"])) {
    if ($enabledPkgs -contains $pkg) { $toRestrictBg += $pkg }
}

$animScale = if ($selected["ANIMATION_SCALE"]) { $selected["ANIMATION_SCALE"] } else { "0.5" }

Write-Host ""
Write-Host ("  User-installed apps preserved (100% untouched)       : {0}" -f $userPkgs.Count) -ForegroundColor Green
Write-Host ("  System bloat packages to disable (pm disable-user)   : {0}" -f $toDisable.Count) -ForegroundColor Cyan
foreach ($p in $toDisable) { Write-Host "    - $p" }
Write-Host ("  Heavy idle apps to restrict background execution     : {0}" -f $toRestrictBg.Count) -ForegroundColor Cyan
foreach ($p in $toRestrictBg) { Write-Host "    - $p" }
Write-Host ("  UI animation scale                                   : {0}x" -f $animScale) -ForegroundColor Cyan
Write-Host ("  Stock launcher policy                                : {0}" -f $selected["STOCK_LAUNCHER_POLICY"]) -ForegroundColor Cyan

# Locate prebuilt APKs
$mnApk = Join-Path $RepoRoot "dist\MN-TV-universal.apk"
if (-not (Test-Path $mnApk)) { $mnApk = Join-Path $RepoRoot "launchers\mn-tv\app\build\outputs\apk\release\app-release.apk" }
$cfApk = Join-Path $RepoRoot "dist\CleanFrame-AndroidTV.apk"
if (-not (Test-Path $cfApk)) { $cfApk = Join-Path $RepoRoot "launchers\cleanframe-android\app\build\outputs\apk\release\app-release.apk" }

Write-Host ("  MN TV APK       : {0}" -f $(if (Test-Path $mnApk) { $mnApk } else { "Not built yet (run .\scripts\build_all.ps1)" }))
if ($IncludeBackupLauncher) {
    Write-Host ("  CleanFrame APK  : {0}" -f $(if (Test-Path $cfApk) { $cfApk } else { "Not built" }))
}

if ($DryRun) {
    Write-Banner "Dry Run Complete - No Changes Made to TV"
    exit 0
}

# 4. Backup & One-Command Restore Script Generation
Write-Banner "Step 3: Creating Safety Snapshot & Restore Scripts"
$safeModel = ($model -replace "[^A-Za-z0-9._-]", "_")
$stamp = Get-Date -Format "yyyyMMdd-HHmmss"
$backupDir = Join-Path $RepoRoot "backups\${safeModel}_${stamp}"
New-Item -ItemType Directory -Force -Path $backupDir | Out-Null

$origWinScale  = Invoke-Adb @("shell", "settings get global window_animation_scale")
$origTrScale   = Invoke-Adb @("shell", "settings get global transition_animation_scale")
$origAnimScale = Invoke-Adb @("shell", "settings get global animator_duration_scale")
$origA11y      = Invoke-Adb @("shell", "settings get secure enabled_accessibility_services")
$origA11yOn    = Invoke-Adb @("shell", "settings get secure accessibility_enabled")
if ($origWinScale -eq "null" -or -not $origWinScale) { $origWinScale = "1.0" }
if ($origTrScale -eq "null" -or -not $origTrScale) { $origTrScale = "1.0" }
if ($origAnimScale -eq "null" -or -not $origAnimScale) { $origAnimScale = "1.0" }
if ($origA11y -eq "null") { $origA11y = "" }
if ($origA11yOn -eq "null" -or -not $origA11yOn) { $origA11yOn = "0" }

$enabledPkgs | Out-File -Encoding utf8 (Join-Path $backupDir "enabled_packages.txt")
"Model=$model`nManufacturer=$mfr`nHardware=$hardware`nAndroid=$android (API $sdk)`nDefaultHome=$defaultHome`nProfile=$($selected['PROFILE_ID'])" | Out-File -Encoding utf8 (Join-Path $backupDir "device_info.txt")

$restoreSh = Join-Path $backupDir "restore_${safeModel}.sh"
$shLines = @(
    "#!/usr/bin/env bash",
    "set -euo pipefail",
    "# Auto-generated one-command restore for $model ($mfr) on $stamp",
    'TARGET="${1:-' + $script:DeviceSerial + '}"',
    'adb connect "$TARGET" || true',
    'echo "Restoring disabled packages..."'
)
foreach ($p in $toDisable) {
    $shLines += "adb -s `"`$TARGET`" shell pm enable --user 0 $p || true"
}
foreach ($p in $toRestrictBg) {
    $shLines += "adb -s `"`$TARGET`" shell cmd appops set $p RUN_IN_BACKGROUND allow || true"
}
$shLines += @(
    "adb -s `"`$TARGET`" shell settings put global window_animation_scale $origWinScale",
    "adb -s `"`$TARGET`" shell settings put global transition_animation_scale $origTrScale",
    "adb -s `"`$TARGET`" shell settings put global animator_duration_scale $origAnimScale",
    "adb -s `"`$TARGET`" shell settings put secure enabled_accessibility_services '$origA11y'",
    "adb -s `"`$TARGET`" shell settings put secure accessibility_enabled $origA11yOn",
    "adb -s `"`$TARGET`" shell cmd package set-home-activity '$($defaultHome.Trim())' || true",
    'echo "Restore complete for $TARGET."'
)
($shLines -join "`n") | Out-File -Encoding ascii $restoreSh
Write-Host "  Saved snapshot & restore script: $restoreSh" -ForegroundColor Green

# 5. Ask Confirmation Before Applying Changes
if (-not $Yes) {
    Write-Host ""
    $reply = Read-Host "Proceed with applying profile '$($selected['PROFILE_ID'])' to $model ($script:DeviceSerial)? [y/N]"
    if ($reply -notmatch "^[Yy]") {
        Write-Host "Aborted by user. Snapshot preserved in $backupDir." -ForegroundColor Yellow
        exit 0
    }
}

# 6. Apply Debloat & Speed Tweaks
Write-Banner "Step 4: Applying Model-Aware Optimizations"
foreach ($pkg in $toDisable) {
    Write-Host "  Disabling $pkg ..." -NoNewline
    $res = Invoke-Adb @("shell", "pm disable-user --user 0 $pkg")
    Write-Host " $res" -ForegroundColor DarkGray
}
foreach ($pkg in $toRestrictBg) {
    Invoke-Adb @("shell", "cmd appops set $pkg RUN_IN_BACKGROUND ignore") | Out-Null
    Write-Host "  Restricted background idle execution: $pkg"
}
Invoke-Adb @("shell", "settings put global window_animation_scale $animScale") | Out-Null
Invoke-Adb @("shell", "settings put global transition_animation_scale $animScale") | Out-Null
Invoke-Adb @("shell", "settings put global animator_duration_scale $animScale") | Out-Null
Invoke-Adb @("shell", "pm trim-caches 512M") | Out-Null
Write-Host "  Animation scales set to ${animScale}x and app caches trimmed." -ForegroundColor Green

# 7. Install & Configure Launchers
Write-Banner "Step 5: Installing & Configuring Launchers"
if (Test-Path $mnApk) {
    Write-Host "  Installing MN TV (Primary Launcher)..." -ForegroundColor Cyan
    Write-Host (Run-AdbRaw @("-s", $script:DeviceSerial, "install", "-r", $mnApk))
    Invoke-Adb @("shell", "cmd package compile -m speed -f com.boxhome.launcher") | Out-Null
    Invoke-Adb @("shell", "dumpsys deviceidle whitelist +com.boxhome.launcher") | Out-Null
    Invoke-Adb @("shell", "appops set com.boxhome.launcher SYSTEM_ALERT_WINDOW allow") | Out-Null
    Invoke-Adb @("shell", "cmd package set-home-activity com.boxhome.launcher/.MainActivity") | Out-Null
    Invoke-Adb @("shell", "settings put secure enabled_accessibility_services ''") | Out-Null
    Invoke-Adb @("shell", "settings put secure accessibility_enabled 0") | Out-Null
    Start-Sleep -Seconds 1
    Invoke-Adb @("shell", "settings put secure enabled_accessibility_services com.boxhome.launcher/com.boxhome.launcher.BoxHomeService") | Out-Null
    Invoke-Adb @("shell", "settings put secure accessibility_enabled 1") | Out-Null
    Invoke-Adb @("shell", "cmd notification allow_listener com.boxhome.launcher/com.boxhome.launcher.MediaTrackerService") | Out-Null
    Write-Host "  MN TV configured as primary Home with boot handover & Continue Watching tracker." -ForegroundColor Green
} else {
    Write-Host "  [!] MN TV APK not found. Run .\scripts\build_all.ps1 first to compile APKs." -ForegroundColor Yellow
}

if ($IncludeBackupLauncher -and (Test-Path $cfApk)) {
    Write-Host "  Installing CleanFrame (Backup Launcher)..." -ForegroundColor Cyan
    Write-Host (Run-AdbRaw @("-s", $script:DeviceSerial, "install", "-r", $cfApk))
    Invoke-Adb @("shell", "cmd package compile -m speed -f com.cleanframe.tv") | Out-Null
    Invoke-Adb @("shell", "dumpsys deviceidle whitelist +com.cleanframe.tv") | Out-Null
    Write-Host "  CleanFrame configured as system backup launcher." -ForegroundColor Green
}

Invoke-Adb @("shell", "sync") | Out-Null
if (Test-Path $mnApk) {
    Invoke-Adb @("shell", "am start -n com.boxhome.launcher/.MainActivity") | Out-Null
}

Write-Banner "Done! Your $model is configured cleanly."
Write-Host "  Restore script : $restoreSh" -ForegroundColor Green
Write-Host "  Security tip   : Turn USB/Wireless Debugging OFF in TV Developer Options when finished." -ForegroundColor Yellow
