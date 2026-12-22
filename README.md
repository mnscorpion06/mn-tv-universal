# MN TV Universal — Model-Aware Android TV / Google TV Configurator & Dual-Launcher Suite

[![Build Android TV APKs](https://github.com/mnscorpion06/mn-tv-universal/actions/workflows/build.yml/badge.svg)](https://github.com/mnscorpion06/mn-tv-universal/actions/workflows/build.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

A **safe, model-aware universal system configurator** and **dual-launcher suite** for **Android TV, Google TV, OEM Smart TVs, Fire TV, and Rockchip / Amlogic / Allwinner AOSP TV boxes** (Android 8.0 / API 26+).

> **Pure System Configuration — Zero Bundled Third-Party Apps:** This project does **not** bundle, install, or remove any of your personal apps (such as Netflix, Stremio, Plex, VLC, YouTube, IPTV players, etc.). The configurator strictly targets known system bloatware only (`pm list packages -s`), preserves **100% of your existing installed apps, user data, accounts, and OEM TV hardware components**, and both launchers automatically discover whatever apps are already installed on your TV.

Automatically detects your TV's real manufacturer, model, chipset, Android version, resolution/DPI, real available RAM, and stock Home launcher — generates a **one-command restore backup**, safely optimizes your TV without uninstalling system packages, and configures:

1. **MN TV (`com.boxhome.launcher`)** — Fast, ad-free, customizable primary TV Home launcher
2. **CleanFrame for Android TV (`com.cleanframe.tv`)** — Gallery-grade backup launcher ported from [nthnclrk/CleanFrame](https://github.com/nthnclrk/CleanFrame) with 30 curated artworks (including Hokusai's *Red Fuji*) and 14 live-preview settings

---

## Screenshots

### MN TV — Cinema Style (Default Home)
![MN TV Cinema Home](docs/screenshots/mn-tv-cinema.jpg)

| HomeOS Editorial Style | Zen Minimal Style |
| :---: | :---: |
| ![MN TV HomeOS Editorial](docs/screenshots/mn-tv-homeos.jpg) | ![MN TV Zen Minimal](docs/screenshots/mn-tv-zen.jpg) |

| Interactive Hold-OK App Sorting | CleanFrame Backup Launcher |
| :---: | :---: |
| ![MN TV Live App Sorting](docs/screenshots/mn-tv-live-sorting.jpg) | ![CleanFrame Android TV Home](docs/screenshots/cleanframe-home.jpg) |

### CleanFrame — Live-Preview Settings
![CleanFrame Live-Preview Settings](docs/screenshots/cleanframe-settings.jpg)

---

## Features

### MN TV Primary Launcher (`launchers/mn-tv`)
- **3 Live-Switchable Launcher Styles** (in the **Customize** tab):
  - **MN TV Cinema** — Dynamic hero movie/show highlights, brand-matched app row, Featured suggestions, and per-app Continue Watching
  - **HomeOS Editorial** — Misty Nordic fjord mountain dusk backdrop, centered translucent tab capsule, frosted Local Time/Date card, bold editorial greeting, and 6 dark-glass app cards
  - **Zen Minimal** — Stylized Red Fuji art, minimal clock & controls, sliding hairline focus bar, and floating white-circle spotlight dock
- **4 Icon Styles & 4 Backdrops** — Mix & match `Brand Cards`, `Dark Glass`, `Zen Spotlight`, or `Circle Badges` with `Dynamic Glow`, `Nordic Mountains`, `Red Fuji Art`, or `Pure Midnight`
- **Hold-OK Interactive App Sorting** — Hold **OK** on any app in **Your apps** to slide it Left/Right live, jump it to slot #1, or sort A–Z / Recently Used
- **Locked Horizontal Navigation** — `LockedHorizontalRecyclerView` keeps Left/Right D-pad navigation strictly inside the active row without jumping upward
- **Real-Time Continue Watching** — Automatically tracks unfinished videos across whatever media or streaming apps are already installed on your TV via `MediaSessionManager` (hidden automatically when empty)
- **User-Controlled Suggestions** — Add or remove Featured suggestions and Hero suggestions anytime, or switch sources (`Trending Movies`, `Trending Series`, `What's Coming`, `Movie Trailers`, `Continue Watching`, or any media app installed on your TV)
- **Customizable Profile & Device Settings** — Top-bar Search + Device Settings gear + customizable non-orange Profile avatar with Google Account sign-in
- **Universal Boot Handover (`BoxHomeService`)** — Dynamically discovers OEM stock launchers on any TV model and redirects Home/boot cleanly to MN TV **without disabling stock launchers** (preventing boot-loop/black-screen bricks)
- **Built-In Online OTA Updates (`UpdateManager`)** — Automatically checks signed GitHub Releases (`update.json`), verifies SHA-256 checksums, and updates both **MN TV** and **CleanFrame** over Wi-Fi right from your TV remote

### CleanFrame Backup Launcher (`launchers/cleanframe-android`)
- Full Android TV adaptation of the MIT-licensed [CleanFrame](https://github.com/nthnclrk/CleanFrame) interface
- **30 curated photographs & classic artworks** (including *Red Fuji*, *Misty coast*, *Northern lights*, *Composition VIII*, *Northeaster*)
- **3 layouts** (`Horizon`, `Dock`, `List`), **4 fonts** (`Manrope`, `Allo`, `Geist`, `Newsreader`), and **14 live-preview adjustments**
- Real Android TV app discovery, real app icons, DPI-accurate 1920×1080 scaling, full D-pad remote control, and 1-click return to MN TV

---

## Supported TV Models & Auto-Matched Profiles

The configurator inspects `getprop` hardware values and active Home packages to automatically select the safest matching profile in [`profiles/`](profiles/):

| Profile | Auto-Matched TVs & Chipsets | Stock Launcher Safety |
| --- | --- | --- |
| `rockchip-aosp.conf` | Rockchip RK3566 / RK3568 / RK3588 / RK3318, MASTERPRO, H96, X96, T95 | Kept enabled + Accessibility takeover |
| `amlogic-aosp.conf` | Amlogic S905X3 / S905X4 / S922X, Mecool, Tanix, Ugoos, Beelink | Kept enabled + Accessibility takeover |
| `allwinner-aosp.conf` | Allwinner H616 / H618 / H313 / H6 boxes | Kept enabled + low-RAM tuning |
| `google-tv.conf` | Chromecast w/ Google TV, Google TV Streamer, Onn 4K / Pro | Kept enabled + safe ad-row debloat |
| `android-tv.conf` | Nvidia Shield TV, Xiaomi Mi Box / TV Stick, standard Android TV | Kept enabled + safe ad-row debloat |
| `oem-smart-tv.conf` | Sony Bravia, TCL, Hisense, Philips, Panasonic, Sharp Smart TVs | Protects HDMI, tuner, HDR & BT remote |
| `fire-tv.conf` | Amazon Fire TV Stick / 4K / Max / Cube | Non-destructive FireOS-safe rules |
| `generic-safe.conf` | Any unlisted Android TV / AOSP TV box | Conservative universal fallback |

---

## Quick Start

### 1. Enable Debugging on Your TV
On your TV: **Settings → Device Preferences / System → About → click Build 7 times** → open **Developer Options → enable USB / Network Debugging**.

### 2. Preview Your TV's Auto-Detected Profile (Dry Run — Zero Changes)

**Windows (PowerShell):**
```powershell
powershell -ExecutionPolicy Bypass -File .\configure_tv.ps1 -Target 192.168.1.50:5555 -DryRun
```

**macOS / Linux / Git Bash:**
```bash
chmod +x configure_tv.sh
./configure_tv.sh --target 192.168.1.50:5555 --dry-run
```

### 3. Build APKs (or Download from GitHub Releases)
Requires **OpenJDK 17** and **Android SDK 34** (`ANDROID_HOME` set):

**Windows:**
```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\build_all.ps1
```

**macOS / Linux:**
```bash
./scripts/build_all.sh
```
Both APKs are placed in `dist/MN-TV-universal.apk` and `dist/CleanFrame-AndroidTV.apk`.

### 4. Configure Your TV Safely
**Windows:**
```powershell
powershell -ExecutionPolicy Bypass -File .\configure_tv.ps1 -Target 192.168.1.50:5555
```

**macOS / Linux:**
```bash
./configure_tv.sh --target 192.168.1.50:5555
```

Useful flags:
- `--dry-run` / `-DryRun` — inspect hardware detection & profile match without changing anything
- `--profile <id>` / `-Profile <id>` — manually select a profile from `profiles/`
- `--skip-debloat` / `-SkipDebloat` — install & configure launchers only
- `--skip-backup` / `-SkipBackupLauncher` — install MN TV only

---

## Online Over-The-Air (OTA) Updates

Every TV running **MN TV v3.3+** supports automatic online updates directly from [GitHub Releases](https://github.com/mnscorpion06/mn-tv-universal/releases):

- **Automatic checks:** MN TV checks `https://github.com/mnscorpion06/mn-tv-universal/releases/latest/download/update.json` once every 24 hours over HTTPS.
- **Manual checks anytime:** Open **Device Settings (gear icon) → Check for Online Updates** or **Customize → Online Software Updates**.
- **Verified & safe:** Both APKs are signed with the same permanent release certificate and verified against their **SHA-256 checksum** before Android's PackageInstaller installs the update in place — preserving all user apps, settings, and customization.

### Publishing a New Release to All TVs

1. Bump `versionCode` and `versionName` in `launchers/mn-tv/app/build.gradle` (and/or `launchers/cleanframe-android/app/build.gradle`).
2. Commit and push a new version tag:
   ```bash
   git add -A
   git commit -m "Release v1.1.0"
   git push origin main
   git tag v1.1.0
   git push origin v1.1.0
   ```
3. GitHub Actions automatically builds and signs both APKs, computes their SHA-256 hashes, generates `update.json`, and publishes a new GitHub Release that every TV picks up online.

---

## Backup & One-Command Restore

Before modifying anything, the configurator saves a full snapshot and generates a device-specific restore script in `backups/<MODEL>_<TIMESTAMP>/restore_<MODEL>.sh`:

```bash
./backups/MY_TV_20261221-103000/restore_MY_TV.sh 192.168.1.50:5555
```

- System apps are **never uninstalled** — only user-disabled (`pm disable-user --user 0`).
- Stock launchers are **kept enabled** by default so an unexpected crash can never soft-brick your TV.
- Always **turn USB / Network Debugging OFF** in TV Developer Options once setup is complete.

---

## Repository Layout

```text
mn-tv-universal/
├── configure_tv.ps1              # Universal Windows PowerShell TV configurator
├── configure_tv.sh               # Universal macOS / Linux Bash TV configurator
├── docs/screenshots/             # Full-HD launcher & settings screenshots
├── profiles/                     # Modular per-model / per-chipset TV profiles
├── launchers/
│   ├── mn-tv/                    # MN TV primary Android TV launcher source
│   └── cleanframe-android/       # CleanFrame Android TV backup launcher port
├── scripts/
│   ├── build_all.ps1             # Build both APKs on Windows
│   └── build_all.sh              # Build both APKs on Linux / macOS
├── .github/workflows/build.yml   # Automated CI builds & GitHub Releases
├── GITHUB_PUBLISH_GUIDE.md       # Step-by-step guide to publish on GitHub
├── THIRD_PARTY_NOTICES.md        # Artwork, font & upstream attribution
└── LICENSE                       # MIT License
```

---

## Credits & Licences

- **MN TV Universal & Configurator**: MIT License ([LICENSE](LICENSE))
- **CleanFrame UI, Wallpapers & Public Fonts**: Ported from [nthnclrk/CleanFrame](https://github.com/nthnclrk/CleanFrame) under the MIT License; third-party artwork and font terms are documented in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
- **Debloat Workflow Inspiration**: Inspired by community Android TV debloat practices including [Gathin23/cleanyourtv](https://github.com/Gathin23/cleanyourtv).
