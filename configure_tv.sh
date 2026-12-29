#!/usr/bin/env bash
# MN TV Universal Auto-Configurator for Android TV / Google TV / AOSP TV Boxes (Linux / macOS / Git Bash)
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
TARGET=""
PROFILE_OVERRIDE=""
DRY_RUN=0
SKIP_DEBLOAT=0
AUTO_YES=0

usage() {
  cat <<EOF
Usage: ./configure_tv.sh [options]
  -t, --target <IP[:5555]>   TV IP address (omit to use connected USB ADB device)
  -p, --profile <id>         Force a specific profile from profiles/<id>.conf
  -n, --dry-run              Detect hardware & preview actions without changing TV
      --skip-debloat         Skip disabling bloatware packages
  -y, --yes                  Skip interactive confirmation prompt
  -h, --help                 Show this help
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    -t|--target) TARGET="$2"; shift 2 ;;
    -p|--profile) PROFILE_OVERRIDE="$2"; shift 2 ;;
    -n|--dry-run) DRY_RUN=1; shift ;;
    --skip-debloat) SKIP_DEBLOAT=1; shift ;;
    -y|--yes) AUTO_YES=1; shift ;;
    -h|--help) usage; exit 0 ;;
    *) echo "Unknown option: $1"; usage; exit 1 ;;
  esac
done

command -v adb >/dev/null 2>&1 || { echo "Error: adb not found in PATH."; exit 1; }

SERIAL=""
if [[ -n "$TARGET" ]]; then
  [[ "$TARGET" =~ ^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$ ]] && TARGET="${TARGET}:5555"
  echo "Connecting to $TARGET ..."
  adb connect "$TARGET"
  SERIAL="$TARGET"
else
  SERIAL="$(adb devices | awk 'NR>1 && $2=="device"{print $1; exit}')"
  [[ -n "$SERIAL" ]] || { echo "Error: No ADB device found. Pass --target <TV_IP>:5555"; exit 1; }
fi

adb_s() { adb -s "$SERIAL" "$@"; }
getp() { adb_s shell getprop "$1" | tr -d '\r'; }

echo "============================================================"
echo "  MN TV Universal Configurator (Bash)"
echo "============================================================"

MFR="$(getp ro.product.manufacturer)"
BRAND="$(getp ro.product.brand)"
MODEL="$(getp ro.product.model)"
DEVICE="$(getp ro.product.device)"
HARDWARE="$(getp ro.hardware)"
PLATFORM="$(getp ro.board.platform)"
ANDROID="$(getp ro.build.version.release)"
SDK="$(getp ro.build.version.sdk)"
ABI="$(getp ro.product.cpu.abi)"
DISPLAY_ID="$(getp ro.build.display.id)"
WM_SIZE="$(adb_s shell wm size | tr -d '\r' | tail -n1 | sed 's/.*: *//')"
WM_DENSITY="$(adb_s shell wm density | tr -d '\r' | tail -n1 | sed 's/.*: *//')"
DEFAULT_HOME="$(adb_s shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tr -d '\r' | tail -n1)"
HOME_PKGS="$(adb_s shell cmd package query-activities -a android.intent.action.MAIN -c android.intent.category.HOME | tr -d '\r' | grep -oE 'packageName=[A-Za-z0-9._-]+' | cut -d= -f2 | sort -u | tr '\n' ' ')"
MEM_TOTAL_MB="$(adb_s shell "awk '/MemTotal/{print int(\$2/1024)}' /proc/meminfo" | tr -d '\r')"
MEM_AVAIL_MB="$(adb_s shell "awk '/MemAvailable/{print int(\$2/1024)}' /proc/meminfo" | tr -d '\r')"

echo "  Manufacturer : $MFR ($BRAND)"
echo "  Model        : $MODEL [$DEVICE]"
echo "  Chipset/HW   : $HARDWARE / $PLATFORM ($ABI)"
echo "  Android OS   : Android $ANDROID (API $SDK) - $DISPLAY_ID"
echo "  Display      : $WM_SIZE @ ${WM_DENSITY} dpi"
echo "  Memory       : ${MEM_AVAIL_MB} MB available / ${MEM_TOTAL_MB} MB reported total"
echo "  Default Home : $DEFAULT_HOME"
echo "  All Homes    : $HOME_PKGS"

