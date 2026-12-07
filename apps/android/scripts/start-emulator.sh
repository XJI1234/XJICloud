#!/usr/bin/env bash
# Starts the WSL Android emulator, validates the toolchain/APK, installs the app,
# and prepares the device for manual testing. Use --help for supported modes.
# Flutter builds use run-android.sh for JDK 21 and constrained Gradle memory.
set -euo pipefail

REPO_ROOT="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../../.." && pwd)"
APP_DIR="$REPO_ROOT/apps/android"
ANDROID_RUNNER="$APP_DIR/scripts/run-android.sh"
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Android/Sdk}}"
AVD="${AVD_NAME:-XJICloud_API35}"
SERIAL="${ANDROID_SERIAL:-emulator-5554}"
PORT="${EMULATOR_PORT:-5554}"
API_BASE_URL="${API_BASE_URL:-http://127.0.0.1:8080}"
APK="${APK_PATH:-$APP_DIR/build/app/outputs/flutter-apk/app-debug.apk}"
FLUTTER_BIN="${FLUTTER_BIN:-$HOME/flutter/bin/flutter}"
JAVA_BIN="${JAVA_BIN:-$HOME/.local/jdk21/bin/java}"
ADB="$SDK/platform-tools/adb"
EMULATOR="$SDK/emulator/emulator"
LOG_ROOT="${EMULATOR_LOG_ROOT:-/tmp/xjicloud-emulator}"
PID_FILE="/tmp/xjicloud-emulator-${SERIAL}.pid"
MIRROR_PID_FILE="/tmp/xjicloud-scrcpy-${SERIAL}.pid"
EXPECTED_FLUTTER="${EXPECTED_FLUTTER:-3.47.7}"
EXPECTED_JAVA_MAJOR="${EXPECTED_JAVA_MAJOR:-21}"
EXPECTED_AVD_API="${EXPECTED_AVD_API:-35}"
EXPECTED_AVD_ABI="${EXPECTED_AVD_ABI:-x86_64}"
EXPECTED_EMULATOR_PREFIX="${EXPECTED_EMULATOR_PREFIX:-37.2.13}"
ALLOW_VERSION_MISMATCH="${ALLOW_VERSION_MISMATCH:-0}"
HEADLESS="${HEADLESS:-1}"
MIRROR="${MIRROR:-scrcpy}"
if [[ -z "${SCRCPY_BIN:-}" ]]; then
  if [[ -x /snap/bin/scrcpy ]]; then
    SCRCPY_BIN=/snap/bin/scrcpy
  else
    SCRCPY_BIN="$(command -v scrcpy || true)"
  fi
fi
GPU_MODE="${GPU_MODE:-software}"
EMULATOR_MEMORY_MB="${EMULATOR_MEMORY_MB:-1536}"
EMULATOR_CORES="${EMULATOR_CORES:-2}"
EMULATOR_SKIN="${EMULATOR_SKIN:-720x1600}"
EMULATOR_DENSITY="${EMULATOR_DENSITY:-320}"
MIN_AVAILABLE_MB="${MIN_AVAILABLE_MB:-3000}"
BOOT_TIMEOUT_SEC="${BOOT_TIMEOUT_SEC:-240}"
BUILD_APK="${BUILD_APK:-auto}"
RESET_APP_DATA="${RESET_APP_DATA:-0}"
FORCE="${FORCE:-0}"
ACTION=start
EMU_PID=""
LOG_DIR=""

export ANDROID_HOME="$SDK"
export ANDROID_SDK_ROOT="$SDK"
export PATH="$HOME/flutter/bin:$(dirname -- "$JAVA_BIN"):$SDK/platform-tools:$SDK/emulator:$PATH"

# Prints a user-facing error and exits.
die() {
  echo "[error] $*" >&2
  exit 1
}

