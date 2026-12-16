# e03-launcher · 领克 03（E03）纯 Kotlin 车机桌面 v0.22.0

面向 22 款领克 03（E03 车机）的车机 Launcher：**纯 Kotlin 自定义 View / Canvas 渲染**，运行时**零第三方依赖**（仅 Android SDK + Kotlin stdlib），兼容 **Android 9（API 28）** 与 **Android 10（API 29）**。

- 包名 / 应用名：`com.e03.launcher` / `E03桌面`
- 版本：`0.22.0`（`versionCode 22`，单一来源 `version.properties`）
- 更新：2026-12-17
- 工具链：`compileSdk 29` / `minSdk 28` / `targetSdk 29` / `jvmTarget 1.8` / JDK 17 / Gradle 8.3 / AGP 8.1.0 / Kotlin 1.8.22
- 文档索引：[docs/README.md](docs/README.md) · 变更记录：[CHANGELOG.md](CHANGELOG.md)

## v0.22.0 要点

1. **底部 Dock 三段分组重排 + 独立收起钮**：Dock 分为左功能组（分屏/返回/主页/应用/后台/360）、中媒体组、右车控组（电源/主驾温度/风量/副驾温度/前除霜），分组分隔线与均匀间距；收起按钮移到 Dock 底板右侧外独立圆钮（与除霜留足间距），不再拥挤；收起后仍缩为右下角小胶囊「展开」把手，持久化 `dock_collapsed`。
2. **重启 / 关机多路径自动重试**：修复原 `PowerManager.reboot(null)` 在 Android 12 被 `ShutdownThread` 以「illegal reason」拒绝且调用挂起的问题；按序自动尝试 `PowerManager.reboot/shutdown("userrequested")` → `"TriggeredByNemu"`（MuMu 合法 reason）→ `svc power reboot/shutdown` → `/system/bin/reboot` → `su`，页面提供「立即重启」「立即关机」并显示尝试记录；不暴露 recovery/bootloader。
3. **音乐开机自启动状态机**：多触发点（开机广播延迟 2s / 桌面前台 / 通知监听连接），拉起默认播放器后每秒检查目标 MediaSession 最多约 10 秒，就绪后下发播放并校验 `STATE_PLAYING`，未就绪自动重试拉起与全局播放键；开机自动补齐通知使用权（媒体授权）；不新增设置项。
4. **系统环境检测与优化页**（设置→系统→环境优化，参考 HYWebview 3.7）：展示文件读写、安装 APK、悬浮窗、通知使用权、GPS 5 项真实状态；检测并手动禁用/恢复 360 车机卫士（`com.qihoo360.vehiclesafe`）与官方 OTA 升级（`com.ecarx.eas.otaservice`），带风险说明与二次确认，不自动禁用。
5. **360 环影联动增强**（参考车速事件 1.5）：在「360 环影」可滚动页面新增车速触发（减速至阈值 10/15/20/30 km/h）、转向灯触发、雷达消失延时自动关闭（1/3/5s）、超速提醒（关闭/100/120/140 km/h + 重复间隔 1/3/5/10 分钟）及模拟挡位/转向灯/车速/雷达调试输入；已有按键/倒车/R→D/D 挡视角对应默认视角；实车车速/转向灯信号待真机验证（车速支持 GPS 回退）。
6. **解析文档入库**：[应用管家 1.9.0 公签版](docs/reference/appmanager-1.9.0-gongqian/README.md)、[HYWebview 3.7](docs/reference/hywebview-3.7/README.md)、[车速事件 v1.5](docs/reference/speed-event-1.5/README.md)。
7. **验证**：66 条单测（11 类）通过、三变体构建通过；5560 system 0.22.0-system 实测 Dock 新排版/收起、重启与关机（设备重启/断电、uptime 重置、MuMuManager 重新拉起）、音乐自启动状态机（多次重启 tick 6/7/8/9 成功）、环境优化页禁用/恢复（临时同包名测试包，后已卸载）、360 联动（转向灯/雷达延时关闭/车速触发/超速提醒）。详见 [验收对照](docs/验收对照.md) 与[构建和设备记录](docs/evidence/v0.22.0/00-verify-v0220.txt)。