if [[ "$SDK" -lt 26 ]]; then
  echo "Error: Android API $SDK is below minimum API 26 (Android 8.0)."
  exit 1
fi

read_kv() {
  local file="$1" key="$2"
  grep -E "^${key}=" "$file" | head -n1 | cut -d= -f2- | tr -d '\r' || true
}

HAY_MFR="$(echo "$MFR $BRAND $MODEL $DEVICE" | tr '[:upper:]' '[:lower:]')"
HAY_HW="$(echo "$HARDWARE $PLATFORM $DEVICE" | tr '[:upper:]' '[:lower:]')"
HAY_HOME="$(echo "$HOME_PKGS" | tr '[:upper:]' '[:lower:]')"

SELECTED_FILE=""
if [[ -n "$PROFILE_OVERRIDE" ]]; then
  SELECTED_FILE="$REPO_ROOT/profiles/${PROFILE_OVERRIDE}.conf"
  [[ -f "$SELECTED_FILE" ]] || { echo "Error: Profile not found: $SELECTED_FILE"; exit 1; }
else
  BEST_SCORE=0
  for pf in "$REPO_ROOT"/profiles/*.conf; do
    pid="$(read_kv "$pf" PROFILE_ID)"
    [[ "$pid" == "generic-safe" ]] && continue
    score=0
    IFS=',' read -ra m_toks <<< "$(read_kv "$pf" MATCH_MANUFACTURERS)"
    for t in "${m_toks[@]}"; do
      t_low="$(echo "$t" | tr '[:upper:]' '[:lower:]' | xargs)"
      [[ -n "$t_low" && "$HAY_MFR" == *"$t_low"* ]] && score=$((score + 4))
    done
    IFS=',' read -ra h_toks <<< "$(read_kv "$pf" MATCH_HARDWARE)"
    for t in "${h_toks[@]}"; do
      t_low="$(echo "$t" | tr '[:upper:]' '[:lower:]' | xargs)"
      [[ -n "$t_low" && "$HAY_HW" == *"$t_low"* ]] && score=$((score + 5))
    done
    IFS=',' read -ra l_toks <<< "$(read_kv "$pf" MATCH_LAUNCHERS)"
    for t in "${l_toks[@]}"; do
      t_low="$(echo "$t" | tr '[:upper:]' '[:lower:]' | xargs)"
      [[ -n "$t_low" && "$HAY_HOME" == *"$t_low"* ]] && score=$((score + 3))
    done
    if [[ "$score" -gt "$BEST_SCORE" ]]; then
      BEST_SCORE="$score"
      SELECTED_FILE="$pf"
    fi
  done
  [[ -n "$SELECTED_FILE" ]] || SELECTED_FILE="$REPO_ROOT/profiles/generic-safe.conf"
fi

PROFILE_ID="$(read_kv "$SELECTED_FILE" PROFILE_ID)"
PROFILE_NAME="$(read_kv "$SELECTED_FILE" PROFILE_NAME)"
ANIM_SCALE="$(read_kv "$SELECTED_FILE" ANIMATION_SCALE)"
[[ -n "$ANIM_SCALE" ]] || ANIM_SCALE="0.5"
PROTECT_CSV=",$(read_kv "$SELECTED_FILE" PROTECT_PACKAGES),"

echo ""
echo "  Matched Profile : $PROFILE_NAME ($PROFILE_ID)"

# Strictly restrict bloat disabling to SYSTEM packages (-s) so 100% of user-installed apps stay untouched!
SYS_ENABLED_PKGS="$(adb_s shell pm list packages -s -e | tr -d '\r' | sed 's/^package://')"
USER_PKGS="$(adb_s shell pm list packages -3 | tr -d '\r' | sed 's/^package://')"
USER_PKG_COUNT="$(printf '%s\n' "$USER_PKGS" | grep -c '[^[:space:]]' || true)"
ENABLED_PKGS="$(adb_s shell pm list packages -e | tr -d '\r' | sed 's/^package://')"
TO_DISABLE=()
if [[ "$SKIP_DEBLOAT" -eq 0 ]]; then
  IFS=',' read -ra cand_disable <<< "$(read_kv "$SELECTED_FILE" DISABLE_PACKAGES)"
  for pkg in "${cand_disable[@]}"; do
    pkg="$(echo "$pkg" | xargs)"
    [[ -z "$pkg" ]] && continue
    [[ "$PROTECT_CSV" == *",$pkg,"* ]] && continue
    if grep -qx "$pkg" <<< "$SYS_ENABLED_PKGS" && ! grep -qx "$pkg" <<< "$USER_PKGS"; then
      TO_DISABLE+=("$pkg")
    fi
  done
fi

TO_RESTRICT=()
IFS=',' read -ra cand_bg <<< "$(read_kv "$SELECTED_FILE" RESTRICT_BG_PACKAGES)"
for pkg in "${cand_bg[@]}"; do
  pkg="$(echo "$pkg" | xargs)"
  [[ -z "$pkg" ]] && continue
  if grep -qx "$pkg" <<< "$ENABLED_PKGS"; then
    TO_RESTRICT+=("$pkg")
  fi
done

echo "  User apps preserved (untouched) : $USER_PKG_COUNT"
echo "  System packages to disable      : ${#TO_DISABLE[@]}"
for p in "${TO_DISABLE[@]}"; do echo "    - $p"; done
echo "  Background restrictions    : ${#TO_RESTRICT[@]}"
for p in "${TO_RESTRICT[@]}"; do echo "    - $p"; done
echo "  UI animation scale         : ${ANIM_SCALE}x"

MN_APK="$REPO_ROOT/MN-TV-universal.apk"
[[ -f "$MN_APK" ]] || MN_APK="$REPO_ROOT/dist/MN-TV-universal.apk"
[[ -f "$MN_APK" ]] || MN_APK="$REPO_ROOT/launchers/mn-tv/app/build/outputs/apk/release/app-release.apk"

if [[ "$DRY_RUN" -eq 1 ]]; then
  echo ""
  echo "Dry run complete — no changes made."
  exit 0
fi

SAFE_MODEL="$(echo "$MODEL" | tr -cd 'A-Za-z0-9._-')"
STAMP="$(date +%Y%m%d-%H%M%S)"
BACKUP_DIR="$REPO_ROOT/backups/${SAFE_MODEL}_${STAMP}"
mkdir -p "$BACKUP_DIR"

ORIG_WIN="$(adb_s shell settings get global window_animation_scale | tr -d '\r')"
ORIG_TR="$(adb_s shell settings get global transition_animation_scale | tr -d '\r')"
ORIG_ANIM="$(adb_s shell settings get global animator_duration_scale | tr -d '\r')"
ORIG_A11Y="$(adb_s shell settings get secure enabled_accessibility_services | tr -d '\r')"
ORIG_A11Y_ON="$(adb_s shell settings get secure accessibility_enabled | tr -d '\r')"
ORIG_STAY_ON="$(adb_s shell settings get global stay_on_while_plugged_in | tr -d '\r')"
ORIG_CEC_WAKE="$(adb_s shell settings get global hdmi_control_auto_wakeup_enabled | tr -d '\r')"
[[ "$ORIG_WIN" == "null" || -z "$ORIG_WIN" ]] && ORIG_WIN="1.0"
[[ "$ORIG_TR" == "null" || -z "$ORIG_TR" ]] && ORIG_TR="1.0"
[[ "$ORIG_ANIM" == "null" || -z "$ORIG_ANIM" ]] && ORIG_ANIM="1.0"
[[ "$ORIG_A11Y" == "null" ]] && ORIG_A11Y=""
[[ "$ORIG_A11Y_ON" == "null" || -z "$ORIG_A11Y_ON" ]] && ORIG_A11Y_ON="0"
[[ "$ORIG_STAY_ON" == "null" || -z "$ORIG_STAY_ON" ]] && ORIG_STAY_ON="0"
[[ "$ORIG_CEC_WAKE" == "null" || -z "$ORIG_CEC_WAKE" ]] && ORIG_CEC_WAKE="0"

printf '%s\n' "$ENABLED_PKGS" > "$BACKUP_DIR/enabled_packages.txt"
RESTORE_SH="$BACKUP_DIR/restore_${SAFE_MODEL}.sh"
{
  echo "#!/usr/bin/env bash"
  echo "set -euo pipefail"
  echo "TARGET=\"\${1:-$SERIAL}\""
  echo "adb connect \"\$TARGET\" || true"
  for p in "${TO_DISABLE[@]}"; do echo "adb -s \"\$TARGET\" shell pm enable --user 0 $p || true"; done
  for p in "${TO_RESTRICT[@]}"; do echo "adb -s \"\$TARGET\" shell cmd appops set $p RUN_IN_BACKGROUND allow || true"; done
  echo "adb -s \"\$TARGET\" shell settings put global window_animation_scale $ORIG_WIN"
  echo "adb -s \"\$TARGET\" shell settings put global transition_animation_scale $ORIG_TR"
  echo "adb -s \"\$TARGET\" shell settings put global animator_duration_scale $ORIG_ANIM"
  echo "adb -s \"\$TARGET\" shell settings put secure enabled_accessibility_services '$ORIG_A11Y'"
  echo "adb -s \"\$TARGET\" shell settings put secure accessibility_enabled $ORIG_A11Y_ON"
  echo "adb -s \"\$TARGET\" shell settings put global stay_on_while_plugged_in $ORIG_STAY_ON"
  echo "adb -s \"\$TARGET\" shell settings put global hdmi_control_auto_wakeup_enabled $ORIG_CEC_WAKE"
  echo "adb -s \"\$TARGET\" shell cmd package set-home-activity '$DEFAULT_HOME' || true"
  echo "echo 'Restore complete.'"
} > "$RESTORE_SH"
chmod +x "$RESTORE_SH"
echo "  Saved restore script: $RESTORE_SH"

if [[ "$AUTO_YES" -eq 0 ]]; then
  read -r -p "Apply profile '$PROFILE_ID' to $MODEL ($SERIAL)? [y/N] " REPLY
  [[ "$REPLY" =~ ^[Yy]$ ]] || { echo "Cancelled."; exit 0; }
fi

for pkg in "${TO_DISABLE[@]}"; do
  adb_s shell pm disable-user --user 0 "$pkg"
done
for pkg in "${TO_RESTRICT[@]}"; do
  adb_s shell cmd appops set "$pkg" RUN_IN_BACKGROUND ignore
done
adb_s shell settings put global window_animation_scale "$ANIM_SCALE"
adb_s shell settings put global transition_animation_scale "$ANIM_SCALE"
adb_s shell settings put global animator_duration_scale "$ANIM_SCALE"
# Ensure device stays completely OFF when user presses Power button on remote (never auto-wake!)
adb_s shell settings put global stay_on_while_plugged_in 0
adb_s shell settings put global hdmi_control_auto_wakeup_enabled 0
adb_s shell pm trim-caches 512M || true

if [[ -f "$MN_APK" ]]; then
  adb_s install -r "$MN_APK"
  adb_s shell cmd package compile -m speed-profile -f com.boxhome.launcher || true
  adb_s shell dumpsys deviceidle whitelist +com.boxhome.launcher || true
  adb_s shell cmd package set-home-activity com.boxhome.launcher/.MainActivity || true
  adb_s shell settings put secure enabled_accessibility_services ""
  adb_s shell settings put secure accessibility_enabled 0
  sleep 1
  adb_s shell settings put secure enabled_accessibility_services com.boxhome.launcher/com.boxhome.launcher.BoxHomeService
  adb_s shell settings put secure accessibility_enabled 1
  adb_s shell cmd notification allow_listener com.boxhome.launcher/com.boxhome.launcher.MediaTrackerService || true
else
  echo "Note: MN TV APK not built yet. Run ./scripts/build_all.sh first."
fi

adb_s shell sync
[[ -f "$MN_APK" ]] && adb_s shell am start -n com.boxhome.launcher/.MainActivity || true
echo "Done! Restore script saved at: $RESTORE_SH"