# Prints usage for the supported actions and switches.
usage() {
  cat <<'USAGE'
Usage:
  bash apps/android/scripts/start-emulator.sh [start] [--fresh]
  bash apps/android/scripts/start-emulator.sh --check
  bash apps/android/scripts/start-emulator.sh --stop

Environment:
  MIRROR=scrcpy|none      Show a lightweight scrcpy window (default: scrcpy)
  HEADLESS=1|0            Emulator window mode (default: 1, use scrcpy for UI)
  BUILD_APK=1|0|auto      Build the x64 product APK before cold start (default: auto)
  EMULATOR_MEMORY_MB=1536 Guest RAM (default: 1536)
  EMULATOR_SKIN=720x1600  Low-memory display size (default: 720x1600)
  RESET_APP_DATA=1        Clear app data after install
  API_BASE_URL=<url>      Build URL (default: http://127.0.0.1:8080)
  ALLOW_VERSION_MISMATCH=1  Warn instead of failing on version drift
  FORCE=1                 Remove stale AVD locks when no emulator process exists
USAGE
}

for arg in "$@"; do
  case "$arg" in
    start) ACTION=start ;;
    --check) ACTION=check ;;
    --stop) ACTION=stop ;;
    --fresh) RESET_APP_DATA=1 ;;
    --headless) HEADLESS=1 ;;
    --no-mirror) MIRROR=none ;;
    --emulator-window) HEADLESS=0; MIRROR=none ;;
    --help|-h) usage; exit 0 ;;
    *) usage >&2; die "unknown argument: $arg" ;;
  esac
done

# Checks whether the configured emulator serial is available.
adb_online() {
  "$ADB" -s "$SERIAL" get-state 2>/dev/null | grep -qx 'device'
}

# Stops the emulator process started by this script, if it is still alive.
stop_owned_emulator() {
  if [[ -f "$MIRROR_PID_FILE" ]]; then
    local mirror_pid
    mirror_pid="$(cat "$MIRROR_PID_FILE" 2>/dev/null || true)"
    if [[ "$mirror_pid" =~ ^[0-9]+$ ]]; then
      kill -TERM "$mirror_pid" 2>/dev/null || true
    fi
    rm -f "$MIRROR_PID_FILE"
  fi
  if [[ -f "$PID_FILE" ]]; then
    local pid
    pid="$(cat "$PID_FILE" 2>/dev/null || true)"
    if [[ "$pid" =~ ^[0-9]+$ ]] && kill -0 "$pid" 2>/dev/null; then
      kill -TERM -- "-$pid" 2>/dev/null || kill -TERM "$pid" 2>/dev/null || true
      for _ in $(seq 1 20); do
        kill -0 "$pid" 2>/dev/null || break
        sleep 1
      done
      kill -KILL -- "-$pid" 2>/dev/null || kill -KILL "$pid" 2>/dev/null || true
    fi
    rm -f "$PID_FILE"
  fi
  if adb_online; then
    "$ADB" -s "$SERIAL" emu kill >/dev/null 2>&1 || true
  fi
}

# Cleans up only an emulator started by this invocation after a failure.
cleanup_on_exit() {
  local status=$?
  if (( status != 0 )); then
    if [[ -f "$MIRROR_PID_FILE" ]]; then
      kill -TERM "$(cat "$MIRROR_PID_FILE" 2>/dev/null || true)" 2>/dev/null || true
      rm -f "$MIRROR_PID_FILE"
    fi
    if [[ -n "$EMU_PID" ]]; then
      kill -TERM -- "-$EMU_PID" 2>/dev/null || kill -TERM "$EMU_PID" 2>/dev/null || true
      rm -f "$PID_FILE"
    fi
  fi
}
trap cleanup_on_exit EXIT

# Verifies required executables before any device or build action.
require_tools() {
  [[ -x "$FLUTTER_BIN" ]] || die "Flutter not found: $FLUTTER_BIN"
  [[ -x "$JAVA_BIN" ]] || die "JDK 21 not found: $JAVA_BIN"
  [[ -x "$ADB" ]] || die "ADB not found: $ADB"
  [[ -x "$EMULATOR" ]] || die "Android emulator not found: $EMULATOR"
  [[ -d "$HOME/.android/avd/$AVD.avd" ]] || die "AVD not found: $AVD"
}