## 当前状态

| 项目 | 结果 |
|------|------|
| JVM 单测 | 11 个测试类、66 条用例，failures=0 errors=0 |
| 三变体构建 | debug 4,885,832 B，release 4,180,365 B，system 4,181,649 B，均已验签（v0.22.0） |
| 签名 | release 与 system 使用本机 AOSP testkey（与公签同证书），只有 system 声明 `android.uid.system`。实车需匹配的 OEM 平台签名；**分屏内嵌、应用管理、自启动管理、媒体自动授权、环境优化必须安装 system 包** |
| MuMu | API 32，1600×900：`app-system.apk`（uid 1000）v0.22.0 确认 Dock 三段分组/独立收起钮、重启与关机多路径（含 MuMu `TriggeredByNemu` 回退）、音乐自启动状态机（重启后 tick 8 成功）、环境优化页（临时测试包禁用 enabled=3/恢复 enabled=1）、360 车速/转向灯/雷达延时关闭/超速提醒（模拟输入）；最终保留 0.22.0-system |
| Android 9/10 | API 28/29 AVD 使用 debug 包验证启动、布局、无高德占位与媒体长文本。实车特权分屏/车速信号待验证 |
| 证据 | [验收对照](docs/验收对照.md) 与[构建和设备记录](docs/evidence/v0.22.0/00-verify-v0220.txt)、`docs/evidence/v0.22.0/` 9 张截图 |

## 功能一览

