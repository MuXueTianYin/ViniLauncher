# HYWebview 3.7（HYWebview2）· 解析记录

> 本地研究资料；APK 不入库。该 APK 使用 360 加固（`com.stub.StubApp` + `libjiagu*.so`），静态反编译只能得到壳类与资源索引，实际业务在运行时由壳加载；以下结论来自 Manifest、本地 assets（`web/check.html`、`web/menu.html`、`web/webError.html`）、资源与 MuMu 5560 运行观察。

## 1. 基本信息

| 项 | 值 |
|----|----|
| 包名 / 应用名 | `com.hyphp.hywebview` / HYWebview |
| 版本 | `3.7`（versionCode 33） |
| SDK | minSdk 19 / targetSdk 31 / compileSdk 31 |
| 签名 | `CN=krabs`，SHA-256 `249ebaf6483fd72d7169634bbd594a6ed063c423348f587be46e26aa9b6a3fda` |
| 加固 | 360 加固壳（`assets/.jgapp`、`libjiagu*.so`，壳类 `com.stub.StubApp` / `com.qihoo.util.*`） |
| 车型接入 | Manifest 声明 `eCarX_OpenAPI_AppId` / `eCarX_OpenAPI_AppKey`（ecarx OpenAPI）；权限含 `android.car.permission.CAR_CONTROL_AUDIO_VOLUME`、`CAR_VENDOR_EXTENSION`、`WRITE_SECURE_SETTINGS`、`SYSTEM_ALERT_WINDOW`、`READ_LOGS`、`INJECT_EVENTS` 等 |

## 2. 组件与权限

- `MainActivity`（MAIN/LAUNCHER）：WebView 容器，加载本地 `file:///android_asset/web/check.html` 或远程 `https://lynkco.hyphp.cn/webview/index?version=...`（`webError.html` 断网时每 5 秒重试）。
- `Global` Service（exported=true）：全局悬浮菜单服务（环境检测页提到的「全局悬浮菜单」）。
- `MediaAction.MusicControlService`：`NotificationListenerService`，Manifest 标签为「用于投递仪表盘音乐信息，请打开右侧的开关，然后返回HY软件」——通过通知使用权获取音乐播放状态并投递到仪表盘。
- `StartReceiver`：`directBootAware`，高优先级（`0x7fffffff`）监听 `BOOT_COMPLETED`、`LOCKED_BOOT_COMPLETED`、`MEDIA_MOUNTED/EJECT/...`、`MEDIA_BUTTON`、`AUDIO_BECOMING_NOISY`，负责开机拉起与媒体键。
- `AdminReceiver`：设备管理器接收器（`device_hy.xml` / `HYwebview权限获取`）。
- `FileProvider`：`com.hyphp.hywebview.fileprovider`。
- 权限（Manifest 合并后）：文件读写、安装 APK（`REQUEST_INSTALL_PACKAGES`、`REPLACE_EXISTING_PACKAGE`、`MOUNT_UNMOUNT_FILESYSTEMS`、`DOWNLOAD_WITHOUT_NOTIFICATION`）、悬浮窗、通知/媒体、GPS（含后台定位）、`WRITE_SETTINGS`、`WRITE_SECURE_SETTINGS`、`READ_LOGS`、`INJECT_EVENTS`、`WAKE_LOCK`、`FOREGROUND_SERVICE` 等（部分为 WebView/Support 库合并）。

## 3. 使用环境检测（`assets/web/check.html`）

本地检查页列 7 项，通过 JS Bridge `window.injectedObject` 查询/申请：

| 项 | JS Bridge | 说明 |
|----|-----------|------|
| 文件读写权限 | `checkPermission_file()` / `getFile()` | HY 需要读写本地文件 |
| 安装 APK 文件 | `checkPermission_install()` / `getInstall()` | HY 自带应用商店，可安装第三方 APP |
| 悬浮窗权限 | `checkPermission_xuanfu()` / `getXuanfu()` | 全局悬浮菜单 |
| 通知权限 | `checkPermission_tongzhi()` / `getTongzhi()` | 读取音乐 APP 状态，投递音乐信息到仪表盘 |
| GPS 定位权限 | `checkPermission_Gps()` / `getGps()` | 地图、天气小组件 |
| 禁用 360 车机卫士 | `isBan360()` / `ban360()` | 目标包名 `com.qihoo360.vehiclesafe`（运行时日志 `PackageManager$NameNotFoundException: com.qihoo360.vehiclesafe` 证实） |
| 禁用官方 OTA 升级 | `isBanOTA()` / `banOTA()` | 目标包名 `com.ecarx.eas.otaservice`（运行时日志证实） |

