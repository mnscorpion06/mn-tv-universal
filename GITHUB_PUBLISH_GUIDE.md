# Publishing & Releasing `mn-tv-universal` on GitHub

Repository: https://github.com/mnscorpion06/mn-tv-universal

Direct Latest APK URL (works on all Android TV / Google TV / Fire TV / AOSP TV boxes):
`https://github.com/mnscorpion06/mn-tv-universal/releases/latest/download/MN-TV-universal.apk`

## Publishing Future Online (OTA) Updates to All TVs

Every TV running **MN TV** automatically checks `https://github.com/mnscorpion06/mn-tv-universal/releases/latest/download/update.json` for newer signed releases over HTTPS.

To push a new update worldwide:

1. Bump `versionCode` (integer, must increase) and `versionName` in `launchers/mn-tv/app/build.gradle`.
2. Commit, push, and tag:
   ```powershell
   git add -A
   git commit -m "Release v4.6.0"
   git push origin main
   git tag v4.6.0
   git push origin v4.6.0
   ```
3. GitHub Actions (`.github/workflows/build.yml`) automatically:
   - Compiles and signs `MN-TV-universal.apk` using your permanent release signing keystore stored in GitHub Repository Secrets
   - Generates `update.json` with exact `versionCode`, `versionName`, HTTPS download URL, and SHA-256 checksum
   - Publishes the GitHub Release so every TV can download the APK directly or update in-place via **Check for Updates**

> **Keep Your Release Keystore Safe:** Never lose your permanent `mn-tv-release.jks` keystore or its passwords. Android only allows in-place updates when the new APK is signed with the exact same certificate.