| 模块 | 说明 |
|------|------|
| 场景页（页 0） | 居中日期/大时钟/三行真实歌词、右上天气；底部卡片支持 4 套固定布局：经典五卡（快捷应用/音乐/座舱舒适/胎压/续航）、右侧竖排（快捷/音乐/车控 400 宽靠右垂直堆叠，歌词区收窄）、双卡大组件（音乐 + 车控各 904 宽左右对半大卡）、隐藏卡片（仅留壁纸+时钟歌词+天气，Dock 保留）。快捷应用支持编辑/拖动交换/清空，持久化 `scene_quick_apps`。首页左右滑切换预设壁纸（动态壁纸生效时禁用），不弹提示 |
| 导航页（页 1） | 左分屏大卡内嵌选定应用（默认自动优先高德），自建 `VirtualDisplay + TextureView`、平台签名触摸注入/焦点回收；支持任务隔离、占位回退、显式重试、输出面重绑、周期体检、高德按需启动和其他应用 10 秒预热。**v0.19.0 右侧恢复可切换内嵌应用（如 B 站）**：默认音乐卡（来源切换、封面、歌词、进度 seek、播放控制）；音乐卡右上「切换应用」选择右侧应用（排除本桌面/左侧应用，可恢复音乐卡），应用模式保留 72 头栏（图标/名称/「切换」/「音乐」）与加载/失败/占用占位；右侧独立 `MapEmbed(rightPane=true)`，仅第二页启动、离开/切回音乐卡释放并清理自身任务，开机/首页不建屏；左右同包冲突左侧优先；卡片高度 84..976、高德地图 6px 细边框（v0.17.0）；分隔条拖动同步调整左右内嵌视图并持久化 `nav_split_ratio` |
| 顶部状态栏与页面胶囊 | 齿轮设置、驾驶模式胶囊、时间/电量/WiFi/气温/城市/定位；两页胶囊可点击切页 |
| 底部 Dock | macOS 风格悬浮圆角玻璃底板：三段分组（v0.22.0）：左功能组（分屏胶囊、返回、主页、应用、后台管理、360）、中迷你媒体、右车控组（电源、主/副驾温度、风量、前除霜），分隔线 712/1162；底板右侧外独立圆形收起钮（中心 1880，半径 22）；收起后缩为右下角小胶囊「展开」把手（`HANDLE_RECT 1748..1872×28..84`），桌面内与常驻悬浮窗同步并持久化 `dock_collapsed`；常驻模式在其它应用前台时以悬浮窗显示并隐藏原车底栏 |
| 最近任务 | 真实任务列表/应用图标/任务快照缩略图、内存条、切回、单条关闭、锁定/清空，无权限时降级 |
| 应用抽屉 | iOS App Library 风格 6 列滚动 + 搜索（单行/不抽取/搜索动作/清除按钮）+ 惯性滚动；**v0.15.0 动态刷新：打开时实时查询 PackageManager，监听包变化广播原地更新已打开的抽屉，无需重启**；复用作快捷应用/分屏应用选择器；高德作为分屏目标时（system 包）点击图标直接进入分屏页，普通包自动全屏打开 |
| 媒体与车控 | `MediaSession` + 网易云/QQ 车机版桥、9 个媒体源、歌词时间轴/联网歌词；**v0.22.0 开机自启动状态机**（多触发点 + 10s 轮询重试 + 自动补齐通知使用权）；高德车机广播；定位+网络天气；ECARX AdaptAPI 与 TPMS 真实读取/写入，未连接实车显示「—」并标注来源 |
| 壁纸 | 9 张 `drawable-nodpi` 原创风景（WebP 1672×941，质量 86）+ 夜间罩层；自定义静态日/夜图；视频/GIF 动图壁纸日/夜导入；预设轮播（15s/30s/1min/5min）；优先级 GIF > 视频 > 自定义 > 预设 |
| 设置中心 | 双栏可滚动 Canvas 设置：启动与开机、按键增强、方控仪表、自动任务、媒体源、日夜模式（日/夜/自动 + 强调色）、壁纸、桌面卡片（4 布局新缩略图 + 透明度/圆角/颜色）、歌词、分屏与画中画（四行：分屏应用（左）/右侧应用/左侧自动选择/分屏控制）、Dock 与导航栏、弹窗与浮层、应用（v0.21.0 应用管理 / 自启动管理，含统计概览）、局域网传输、氛围灯、360 环影（v0.22.0 可滚动 + 车速/转向灯/雷达延时关闭/超速提醒/调试模拟）、启停控制、车辆信息、自动热点、ADB 调试、原厂设置、默认设置（v0.20.0 权限自检清单 + 一键申请；v0.21.0 媒体授权自动开启接入）、环境优化（v0.22.0 权限检测 + 360 车机卫士/官方 OTA 禁用恢复，二次确认）、系统诊断、重启车机（v0.22.0 重启/关机多路径 + 尝试记录）、诊断日志（v0.19.0 排版优化）、关于 |
| 默认桌面与后台 | `HomeGuard` 启动强制默认 HOME（可关）；`SystemPolicy` 隐藏状态栏/导航栏；`LauncherBackendService` 前台保活；`BootReceiver` 开机自启；诊断日志落盘与导出 |

## 快速开始

前置：JDK 17、Android SDK（`platforms/android-29`）。`local.properties` 的 `sdk.dir` 不入库。

```powershell
# 单测 + 构建三变体（离线）
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease :app:assembleSystem --offline

# 指定平台密钥构建 system（密钥目录内放 platform.jks，默认 alias/password = platform）
.\gradlew.bat :app:assembleSystem -PplatformKeyDir="D:/keys/e03" --offline
# 或 PLATFORM_KEY_DIR 环境变量，或仓库根 platform-key/platform.jks（已 gitignore）
```

