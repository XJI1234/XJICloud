#!/usr/bin/env bash
# 启动 WSL 下的 Android 模拟器，安装 x64 debug APK 并打开 App。
# 不启动后端；真云测试前先运行 .tools/local-deployment/start.sh。
# 用法: bash apps/android/scripts/start-emulator.sh
set -euo pipefail

REPO_ROOT="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../../.." && pwd)"
SDK="${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}"
AVD="${AVD_NAME:-XJICloud_API35}"
APK="${APK_PATH:-$REPO_ROOT/apps/android/build/app/outputs/flutter-apk/app-debug.apk}"
LOG="${EMULATOR_LOG:-/tmp/xjicloud-emulator.log}"
API_BASE_URL="${API_BASE_URL:-http://10.0.2.2:8080}"
FLUTTER="${FLUTTER_BIN:-$(command -v flutter || true)}"

if [ -z "$FLUTTER" ] && [ -x "$HOME/flutter/bin/flutter" ]; then
  FLUTTER="$HOME/flutter/bin/flutter"
fi
if [ -z "$FLUTTER" ]; then
  echo "[app] 未找到 Flutter，请设置 FLUTTER_BIN" >&2
  exit 1
fi

export ANDROID_SDK_ROOT="$SDK"
export PATH="$SDK/platform-tools:$SDK/emulator:$PATH"

device_online() {
  adb devices | awk 'NR > 1 && $2 == "device" { found = 1 } END { exit !found }'
}

if device_online; then
  echo "[emulator] 已有设备在线，复用"
else
  if [ ! -r /dev/kvm ] || [ ! -w /dev/kvm ]; then
    echo "[emulator] /dev/kvm 不可读写，尝试 chmod 666"
    sudo -n chmod 666 /dev/kvm
  fi
  rm -f "$HOME/.android/avd/$AVD.avd/"*.lock
  echo "[emulator] 启动 $AVD，日志: $LOG"
  setsid "$SDK/emulator/emulator" -avd "$AVD" -no-snapshot -no-audio \
    -no-boot-anim -gpu swiftshader_indirect >"$LOG" 2>&1 < /dev/null &
fi

timeout 180 adb wait-for-device
for _ in $(seq 1 90); do
  if [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; then
    break
  fi
  sleep 2
done
if [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" != "1" ]; then
  echo "[emulator] 启动超时，请查看 $LOG" >&2
  exit 1
fi
echo "[emulator] 已启动"

echo "[app] 构建 x64 debug APK，API_BASE_URL=$API_BASE_URL"
(cd "$REPO_ROOT/apps/android" && "$FLUTTER" build apk --debug --target-platform android-x64 \
  --dart-define=API_BASE_URL="$API_BASE_URL")

adb install -r "$APK"
adb shell monkey -p com.xjicloud.mobile -c android.intent.category.LAUNCHER 1 >/dev/null
echo "[app] 已安装并打开"
echo "[next] 启动后端: cd $REPO_ROOT && bash .tools/local-deployment/start.sh"
