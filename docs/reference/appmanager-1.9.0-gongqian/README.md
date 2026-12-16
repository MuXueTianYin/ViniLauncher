# 应用管家 1.9.0 公签版 · 解析记录

> 本地研究资料，仅用于理解公签机制、权限与重启等实现方式；APK 不入库，本文与 `docs/evidence/v0.21.0/`、`docs/evidence/v0.22.0/` 为解析与落地记录。

## 1. 基本信息

| 项 | 值 |
|----|----|
| 包名 | `com.yunpan.appmanage` |
| 版本 | `1.9.0`（公签版） |
| 签名证书 DN | `EMAILADDRESS=android@android.com, CN=Android, OU=Android, O=Android, L=Mountain View, ST=California, C=US` |
| 证书 SHA-256 | `c8a2e9bccf597c2fb6dc66bee293fc13f2fc47ec77bc6b2b0d52c11f51192ab8`（AOSP 公共平台测试证书） |
| Manifest 身份 | 无 `sharedUserId`；MuMu 5560 实测运行 uid `10043`（普通应用） |
| 实测权限 | 凭平台签名授予 101 项 `granted=true` 权限 |

**公签原理**：Android 对 `signature` / `signature|privileged` 保护级权限，只要应用签名与系统平台证书一致即自动授予，无需 `sharedUserId`。因此该 APK 虽为普通应用身份，仍拿到 `FORCE_STOP_PACKAGES`、`KILL_UID`、`CLEAR_APP_USER_DATA`、`DELETE_PACKAGES`、`INSTALL_PACKAGES`、`WRITE_SECURE_SETTINGS`、`MEDIA_CONTENT_CONTROL`、`GRANT_RUNTIME_PERMISSIONS`、`MANAGE_APP_OPS_MODES`、`UPDATE_APP_OPS_STATS`、`SUSPEND_APPS`、`INTERACT_ACROSS_USERS_FULL`、`READ_PRIVILEGED_PHONE_STATE` 等能力。

本仓库 `platform-key/platform.jks` 与 `app-system.apk` 证书同为 `c8a2e9bc…51192ab8`；`release` = 同证书普通应用（与公签等价），`system` = 同证书 + `android.uid.system`（uid 1000，权限更高，为本桌面最高权限形态）。

## 2. 功能与实现（jadx 1.5.7 反编译 + 设备 dumpsys 核对）

### 2.1 应用管理

- 列表与操作：启动、强制停止、禁用/启用、卸载、清除数据/缓存、提取 APK、权限管理、组件管理、应用详情。
- 底层走 `PackageManager` / `ActivityManager` / `IPackageManager` / `PackageInstaller` / 系统服务；普通包权限不足时回退 root / Shizuku / ADB。
- 本项目 v0.21.0 落地时裁剪为「完整实用版」：启动、强制停止、禁用/启用、卸载、清除数据、清除缓存、提取 APK、应用详情 + 核心/当前桌面保护 + 二次确认；不引入 root/Shizuku/ADB 回退，不实现隐藏/伪卸载/权限逐项/组件管理。

### 2.2 自启动管理

- 反编译 `ActivityStart`：`PackageManager.queryBroadcastReceivers(Intent(Intent.ACTION_BOOT_COMPLETED), 0x200 /* MATCH_DISABLED_COMPONENTS */)` 列出接收器；点击后 `setComponentEnabledSetting(component, DISABLED/ENABLED, DONT_KILL_APP)` 切换组件启用状态；默认过滤系统应用。
- 本项目落地：`AppManager.listBootReceivers/setBootReceiverEnabled` + `AutoStartPage`（按接收器列出、个人/含系统切换、核心保护），逻辑同源。

### 2.3 媒体授权

- 反编译 `util/e`：写 `Settings.Secure.enabled_notification_listeners`（并置 `notification_enabled=1`），并执行 `cmd notification allow_listener pkg/component`。
- Android 12 `NotificationManagerService.checkNotificationListenerAccess()` 对 `isCallerSystemOrPhone()`（uid 1000）放行隐藏方法 `INotificationManager.setNotificationListenerAccessGranted(ComponentName, boolean)`。
- 本项目落地：`MediaBridge.enableNotificationAccess` 优先反射调用该隐藏方法（按参数类型适配 2/3 参），回退 `cmd notification allow_listener` 与安全设置；`notificationAccessGranted` 使用公共 API `NotificationManager.isNotificationListenerAccessGranted` 作为真实状态，并接入默认设置权限自检与一键申请。

### 2.4 重启 / 关机列表（`ca/cb.java`）

反编译 `ca.cb`（布局 `dialog_reboot`）列出 8 条命令，每条右侧带「执行」按钮：

| 标签 | 命令 |
|------|------|
| 重启 | `adb reboot` |
| 关机 | `adb reboot -p` |
| 重启 | `adb shell reboot` |
| 关机 | `adb shell reboot -p` |
| 重启 | `adb shell svc power reboot` |
| 关机 | `adb shell svc power shutdown` |
| recovery | `adb reboot recovery` |
| bootloader | `adb reboot bootloader` |

执行逻辑（`cb.a(int)`）：`adb shell ` 开头的命令交给内部 shell 执行器执行去掉前缀后的命令（`m0.e(...)`）；其余去掉 `adb ` 前缀后拼成 `reboot <arg>`，经 root（`aa.s0.f()` / `p9.d.p(...).l1()`）或 ADB/Shizuku 通道执行。

**本项目取舍（v0.22.0）**：
- 本桌面为 system 包，不需要依赖 root/Shizuku/ADB；「重启车机」页提供「立即重启」「立即关机」两个操作，后台按顺序自动尝试多路径并显示每条尝试结果：
  1. `PowerManager.reboot("userrequested")` / `PowerManager.shutdown(false, "userrequested", false)`；
  2. `PowerManager.reboot("TriggeredByNemu")` / `PowerManager.shutdown(false, "TriggeredByNemu", false)`（MuMu Android 12 的 `ShutdownThread.shutdownInner` 只接受该 reason；AOSP 9/10 接受任意非空 reason）；
  3. `svc power reboot` / `svc power shutdown`；
  4. `/system/bin/reboot [-p]`；
  5. `su -c reboot [-p]`。
- 不暴露 `recovery` / `bootloader` 等高风险命令，避免车机误操作变砖；不保留原 v0.21.0 的 `PowerManager.reboot(null)`（Android 12 MuMu 会以 `do not allow shutting down with an illegal reason: Null` 拒绝且 binder 调用挂起）。
- 实测（MuMu 5560）：重启与关机均成功触发系统重启/断电；详见 `docs/evidence/v0.22.0/00-verify-v0220.txt`。

## 3. 参考价值与边界

- 可借鉴：平台签名带来的权限范围、`setComponentEnabledSetting` 自启动管理、通知监听放行路径、重启命令的可选清单。
- 不照搬：root/Shizuku/ADB 回退、recovery/bootloader 等高危项、隐藏/伪卸载、权限逐项/组件管理、车厂专有权限（ecarx/flyme）。
- 本解析仅记录公开反编译与设备核查结果，不包含原 APK 资源或源码。
