#!/usr/bin/env bash
# 在 JDK 21 和受限内存下运行 Flutter 或 Gradle，并在退出时清理 Gradle daemon。
# 用法:
#   bash apps/android/scripts/run-android.sh flutter analyze
#   bash apps/android/scripts/run-android.sh gradle :app:testDebugUnitTest -Ptarget-platform=android-x64
#   bash apps/android/scripts/run-android.sh check
set -euo pipefail

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
APP_DIR="$(cd -- "$SCRIPT_DIR/.." && pwd)"
ANDROID_DIR="$APP_DIR/android"
GRADLE_WORKERS="${ANDROID_GRADLE_WORKERS:-2}"
GRADLE_JVMARGS="${ANDROID_GRADLE_JVMARGS:--Xmx2g -XX:MaxMetaspaceSize=1g -XX:ReservedCodeCacheSize=256m}"

die() {
  echo "[android] $*" >&2
  exit 1
}

if [ -n "${ANDROID_JAVA_HOME:-}" ]; then
  JAVA_HOME="$ANDROID_JAVA_HOME"
elif [ -x "$HOME/.local/jdk21/bin/java" ]; then
  JAVA_HOME="$HOME/.local/jdk21"
elif [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then
  :
else
  die "未找到 JDK 21，请设置 ANDROID_JAVA_HOME"
fi

[ -x "$JAVA_HOME/bin/java" ] || die "JAVA_HOME 无效: $JAVA_HOME"
JAVA_MAJOR="$("$JAVA_HOME/bin/java" -version 2>&1 | awk -F'"' '/version/ { print $2; exit }' | cut -d. -f1)"
[ "$JAVA_MAJOR" = "21" ] || die "Android 构建需要 JDK 21，当前: $JAVA_HOME"

if [ -n "${ANDROID_SDK_ROOT:-}" ]; then
  SDK="$ANDROID_SDK_ROOT"
elif [ -n "${ANDROID_HOME:-}" ]; then
  SDK="$ANDROID_HOME"
else
  SDK="$HOME/Android/Sdk"
fi
[ -d "$SDK" ] || die "未找到 Android SDK，请设置 ANDROID_SDK_ROOT"

if [ -n "${FLUTTER_BIN:-}" ]; then
  FLUTTER="$FLUTTER_BIN"
elif command -v flutter >/dev/null 2>&1; then
  FLUTTER="$(command -v flutter)"
elif [ -x "$HOME/flutter/bin/flutter" ]; then
  FLUTTER="$HOME/flutter/bin/flutter"
else
  die "未找到 Flutter，请设置 FLUTTER_BIN"
fi
[ -x "$FLUTTER" ] || die "FLUTTER_BIN 无效: $FLUTTER"

export JAVA_HOME
export ANDROID_SDK_ROOT="$SDK"
export ANDROID_HOME="$SDK"
export FLUTTER_BIN="$FLUTTER"
export GRADLE_OPTS="${GRADLE_OPTS:+$GRADLE_OPTS }-Dorg.gradle.daemon=false -Dorg.gradle.workers.max=$GRADLE_WORKERS"
export PATH="$JAVA_HOME/bin:$SDK/platform-tools:$SDK/emulator:$PATH"

daemon_running() {
  pgrep -f '[j]ava.*org[.]gradle[.]launcher[.]daemon[.]bootstrap[.]GradleDaemon|[j]ava.*org[.]jetbrains[.]kotlin[.]daemon[.]KotlinCompileDaemon' >/dev/null 2>&1
}

LOCK_FILE="${TMPDIR:-/tmp}/xjicloud-android-${UID}.lock"
exec 9>"$LOCK_FILE"
if ! flock -n 9; then
  die "已有 Android 构建正在运行；请等待完成，避免并发放大内存占用"
fi
if daemon_running; then
  die "检测到已有 Gradle/Kotlin daemon；请先等待其退出或执行 apps/android/android/gradlew --stop"
fi

cleanup() {
  local status=$?
  local _
  trap - EXIT
  if [ -x "$ANDROID_DIR/gradlew" ]; then
    (cd "$ANDROID_DIR" && ./gradlew --stop >/dev/null 2>&1) || true
  fi
  for _ in $(seq 1 20); do
    daemon_running || return "$status"
    sleep 0.25
  done
  echo "[android] 警告：仍有 Gradle/Kotlin daemon 未退出，请检查内存占用" >&2
  return "$status"
}
trap cleanup EXIT

COMMAND="${1:-}"
[ "$#" -gt 0 ] && shift
case "$COMMAND" in
  check)
    echo "[android] JDK 21: $JAVA_HOME"
    echo "[android] Flutter: $FLUTTER_BIN"
    echo "[android] Android SDK: $ANDROID_SDK_ROOT"
    ;;
  flutter)
    cd "$APP_DIR"
    "$FLUTTER_BIN" "$@"
    ;;
  gradle)
    cd "$ANDROID_DIR"
    ./gradlew --no-daemon --max-workers="$GRADLE_WORKERS" \
      "-Dorg.gradle.jvmargs=$GRADLE_JVMARGS" "$@"
    ;;
  *)
    die "第一个参数必须是 flutter 或 gradle"
    ;;
esac
