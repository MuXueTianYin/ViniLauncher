# E03 开发测试固件 / 参考文件

> 导出时间：2026-12-20。用于本机与同固件 E03 车机后续调试、覆盖安装和 `car_signal` 反射核对。
> 车机序列号 `E7B6988A502`，车机热点 `wlan0=192.168.43.1/24`，无线 ADB `192.168.43.1:5555`。

## 1. 文件清单

| 文件 | 说明 |
|------|------|
| `e03-launcher/viniLauncher-system.apk` | 最新车机实测通过的 `system` 覆盖安装包（`com.e03.launcher`，`0.26.10-system`，versionCode 40，4,541,837 B，SHA-256 `a3069f73092e572f8b63f25928d8affc1c98bcdb4f298bf633f2f28762ab176a`）。AOSP testkey 签名，声明 `sharedUserId=android.uid.system` |
| `e03-launcher/apk-info.txt` | `aapt2 dump badging` 输出（权限、版本、SDK 等） |
| `e03-launcher/apk-cert.txt` | `apksigner verify --print-certs` 签名信息（证书 SHA-256 `c8a2e9bc…ab8`） |
| `e03-car/ecarx.car.jar` | 从车机 `/system/framework/ecarx.car.jar` 导出（2,186,218 B，SHA-256 `4b0aa0dd48ff2f917cfa5a2d994fefda8653f8adcd42553552699c781bafc3a7`），用于 `ECarXCar` / `car_signal` / `SignalFilter` 等接口核对 |
| `e03-car/build.prop` | 车机 `/system/build.prop`（3,649 B） |
| `e03-car/firmware-info.txt` | 车机系统指纹、签名与 jar 校验摘要 |
| `e03-car/e03-platform-cert.pem` | 平台签名公钥证书（对应 `platform-key/platform.jks`，AOSP testkey；仅公钥，不含私钥） |
| `SHA256SUMS.txt` | 上述固件/参考文件 SHA-256 校验和 |

## 2. 车机固件信息（实测环境）

- 构建指纹：`Dolphin_D3/e03_high_arm64/e03_high_arm64:10/20.01.01.233740.240512/691:eng/test-keys`
- 显示版本：`e03_high_arm64-eng 10 20.01.01.233740.240512 691 test-keys`
- 型号/设备：`Lynk & Co` / `e03_high_arm64`，Android 10（SDK 29）
- 平台签名：`dumpsys package android` 为 `signatures:[b4addb29]`；APK 签名证书 SHA-256 `c8a2e9bccf597c2fb6dc66bee293fc13f2fc47ec77bc6b2b0d52c11f51192ab8`（AOSP testkey，公钥见 `e03-car/e03-platform-cert.pem`）
- 安装结果：`com.e03.launcher` 为 `userId=1000`、`sharedUserId=android.uid.system`
- 方控：`ecarx.car.jar` 中 `car_signal` 的 `29500`（上一曲/下一曲）与 `29502`（播放/暂停）已真机验证可控网易云
- 冲突处理：`com.tencent.wecarflow` 保持停用（`enabled=3`、`stopped=true`）

## 3. 安装与重新调试

**无线 ADB（推荐，车机开热点时）**

```powershell
adb connect 192.168.43.1:5555
adb -s 192.168.43.1:5555 install -r firmware/e03-launcher/viniLauncher-system.apk
```

**USB ADB**

```powershell
adb -s E7B6988A502 install -r firmware/e03-launcher/viniLauncher-system.apk
```

覆盖后确认系统身份：

```powershell
adb -s 192.168.43.1:5555 shell "dumpsys package com.e03.launcher | grep -E 'userId=|sharedUserId|versionName='"
```

预期包含 `userId=1000`、`sharedUserId=android.uid.system`、`versionName=0.26.10-system`。若车机 IP 变化，用设置页或 `adb shell ip -4 addr show wlan0` 替换 `192.168.43.1`。

## 4. 适用条件与注意

- 本包适用于同款 E03 且同平台签名的 `test-keys` 固件；其它 OEM 正式签名固件需用该固件平台证书重签 `system` 包，普通公签包未实测。
- `platform-key/platform.jks` 按仓库规则保留在本地不入库；本目录只保存公开证书 `e03-platform-cert.pem` 与已签名 APK。
- `ecarx.car.jar` 与 `build.prop` 来自用户自有车机，仅作本地调试/接口研究参考，版权归原厂所有，不作商业再分发。
- 更新代码后重新执行 `:app:assembleSystem`，将新 `app/build/outputs/apk/system/viniLauncher.apk` 覆盖到 `e03-launcher/viniLauncher-system.apk`，并重新生成 `SHA256SUMS.txt` 与本说明中的校验值。
