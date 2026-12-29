# MN TV Universal — Standalone Android TV Launcher APK & Universal Configurator

[![Build Android TV APKs](https://github.com/mnscorpion06/mn-tv-universal/actions/workflows/build.yml/badge.svg)](https://github.com/mnscorpion06/mn-tv-universal/actions/workflows/build.yml)
[![Latest Release](https://img.shields.io/github/v/release/mnscorpion06/mn-tv-universal?label=Latest%20APK&color=2563eb)](https://github.com/mnscorpion06/mn-tv-universal/releases/latest)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

A **standalone, zero-PC, universal Android TV Home launcher APK (`MN-TV-universal.apk`)** engineered to run smoothly across **all Android TV, Google TV, Amazon Fire TV, OEM Smart TV, and Rockchip / Amlogic / Allwinner AOSP TV box firmware** (Android 8.0 / API 26 through Android 15 / API 35).

> **100% Standalone & Universal — Zero Personal Data or Bundled Third-Party Apps:** MN TV bundles zero third-party apps, zero credentials, and zero device-specific hardcoding. It automatically discovers your installed TV apps, adapts to your TV's firmware, resolution (720p / 1080p / 4K), and Android API level, and stays updated over Wi-Fi via signed GitHub Releases.

---

## Install Directly on Any TV from GitHub (No PC Required)

### Direct APK Download (Included Right in This Repository)
- **APK File in Repo:** [`MN-TV-universal.apk`](MN-TV-universal.apk)
- **Direct Raw Download URL:** `https://github.com/mnscorpion06/mn-tv-universal/raw/main/MN-TV-universal.apk`
- **Releases & OTA Manifest:** [GitHub Releases](https://github.com/mnscorpion06/mn-tv-universal/releases/latest)

### Step-by-Step TV Install (Downloader App, Browser, or USB)
1. **Option A — Downloader App (Fastest on Android TV / Google TV / Fire TV):**
   - Open the **Downloader** app (or any TV browser) and enter:
     ```text
     https://github.com/mnscorpion06/mn-tv-universal/raw/main/MN-TV-universal.apk
     ```
   - Allow **Install Unknown Apps** when prompted and tap **Install**.
2. **Option B — USB Flash Drive:**
   - Click [`MN-TV-universal.apk`](MN-TV-universal.apk) right here in this repository → **Download**, copy it to an **NTFS or FAT32** USB drive, plug it into your TV, and install it with your TV's file manager.
3. **One-Tap Universal Setup Inside the App (No PC / No ADB Needed):**
   - Open **MN TV** → go to **Customize → System & Setup → Universal TV & Firmware Setup**.
   - MN TV auto-detects your TV firmware and gives 1-click shortcuts to:
     - **Set Default Home Launcher** (sets MN TV as your Home screen safely)
     - **Enable Home Button & Boot Redirect** (Accessibility handover — never disables stock OEM launchers, so your TV can never soft-brick)
     - **Enable Real-Time Continue Watching** (Notification access for live playback tracking)
     - **Allow GitHub Online Updates** (enables 1-click signed OTA updates from GitHub Releases)

---

## Screenshots

| MN TV Cinema Home | Unified Library & Real-Time Sync |
| :---: | :---: |
| ![MN TV Cinema Home](docs/screenshots/mn-tv-cinema.jpg) | ![MN TV Library & Sync](docs/screenshots/mn-tv-library.jpg) |

---

## Universal Android TV & Firmware Compatibility

MN TV adapts automatically at runtime across every major TV platform and Android version:

| Platform / Firmware | Android Versions | Auto-Configured Features |
| --- | --- | --- |
| **Google TV** (Chromecast, Google TV Streamer, Onn 4K / Pro) | Android 10 – 15 | Direct-Boot FBE safe, AGSL Liquid Glass (API 33+), `launcherx` Home redirect |
| **Standard Android TV** (NVIDIA Shield TV, Xiaomi Mi Box / Stick) | Android 8 – 14 | Leanback + Standard app discovery, Voice Search, MediaSession tracking |
| **OEM Smart TVs** (Sony Bravia, TCL, Hisense, Philips, Panasonic, Sharp) | Android 8 – 14 | Stock OEM launcher handover without disabling TV inputs, tuner, or HDR |
| **Amazon Fire TV** (Fire TV Stick / 4K / Max / Cube) | FireOS 6 – 8 | Keyboard & voice fallback when Google Speech isn't installed, Fire Home redirect |
| **Rockchip / Amlogic / Allwinner AOSP TV Boxes** (H96, X96, Mecool, Ugoos, etc.) | Android 8 – 14 | Fast low-RAM rendering, hardware-matched graphics fallback, instant Direct-Boot |

---

## Features (`MN TV v4.6`)

- **Full-Bleed Cinema Hero & Adaptive Poster Ambient Backdrop** — Widescreen 16:9 hero artwork with transparent title logos, ratings/genres, live Poster Ambient color extraction, and zero-allocation cached poster rendering
- **Apple tvOS-Inspired Liquid Glass & Motion System** — Real GPU AGSL `RuntimeShader` refractive Liquid Glass on Android 13+, `RenderEffect` blur on Android 12, and multi-layer refractive glass on Android 8–11; smooth morphing pill tab bar, shared-axis screen transitions, 3D tilt, focus bloom, and subtle navigation sound effects
- **Voice Movie & TV Series Search + Random Movie Picker** — Multi-accent inline voice recognition (with automatic system fallback & keyboard input on non-Google firmware), direct deep-link launch into your media app, and an algorithm-powered **Random** movie generator
- **56 Built-In Profile Avatars & Clean Customization** — Instant D-pad avatar picker, customizable Icon Styles (`Brand Cards`, `Dark Glass`, `Zen Spotlight`, `Circle Badges`), Backdrops (`Poster Ambient`, `Dynamic Glow`, `Pure Midnight`), Hold-OK interactive app reordering, and optional secondary launcher support (`tvOS Launcher` if installed)
- **Auto-Adapting Media & Real-Time Library** — Combines Watch Later, live Continue Watching (via `MediaSessionManager`), and trending movie/series catalogs that adapt cleanly whether or not Nuvio TV or Stremio is installed (with optional on-box QR Nuvio Cloud Sync when Nuvio is present)
- **Strict Power-Off Stay-Off & Clean Boot Safety** — Never intercepts remote Power/Sleep keys, halts all background timers/redirects immediately on `ACTION_SCREEN_OFF`, verifies `PowerManager.isInteractive()` before any Home handover so the device stays **completely off** until you turn it on yourself, and boots cleanly after full system unlock (zero early-boot loops across Android 8–15 firmware)
- **Signed GitHub Online Updates (OTA) & QR Feedback** — Checks `releases/latest/download/update.json` over HTTPS, verifies SHA-256 checksums, installs signed updates in place directly from the TV remote, and includes a quick-scan Feedback QR dialog

---

## Optional: Advanced PC / ADB Auto-Configurator

If you also want to **automatically disable OEM system bloatware**, tune animation speeds, and auto-grant Accessibility/Notification permissions over ADB from a PC, this repository still includes the model-aware configurator scripts with 8 hardware profiles (`profiles/`):

### Preview First (Dry Run — Zero Changes)
**Windows (PowerShell):**
```powershell
powershell -ExecutionPolicy Bypass -File .\configure_tv.ps1 -Target 192.168.1.50:5555 -DryRun
```

**macOS / Linux / Git Bash:**
```bash
chmod +x configure_tv.sh
./configure_tv.sh --target 192.168.1.50:5555 --dry-run
```

### Apply Config & Install MN TV APK
**Windows:**
```powershell
powershell -ExecutionPolicy Bypass -File .\configure_tv.ps1 -Target 192.168.1.50:5555
```

**macOS / Linux:**
```bash
./configure_tv.sh --target 192.168.1.50:5555
```

- Automatically creates a full snapshot and one-command restore script in `backups/<MODEL>_<TIMESTAMP>/restore_<MODEL>.sh`.
- Never uninstalls system packages and preserves 100% of user apps.

---

## Building From Source

Requires **OpenJDK 17** and **Android SDK 34** (`ANDROID_HOME` set):

```powershell
# Windows
powershell -ExecutionPolicy Bypass -File .\scripts\build_all.ps1
```

```bash
# macOS / Linux
./scripts/build_all.sh
```

Output: `dist/MN-TV-universal.apk`

---

## Online Over-The-Air (OTA) Releases via GitHub Actions

Pushing a version tag (`v*`) triggers [`.github/workflows/build.yml`](.github/workflows/build.yml), which builds and signs `MN-TV-universal.apk` with the repository's release keystore, computes its SHA-256 hash, generates `update.json`, and publishes a new GitHub Release automatically. See [`GITHUB_PUBLISH_GUIDE.md`](GITHUB_PUBLISH_GUIDE.md) for details.

---

## License

MIT License — see [`LICENSE`](LICENSE) and [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).
