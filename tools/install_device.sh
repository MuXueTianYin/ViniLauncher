#!/usr/bin/env bash
set -euo pipefail

# 车机（或模拟器）安装辅助脚本。
# 用法:
#   tools/install_device.sh [--serial <adb序列号>] [--set-home] [apk路径]
# 默认 APK: app/build/outputs/apk/system/viniLauncher.apk（system 包，真机需提前用平台密钥构建）
# --set-home 会把本应用设为默认桌面（cmd package set-home-activity），属于系统状态修改，默认不执行。

ADB_BIN="${ADB:-adb}"
SERIAL=""
SET_HOME=0
APK="app/build/outputs/apk/system/viniLauncher.apk"

usage() {
  sed -n '4,8p' "$0" | sed 's/^# \{0,1\}//'
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --serial)
      [[ $# -ge 2 ]] || { echo "--serial 需要参数" >&2; exit 2; }
      SERIAL="$2"
      shift 2
      ;;
    --set-home)
      SET_HOME=1
      shift
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    -*)
      echo "未知参数: $1" >&2
      usage >&2
      exit 2
      ;;
    *)
      APK="$1"
      shift
      ;;
  esac
done

if [[ ! -f "$APK" ]]; then
  echo "APK 不存在: $APK" >&2
  echo "先执行: ./gradlew :app:assembleSystem -PplatformKeyDir=<密钥目录>" >&2
  exit 1
fi

ADB=("$ADB_BIN")
if [[ -n "$SERIAL" ]]; then
  ADB+=(-s "$SERIAL")
fi

echo "== 安装 $APK"
"${ADB[@]}" install -r "$APK"

echo "== 已安装包信息"
"${ADB[@]}" shell dumpsys package com.e03.launcher | grep -E "versionName|sharedUserId" | head -4 || true

echo "== 当前默认桌面（最后一行）"
"${ADB[@]}" shell "cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -n 1"

if [[ "$SET_HOME" -eq 1 ]]; then
  echo "== 设为默认桌面并回到桌面"
  "${ADB[@]}" shell cmd package set-home-activity com.e03.launcher/.MainActivity
  "${ADB[@]}" shell am start -a android.intent.action.MAIN -c android.intent.category.HOME
else
  echo "提示：加 --set-home 可把本应用设为默认桌面"
fi