- 产物：`app/build/outputs/apk/{debug,release,system}/app-*.apk`；`system` 版本名带 `-system` 并合并 `src/system/AndroidManifest.xml`（`sharedUserId=android.uid.system`）。
- 无平台密钥时 `release/system` 回落 debug 签名并告警，**仅限模拟器验证**。
- **debug 与 system 权限差异（v0.15.0 重点）**：Android Studio/IDE 直接运行的是 `app-debug.apk`（debug 证书、普通应用 uid，例如 10043），没有 `INTERNAL_SYSTEM_WINDOW` / `INJECT_EVENTS` 等平台签名级权限，分屏内嵌、悬浮 Dock、系统策略等会受限；分屏页会提示「分屏需安装 system 版（平台签名）」并支持全屏打开高德。MuMu 请安装 `app-system.apk`（uid 1000；本机 `platform-key/platform.jks` 匹配 MuMu 平台证书）；真车 E03 用 OEM 平台密钥 `-PplatformKeyDir` / `PLATFORM_KEY_DIR` 构建 `:app:assembleSystem`，安装后用 `dumpsys package com.e03.launcher | grep userId` 确认是 1000。
- 本机 MuMu Android 12（按 `adb devices` 结果选择序列号） `adb -s 127.0.0.1:16512 install -r app/build/outputs/apk/system/app-system.apk`，启动 `am start -W -n com.e03.launcher/.MainActivity`。MuMu 平台证书为 AOSP testkey；Android 9/10 兼容用 `e03_api28`/`e03_api29` Google Play x86 镜像 AVD（见 [docs/配置.md](docs/配置.md)）。
- 安装辅助：`tools/install_device.sh [--serial <adb序列号>] [--set-home] [apk路径]`。

## 目录结构

```
e03-launcher/
├─ app/src/main/kotlin/com/e03/launcher/
│  ├─ MainActivity.kt / LauncherApp.kt / BootReceiver.kt / service/LauncherBackendService.kt
│  ├─ core/  Design, Palette/Skin, DeskState, Prefs, CardLayout, CardStyle, Wallpapers,
│  │         CustomWallpaper/VideoWallpaper/GifWallpaper/VideoSpec/VideoProbe/WallpaperCarousel,
│  │         SplitScreen(+SplitLaunchPolicy), PlatformRules/PlatformProfile, RecentTasks,
│  │         HomeGuard, SystemPolicy, SystemOps, HotspotController, AdbBridge/AdbAutoStart,
│  │         AppManager（应用管理/自启动管理）,
│  │         log/（Logx/LogTags/...）, media/, live/, key/, net/LanServer
│  ├─ ui/    Ui, Icons, AppIcons, CarTop, LauncherView
│  │  ├─ widget/  BackgroundView, MapEmbed, WallpaperRenderer, VideoFrameLuma
│  │  ├─ shell/   ShellStatusBar, PageDotsView, DockBarView
│  │  └─ pages/   ScenePage, NavPage, SettingsCenter, DrawerPage, RecentsPage, ClimatePage,
│  │               MusicSourcePickerPage, WallpaperPickerPage, AppManagerPage, AutoStartPage
│  └─ res/  values（strings/colors/styles）, drawable（ic_launcher）, drawable-nodpi（9 张 preset_wallpaper_*.webp）
├─ app/src/system/AndroidManifest.xml（sharedUserId=android.uid.system + 平台权限）
├─ app/src/test/java/com/e03/launcher/core/（11 个测试类 64 条）
├─ docs/（索引、配置、接口、调研、验收、evidence/v0.1.0..v0.22.0、reference 解析资料）
└─ version.properties / CHANGELOG.md / tools/install_device.sh
```

## 关键配置速查

