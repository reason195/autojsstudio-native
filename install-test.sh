#!/usr/bin/env bash
# AutoJs6 Mobile Studio — macOS/Linux 安装与启动取证脚本
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
APK="${1:-$SCRIPT_DIR/autojsstudio-native-debug.apk}"
ADB="${ADB:-adb}"
PACKAGE="autojs6.mobile.studio"

if [ ! -f "$APK" ]; then
  echo "找不到 APK：$APK" >&2
  exit 1
fi
if ! command -v "$ADB" >/dev/null 2>&1; then
  echo "找不到 adb。请安装 Android SDK Platform-Tools 并加入 PATH。" >&2
  exit 1
fi

SERIAL="$("$ADB" devices | awk 'NR>1 && $2=="device" {print $1; exit}')"
if [ -z "$SERIAL" ]; then
  "$ADB" devices -l
  echo "没有已授权的 Android 设备。请连接 USB、开启 USB 调试并允许授权。" >&2
  exit 1
fi

OUT="$SCRIPT_DIR/install-test-artifacts/$(date +%Y%m%d-%H%M%S)"
mkdir -p "$OUT"
ADB_ARGS=(-s "$SERIAL")

echo "设备：$SERIAL"
echo "安装 APK…"
"$ADB" "${ADB_ARGS[@]}" install -r -d "$APK"

SDK="$("$ADB" "${ADB_ARGS[@]}" shell getprop ro.build.version.sdk | tr -d '\r')"
if [ "$SDK" -ge 33 ] 2>/dev/null; then
  "$ADB" "${ADB_ARGS[@]}" shell pm grant "$PACKAGE" android.permission.POST_NOTIFICATIONS || true
fi

"$ADB" "${ADB_ARGS[@]}" logcat -c
"$ADB" "${ADB_ARGS[@]}" shell am force-stop "$PACKAGE"
"$ADB" "${ADB_ARGS[@]}" shell am start -W -n "$PACKAGE/.MainActivity" | tee "$OUT/launch.txt"
sleep 4

"$ADB" "${ADB_ARGS[@]}" shell screencap -p /sdcard/autojsstudio-launch.png
"$ADB" "${ADB_ARGS[@]}" pull /sdcard/autojsstudio-launch.png "$OUT/launch.png" >/dev/null
"$ADB" "${ADB_ARGS[@]}" shell rm /sdcard/autojsstudio-launch.png

"$ADB" "${ADB_ARGS[@]}" shell 'getprop ro.product.manufacturer; getprop ro.product.model; getprop ro.build.version.release; getprop ro.build.version.sdk' > "$OUT/device.txt"
"$ADB" "${ADB_ARGS[@]}" shell dumpsys package "$PACKAGE" > "$OUT/package.txt"
"$ADB" "${ADB_ARGS[@]}" logcat -d -v time > "$OUT/logcat.txt"
grep -E "FATAL EXCEPTION|AndroidRuntime.*$PACKAGE|Process: $PACKAGE" "$OUT/logcat.txt" > "$OUT/crash-check.txt" || true

if [ -s "$OUT/crash-check.txt" ]; then
  echo "检测到可能的崩溃日志：$OUT/crash-check.txt"
else
  echo "未发现 FATAL EXCEPTION。"
fi

echo "取证输出：$OUT"
echo "请按 INSTALL_TEST.md 继续验收。"
