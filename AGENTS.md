# Agent 约束（e03-launcher）

本仓库面向领克 E03 车机桌面。Agent / 自动化改代码或装包时必须遵守：

## 安装铁律（禁止再犯）

1. **联调 MuMu / 真车只装 system 包**  
   `.\gradlew.bat :app:assembleSystem`  
   → `adb -s <serial> install -r app\build\outputs\apk\system\viniLauncher.apk`
2. **禁止** 对已装 system（`sharedUserId=android.uid.system` / uid 1000）的设备安装 `debug` 或 `release` 包。  
   会触发 `INSTALL_FAILED_UPDATE_INCOMPATIBLE`；**不得** 为「赶进度」卸载后改装 debug。
3. 安装后立刻核对：  
   `adb shell dumpsys package com.e03.launcher | findstr versionName userId`  
   期望：`versionName=*-system`、`userId=1000`。
4. 出现签名不兼容：**停手**，改用 system 产物覆盖；未经用户明确要求不得卸载。
5. 验证 ADB 开/关时，**不要**用 shell 把 `adb_enabled` 置 0 再指望无线桥仍在（MuMu `16512` 会直接 offline）。用 App 内即时开关测，或测完立刻写回 `1`。

详见 [docs/配置.md](docs/配置.md) §6。