| 配置 | 值 |
|------|----|
| applicationId / namespace | `com.e03.launcher` |
| compileSdk / minSdk / targetSdk | 29 / 28 / 29 |
| Java / Kotlin | Java 8 / `jvmTarget 1.8` |
| 版本 | `version.properties`：`versionCode=22`、`versionName=0.22.0` |
| Dock 状态 | `dock_collapsed`（默认 false，展开；true=缩为右下角小胶囊把手，桌面内与常驻悬浮窗共用） |
| 360 车速联动键 | `camera360_enabled_v2`、`camera360_speed_trigger` / `camera360_speed_kmh(15)`、`camera360_turnlamp_trigger`、`camera360_radar_auto_close` / `camera360_radar_close_sec(3)`、`camera360_over_speed_kmh(0=关)` / `camera360_over_speed_repeat_min(5)`、`camera360_sim_speed(-1=关/GPS)` / `camera360_sim_turnlamp(off)` |
| 平台密钥优先级 | `-PplatformKeyDir` > `PLATFORM_KEY_DIR` > `platform-key/platform.jks`；alias/password 默认 `platform` |
| 运行时依赖 | 无；`testImplementation junit:4.13.2` |
| 卡片布局键 | `scene_card_layout_v2` = `classic`（默认）/`right_stack`/`dual_focus`/`hidden`；旧 `music_large`/`climate_large` 回退 `classic` |
| 壁纸键 | `design_wallpaper_index`（0..8），预设资源 `preset_wallpaper_0..8.webp` |
| 分屏键 | `split_app_pkg`（空=自动高德，`__none__`=关闭）、`right_panel_pkg`（空=右侧音乐卡，非空=右侧内嵌应用包名）、`nav_split_ratio`（0.5..0.85） |
| 分屏预热 | 高德不预热，其他应用固定 `LauncherView.PREWARM_DELAY_MS = 10000`（无设置项）；仅桌面前台且位于场景页时执行/延后重排 |

完整配置见 [docs/配置.md](docs/配置.md)，接口见 [docs/接口文档.md](docs/接口文档.md)。

## 文档

| 文档 | 内容 |
|------|------|
| [docs/README.md](docs/README.md) | 文档索引、阅读路径、证据目录总览、已交付/未交付范围 |
| [docs/配置.md](docs/配置.md) | SDK/工具链、签名密钥、三变体、平台识别、Prefs 键表、模拟器、Manifest 权限、依赖与发版 |
| [docs/接口文档.md](docs/接口文档.md) | 分层结构、页面与命中区、MapEmbed/SplitLaunchPolicy、CardLayout、Wallpapers/WallpaperRenderer、Prefs、日志、测试 |
| [docs/调研案例.md](docs/调研案例.md) | E03 打包配置结论、60 个开源案例速览、历轮参考与取舍、v0.22.0 公签/HY/车速事件调研、许可声明 |
| [docs/reference/appmanager-1.9.0-gongqian/README.md](docs/reference/appmanager-1.9.0-gongqian/README.md) | 应用管家 1.9.0 公签版解析（证书/权限/重启列表/自启动/媒体授权） |
| [docs/reference/hywebview-3.7/README.md](docs/reference/hywebview-3.7/README.md) | HYWebview 3.7 解析（环境检测 check.html、悬浮菜单 menu.html、组件/权限/取舍） |
| [docs/reference/speed-event-1.5/README.md](docs/reference/speed-event-1.5/README.md) | 车速事件 v1.5 解析（Dashboard、设置键表、无障碍说明、360 联动取舍） |
| [docs/验收对照.md](docs/验收对照.md) | v0.22.0 需求逐条验收、自动化与模拟器实测、已知限制、真机验收清单 |
| [CHANGELOG.md](CHANGELOG.md) | 版本变更记录（v0.22.0 → v0.1.0） |

## 独立实现与参考声明