页面说明要点：
- 车机自带《360汽车卫士基础服务》会导致第三方 APP **每次开机后权限被重置**，例如《高德导航》下次无法自动启动、桌面小组件点击无法进入高德地图、语音无法唤醒，其他第三方软件也会出现奇怪问题。HY 认为需禁用 360 车机卫士才能正常使用。
- 官方 OTA 升级会越来越限制第三方软件，建议不要更新，HY 提供禁用入口。
- 检查项全部完成后提示「退出 HY，退出后请手动打开一次 HY」；按钮 `window.injectedObject.exitApp()`。

页面内置 1.5 秒轮询 `checkPermission()` 更新每项绿/红状态；MuMu 5560 上文件/安装/悬浮窗/通知/GPS 均已授权显示绿，两个禁用项因设备上无对应系统包而显示未得到权限。

## 4. 本地悬浮菜单（`assets/web/menu.html`）

HY 的 `Global` 悬浮服务加载本地菜单页，`window.injectedObject.getXfMenuData()` 返回启用的菜单项（格式 `id-1,...`），点击项调用 `window.injectedObject.gn(gn)` 执行并 `hideMenu()`。内置 18 项：

| id | 名称 | gn | 备注 |
|----|------|----|------|
| 1 | 360全景影像 | `360` | 车控 |
| 2 | 语音助手 | `voice` | 车控 |
| 3 | 自动泊车 | `auto_p` | 车控 |
| 4 | 赛道模式 | `mode_sport_plus` | 驾驶模式 |
| 5 | 运动模式 | `mode_dynamic` | 驾驶模式 |
| 6 | ECO模式 | `mode_eco` | 驾驶模式 |
| 7 | 关闭防滑 | `esc_sport_mode` | ESC |
| 8-11 | PHEV-纯电/混动/动力/ECO | `mode_phev_dian` 等 | PHEV 车型 |
| 12 | XC越野模式 | `mode_xc` | 驾驶模式 |
| 13 | 陡坡越野 | `mode_hdc` | HDC |
| 14 | 模拟返回键 | `back` | 按键注入 |
| 15 | 打开自定程序 | `openapp` | 快捷启动 |
| 16-18 | 高德-回家 / 高德-公司 / 高德停止导航 | `amap_home` / `amap_word` / `amap_exit` | 高德车机广播/Intent |

默认启用组合由 HY 配置（注释示例：`1-1,2-1,...,18-1` 或部分关闭）。JS 桥还支持 `hideMenu()`、`exitApp()` 及环境检测相关方法。

远程地址 `https://lynkco.hyphp.cn/webview/index?version=3.7` 在解析时返回 404（服务可能下线或需完整 hash），因此远程页面内容无法进一步核对；本地 assets 已覆盖检测页与悬浮菜单页的全部逻辑骨架。

## 5. 对本项目的取舍（v0.22.0）

**采纳（系统环境检测与优化页）**：
- 参考 `check.html` 在设置中心新增「环境优化」：展示文件读写、安装 APK、悬浮窗、通知使用权、GPS 定位 5 项真实权限状态（可授权项提供「去申请/去设置/一键授权」）。
- 检测 `com.qihoo360.vehiclesafe`（360 车机卫士）与 `com.ecarx.eas.otaservice`（官方 OTA 升级）：显示未安装/已启用/已禁用，支持手动「禁用」「恢复」；带风险说明与二次确认弹窗，**不自动禁用**；需要 system 包。
- 价值：若实车存在 360 车机卫士每次开机重置权限的问题，本桌面可自行检测并禁用/恢复，配合 v0.22.0 音乐自启动状态机与媒体授权自动补齐，提升自启稳定性。

**未采纳**：
- HY 的 360 加固、远程 WebView 页面、悬浮球菜单（本项目已有常驻 Dock + 右下角收起胶囊）、应用商店、仪表盘音乐投递（本项目已有 MediaSession/歌词/媒体卡与通知监听）。
- HY 车控菜单中的驾驶模式扩展（赛道/PHEV/XC/HDC/关闭防滑/自动泊车等）：需实车 eCarX OpenAPI 功能号验证，且 PHEV/越野模式不一定适用于 E03；本轮不引入，相关调研记录于此备查。
- 本项目不申请/依赖 HY 所列 `ecarx` 专有权限。