# Prints versions and rejects drift from the documented Android baseline.
check_versions() {
  local flutter_version java_major emulator_version errors=()
  flutter_version="$("$FLUTTER_BIN" --version | awk 'NR == 1 { print $2 }')"
  java_major="$("$JAVA_BIN" -version 2>&1 | awk -F '"' 'NR == 1 { split($2, v, "."); print v[1] }')"
  emulator_version="$("$EMULATOR" -version 2>&1 | awk 'NR == 1 { print $4 }')"
  echo "[versions] Flutter=$flutter_version Java=$java_major Emulator=$emulator_version"

  [[ "$flutter_version" == "$EXPECTED_FLUTTER" ]] || errors+=("Flutter expected $EXPECTED_FLUTTER")
  [[ "$java_major" == "$EXPECTED_JAVA_MAJOR" ]] || errors+=("Java expected $EXPECTED_JAVA_MAJOR")
  [[ "$emulator_version" == "$EXPECTED_EMULATOR_PREFIX"* ]] || errors+=("Emulator expected $EXPECTED_EMULATOR_PREFIX.x")

  if (( ${#errors[@]} > 0 )); then
    printf '[versions] %s\n' "${errors[@]}" >&2
    if [[ "$ALLOW_VERSION_MISMATCH" == "1" ]]; then
      echo "[versions] continuing because ALLOW_VERSION_MISMATCH=1" >&2
    else
      die "version mismatch; fix the toolchain or set ALLOW_VERSION_MISMATCH=1"
    fi
  fi
}

# Verifies the AVD ABI and API recorded in its configuration.
check_avd() {
  local avd_dir="$HOME/.android/avd/$AVD.avd" abi target
  abi="$(awk -F= '$1 == "abi.type" { print $2 }' "$avd_dir/config.ini")"
  target="$(awk -F= '$1 == "target" { print $2 }' "$avd_dir/config.ini")"
  [[ "$abi" == "$EXPECTED_AVD_ABI" ]] || die "AVD ABI is '$abi', expected '$EXPECTED_AVD_ABI'"
  [[ "$target" == "android-$EXPECTED_AVD_API" ]] || die "AVD target is '$target', expected 'android-$EXPECTED_AVD_API'"
  echo "[avd] $AVD API=$EXPECTED_AVD_API ABI=$EXPECTED_AVD_ABI"
}

# Ensures the host has enough memory for the emulator and local services.
check_memory() {
  local available_mb
  available_mb="$(awk '/MemAvailable/ { print int($2 / 1024) }' /proc/meminfo)"
  echo "[memory] available=${available_mb}MiB required=${MIN_AVAILABLE_MB}MiB"
  (( available_mb >= MIN_AVAILABLE_MB )) || die "not enough available memory; stop Gradle/other apps or lower MIN_AVAILABLE_MB"
}

# Builds the current product entry point for the x86_64 emulator.
build_app() {
  echo "[build] building x64 debug APK with API_BASE_URL=$API_BASE_URL"
  (
    cd "$APP_DIR"
    if [[ -x "$ANDROID_RUNNER" ]]; then
      "$ANDROID_RUNNER" flutter pub get --enforce-lockfile
      "$ANDROID_RUNNER" flutter build apk --debug --target-platform android-x64 \
        --dart-define="API_BASE_URL=$API_BASE_URL"
    else
      "$FLUTTER_BIN" pub get --enforce-lockfile
      "$FLUTTER_BIN" build apk --debug --target-platform android-x64 \
        --dart-define="API_BASE_URL=$API_BASE_URL"
    fi
  )
  "$APP_DIR/android/gradlew" --stop >/dev/null 2>&1 || true
}

# Validates package identity, minimum SDK and x86_64 native code in the APK.
check_apk() {
  local aapt2 badging min_sdk
  [[ -f "$APK" ]] || die "APK not found: $APK"
  aapt2="$(find "$SDK/build-tools" -mindepth 2 -maxdepth 2 -name aapt2 -type f 2>/dev/null | sort -V | tail -1)"
  [[ -x "$aapt2" ]] || die "aapt2 not found under $SDK/build-tools"
  badging="$("$aapt2" dump badging "$APK" 2>/dev/null)" || die "cannot read APK: $APK"
  grep -q "package: name='com.xjicloud.mobile'" <<<"$badging" || die "wrong APK package"
  grep -q "native-code:.*'x86_64'" <<<"$badging" || die "APK does not contain x86_64 native code; build with --target-platform android-x64"
  min_sdk="$(awk -F"'" '/^minSdkVersion:/ { print $2; exit }' <<<"$badging")"
  [[ "$min_sdk" =~ ^[0-9]+$ ]] && (( min_sdk <= EXPECTED_AVD_API )) || die "APK minSdk=$min_sdk is incompatible with API $EXPECTED_AVD_API"
  echo "[apk] package=com.xjicloud.mobile minSdk=$min_sdk abi=x86_64 sha256=$(sha256sum "$APK" | awk '{ print $1 }')"
}

# Verifies a graphical display is available for emulator or scrcpy UI.
check_display() {
  if [[ "$HEADLESS" != "1" || "$MIRROR" == "scrcpy" ]]; then
    [[ -n "${DISPLAY:-}${WAYLAND_DISPLAY:-}" ]] || die "no graphical display detected; use MIRROR=none or run from a WSLg desktop session"
  fi
  if [[ "$MIRROR" == "scrcpy" ]]; then
    [[ -x "$SCRCPY_BIN" ]] || die "scrcpy not found; install it or use MIRROR=none"
    local scrcpy_version scrcpy_major
    scrcpy_version="$("$SCRCPY_BIN" --version 2>/dev/null | awk 'NR == 1 { print $2 }')"
    scrcpy_major="${scrcpy_version%%.*}"
    [[ "$scrcpy_major" =~ ^[0-9]+$ ]] && (( scrcpy_major >= 2 )) \
      || die "scrcpy >= 2 is required for Android 15; found '${scrcpy_version:-unknown}' at $SCRCPY_BIN"
    echo "[mirror] scrcpy=$scrcpy_version"
  fi
}

# Removes stale locks only when the caller explicitly set FORCE=1.
prepare_avd_locks() {
  local avd_dir="$HOME/.android/avd/$AVD.avd"
  if pgrep -f "[e]mulator.*-avd[ =]$AVD" >/dev/null 2>&1; then
    die "AVD appears to be running but ADB is offline; run --stop or inspect the process"
  fi
  if find "$avd_dir" -maxdepth 1 -name '*.lock' -print -quit | grep -q .; then
    [[ "$FORCE" == "1" ]] || die "stale AVD locks exist; rerun with FORCE=1 after confirming no emulator process"
    find "$avd_dir" -maxdepth 1 -name '*.lock' -delete
  fi
}

# Creates a dedicated log directory for this invocation.
init_log_dir() {
  mkdir -p "$LOG_ROOT"
  LOG_DIR="$LOG_ROOT/$(date +%Y%m%d-%H%M%S)"
  mkdir -p "$LOG_DIR"
}

# Launches the emulator in a detached session and records its PID.
start_emulator() {
  local args=(
    -avd "$AVD" -port "$PORT" -no-snapshot -no-audio -no-boot-anim
    -gpu "$GPU_MODE" -cores "$EMULATOR_CORES" -memory "$EMULATOR_MEMORY_MB"
    -skin "$EMULATOR_SKIN" -dpi-device "$EMULATOR_DENSITY" -no-metrics
  )
  [[ "$HEADLESS" == "1" ]] && args+=(-no-window)
  echo "[emulator] starting $AVD serial=$SERIAL log=$LOG_DIR/emulator.log"
  setsid "$EMULATOR" "${args[@]}" >"$LOG_DIR/emulator.log" 2>&1 < /dev/null &
  EMU_PID=$!
  printf '%s\n' "$EMU_PID" >"$PID_FILE"
}

# Waits until Android finishes booting or reports why it failed.
wait_for_boot() {
  if ! timeout "$BOOT_TIMEOUT_SEC" "$ADB" -s "$SERIAL" wait-for-device; then
    tail -80 "$LOG_DIR/emulator.log" 2>/dev/null || true
    die "emulator did not connect within ${BOOT_TIMEOUT_SEC}s"
  fi
  for _ in $(seq 1 "$BOOT_TIMEOUT_SEC"); do
    kill -0 "$EMU_PID" 2>/dev/null || die "emulator process exited during boot"
    [[ "$("$ADB" -s "$SERIAL" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == "1" ]] && return 0
    sleep 1
  done
  tail -80 "$LOG_DIR/emulator.log" 2>/dev/null || true
  die "Android boot did not complete within ${BOOT_TIMEOUT_SEC}s"
}

# Verifies the booted emulator matches the requested API and ABI.
check_booted_device() {
  local api abi
  api="$("$ADB" -s "$SERIAL" shell getprop ro.build.version.sdk | tr -d '\r')"
  abi="$("$ADB" -s "$SERIAL" shell getprop ro.product.cpu.abi | tr -d '\r')"
  [[ "$api" == "$EXPECTED_AVD_API" ]] || die "booted API is $api, expected $EXPECTED_AVD_API"
  [[ "$abi" == "$EXPECTED_AVD_ABI" ]] || die "booted ABI is $abi, expected $EXPECTED_AVD_ABI"
  echo "[device] API=$api ABI=$abi"
}

# Makes the device interactive and routes loopback API traffic to the host.
prepare_device() {
  "$ADB" -s "$SERIAL" shell input keyevent 224 >/dev/null 2>&1 || true
  "$ADB" -s "$SERIAL" shell wm dismiss-keyguard >/dev/null 2>&1 || true
  "$ADB" -s "$SERIAL" shell svc power stayon true >/dev/null
  "$ADB" -s "$SERIAL" reverse tcp:8080 tcp:8080 >/dev/null
  "$ADB" -s "$SERIAL" reverse --list | grep -q 'tcp:8080 tcp:8080' || die "adb reverse for port 8080 failed"
  echo "[device] adb reverse tcp:8080 -> host ready"
}

# Installs the validated APK and optionally clears previous app state.
install_app() {
  if [[ "$RESET_APP_DATA" == "1" ]]; then
    "$ADB" -s "$SERIAL" shell pm clear com.xjicloud.mobile >/dev/null 2>&1 || true
    echo "[app] cleared existing app data"
  fi
  "$ADB" -s "$SERIAL" install -r "$APK"
}

# Starts the lightweight screen mirror used for manual interaction.
launch_mirror() {
  [[ "$MIRROR" == "scrcpy" ]] || return 0
  setsid "$SCRCPY_BIN" --serial "$SERIAL" --stay-awake --no-audio \
    --max-size=720 --max-fps=30 --video-bit-rate=2M \
    --window-title "XJICloud $SERIAL" >"$LOG_DIR/scrcpy.log" 2>&1 < /dev/null &
  local mirror_pid=$!
  printf '%s
' "$mirror_pid" >"$MIRROR_PID_FILE"
  sleep 3
  kill -0 "$mirror_pid" 2>/dev/null || die "scrcpy exited; see $LOG_DIR/scrcpy.log"
  echo "[mirror] scrcpy window opened"
}

# Launches the app and waits until its activity is resumed.
launch_app() {
  "$ADB" -s "$SERIAL" shell monkey -p com.xjicloud.mobile -c android.intent.category.LAUNCHER 1 >/dev/null
  for _ in $(seq 1 60); do
    if "$ADB" -s "$SERIAL" shell dumpsys activity activities 2>/dev/null | grep -q 'com.xjicloud.mobile'; then
      echo "[app] opened on $SERIAL"
      return 0
    fi
    sleep 1
  done
  die "app did not reach the resumed activity"
}

# Runs deterministic checks without building or starting an emulator.
run_check() {
  require_tools
  check_versions
  check_avd
  check_apk
  check_memory
  check_display
  echo "[check] ready"
}

# Runs the full start sequence in the order that avoids build/emulator memory contention.
run_start() {
  require_tools
  check_versions
  check_avd
  check_display
  init_log_dir

  local target_online=0
  adb_online && target_online=1
  if (( target_online == 1 )); then
    echo "[emulator] reusing $SERIAL"
    [[ "$BUILD_APK" == "1" ]] && die "stop the running emulator before forcing a rebuild"
  else
    if [[ "$BUILD_APK" != "0" ]]; then
      build_app
    fi
  fi

  check_apk
  if (( target_online == 0 )); then
    check_memory
    prepare_avd_locks
    start_emulator
    wait_for_boot
    check_booted_device
  fi
  prepare_device
  install_app
  launch_app
  launch_mirror
  echo "[done] emulator is ready for manual testing"
}

case "$ACTION" in
  start) run_start ;;
  check) BUILD_APK=0 run_check ;;
  stop) stop_owned_emulator; echo "[emulator] stopped" ;;
esac