- 本工程全部 UI 与逻辑为独立编写的纯 Kotlin Canvas / 自定义 View 实现，**未复制** cardesk、uni-launcher 等参考项目的源码、图片或字体资源；调研仅作为交互与架构参考。
- `D:\code\android\cardesk`（PolyForm Noncommercial，署名为其作者）借鉴平台判定口径（dpi + 长边）、1920×1080 设计缩放与 `system` 变体思路；`D:\code\android\uni-launcher`（要求署名 **UNI桌面 (UNI Launcher) — https://github.com/flzyup/uni-launcher**）仅参考页面结构与「后台独立于 UI」方向，未引入 Flutter 或任何依赖。
- `platform-key/platform.jks` 若存在为 **AOSP 公开 testkey**，仅用于 MuMu/AOSP 模拟器验证，真机请用 OEM 平台密钥替换；密钥文件不入库。

## 已知限制

- **导航状态**。外部应用在主屏打开高德时，分屏页保留原任务并显示占用提示。「重启到分屏」会结束已确认的唯一主屏任务，可能中断导航。普通重载优先重接已有画面。
- **模拟器标签页**。MuMu 会为获得焦点的任务创建独立标签；右侧内嵌实例额外通过 `nemuinit` 通知宿主关闭本屏任务标签（真机无该服务自动跳过），左侧保持原逻辑。B 站等需要页内跳转的应用请放在右侧（竖屏、trusted 虚拟屏）；左侧分屏应用保持自动高德，把 B 站设为左侧应用会在横屏容器内反复被系统结束（v0.18 既有行为）。
- **多屏权限**。嵌入依赖系统权限，部分应用仅支持主屏。任务不在虚拟屏或无法确认安全启动时，提示重试或更换应用。
- **车控/媒体真实数据**：依赖实车 ECARX AdaptAPI / TPMS / 高德广播 / MediaSession；模拟器未连接时显示「—」或空态，不伪造数据。
- **应用管理与自启动管理**：修改其它应用/系统组件依赖 system 变体（平台签名 + uid 1000）；普通 debug/release 包可查看列表，操作失败会 toast 提示且不崩溃。`release` 为平台公签普通应用（同公签证书、无 `sharedUserId`，身份≈公签版），`system` 为平台公签 + `android.uid.system`（uid 1000，最高权限，已授予 294 项权限）。不包含隐藏/伪卸载/权限逐项/组件管理，自启动管理仅管理 `BOOT_COMPLETED` 开机广播接收器；未使用 ecarx/flyme 车厂专有权限与 Shizuku。
- **媒体授权自动开启**：优先走系统隐藏接口 `INotificationManager.setNotificationListenerAccessGranted`（system uid 直接放行），回退 `cmd notification allow_listener` 与 `enabled_notification_listeners` 安全设置；全部失败时打开系统通知使用权页由用户手动开启。Android 12 实测通过，旧版本 2 参数方法已由反射适配。
- **重启 / 关机**：Android 12 MuMu 的 `ShutdownThread` 只接受 `TriggeredByNemu` 作为 reason，且对非法 reason 的 binder 调用可能不返回；实现中对 PowerManager 调用设 1.2 秒超时并自动回退系统命令（`svc power`、`reboot`、`su`）。实车 Android 9/10 使用 `PowerManager.reboot("userrequested")` 即可；页面不提供 recovery/bootloader 等高风险项。
- **车速联动**：车速事件的车速/转向灯真实信号 ID 需实车验证；当前车速在未接实车信号时回退 GPS 速度，设置页提供模拟挡位/转向灯/车速/雷达输入用于验证策略；超速提醒为 Toast 提示。HY 悬浮菜单中的驾驶模式扩展（赛道/PHEV/XC/HDC/关闭防滑/自动泊车）与加速计时页本轮未实现。
- **主题 Wallpaper 夜间罩层**：预设与自定义壁纸夜间统一叠 40% 黑 + 顶部渐深，不再为每张预设单独维护夜间配色。
- **其它**：Android 12+ 最近任务可见范围受系统限制；Android 9 全局单 resumed，内嵌应用唤醒走虚拟屏栈焦点（不抢主屏）；视频/GIF 壁纸导入沿用应用内文件选择器与规格限制；在线更新/云端应用为占位入口。
