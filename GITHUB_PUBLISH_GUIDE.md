# Publishing & Releasing `mn-tv-universal` on GitHub

Repository: https://github.com/mnscorpion06/mn-tv-universal

## Publishing Future Online (OTA) Updates to All TVs

Every TV running **MN TV v3.3+** automatically checks `https://github.com/mnscorpion06/mn-tv-universal/releases/latest/download/update.json` for newer signed releases of both **MN TV** and **CleanFrame**.

To push a new update worldwide:

1. Bump `versionCode` (integer, must increase) and `versionName` in:
   - `launchers/mn-tv/app/build.gradle`
   - `launchers/cleanframe-android/app/build.gradle` (if CleanFrame changed)
2. Commit, push, and tag:
   ```powershell
   git add -A
   git commit -m "Release v1.1.0"
   git push origin main
   git tag v1.1.0
   git push origin v1.1.0
   ```
3. GitHub Actions (`.github/workflows/build.yml`) automatically:
   - Signs both release APKs with your permanent release signing keystore stored in GitHub Repository Secrets
   - Generates `update.json` with exact `versionCode`, `versionName`, HTTPS download URLs, and SHA-256 checksums
   - Publishes the GitHub Release so every TV running MN TV can update over Wi-Fi in one click

> **Keep Your Release Keystore Safe:** Never lose your permanent `mn-tv-release.jks` keystore or its passwords. Android only allows in-place app updates when the new APK is signed with the exact same certificate.
