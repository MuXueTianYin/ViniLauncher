# e03-launcher · 领克 03（E03）纯 Kotlin 车机桌面 v0.18.0

面向 22 款领克 03（E03 车机）的车机 Launcher：**纯 Kotlin 自定义 View / Canvas 渲染**，运行时**零第三方依赖**（仅 Android SDK + Kotlin stdlib），兼容 **Android 9（API 28）** 与 **Android 10（API 29）**。

- 包名 / 应用名：`com.e03.launcher` / `E03桌面`
- 版本：`0.18.0`（`versionCode 18`，单一来源 `version.properties`）
- 更新：2026-12-16
- 工具链：`compileSdk 29` / `minSdk 28` / `targetSdk 29` / `jvmTarget 1.8` / JDK 17 / Gradle 8.3 / AGP 8.1.0 / Kotlin 1.8.22
- 文档索引：[docs/README.md](docs/README.md) · 变更记录：[CHANGELOG.md](CHANGELOG.md)

## v0.18.0 要点

1. **回退 v0.16.0 右侧分屏**：移除第二页右侧「切换应用/内嵌 B 站」功能（第二个 `MapEmbed`、右侧应用选择器、设置「右侧应用」行、trusted 虚拟屏、MuMu 标签页关闭、释放虚拟屏任务清理等），恢复 v0.14/v0.15 的高德分屏启动/方向/焦点逻辑，修复高德启动横屏与网易云音乐车机版开机不自动播放音乐。
2. **保留项**：v0.15.0 应用列表实时刷新与搜索修复；v0.17.0 卡片加长（`CARD_TOP=84`/`CARD_BOTTOM=976`，高 892）与高德地图 6px 细边框（`MAP_INNER_PAD=6`，地图 1375×880 / 虚拟屏 1146×733）；`app/src/system/AndroidManifest.xml` 保留 `ADD_TRUSTED_DISPLAY` 权限声明（当前代码未使用 trusted 虚拟屏）。
3. **验证**：MuMu 5560 system 0.18.0-system 实测启动自动拉起网易云音乐（`启动默认播放器 from=netease ok=true`），高德分屏虚拟屏 `rot=0` 横屏 1146×733、247ms 出画面、主屏焦点保持桌面；第二页为左高德 + 右音乐卡（无切换应用胶囊），设置页恢复三行分屏布局。
4. 调研与验证详见 [验收对照](docs/验收对照.md) 与[构建和设备记录](docs/evidence/v0.18.0/00-verify-v0180.txt)。

## 当前状态

| 项目 | 结果 |
|------|------|
| JVM 单测 | 10 个测试类、61 条用例，debug、release、system 分别通过 |
| 三变体构建 | debug 4,682,516 B，release 4,024,789 B，system 4,025,241 B，均已验签（v0.18.0） |
| 签名 | release 与 system 使用本机 AOSP testkey，只有 system 声明 `android.uid.system`。实车需匹配的 OEM 平台签名；**分屏内嵌必须安装 system 包** |
| MuMu | API 32，1600×900：`app-system.apk`（uid 1000）v0.18.0 确认桌面启动日志 `启动默认播放器 from=netease ok=true`（网易云 CloudMusicRNActivity 被拉起）、高德分屏虚拟屏 `id=3 rot=0 1146×733` 247ms 出画面、主屏焦点保持桌面、卡片拉高（高 892）与高德 6px 细边框保留 |
| Android 9/10 | API 28/29 AVD 使用 debug 包验证启动、布局、无高德占位与媒体长文本。实车特权分屏待验证 |
| 证据 | [验收对照](docs/验收对照.md) 与[构建和设备记录](docs/evidence/v0.18.0/00-verify-v0180.txt)、`docs/evidence/v0.18.0/` 2 张截图 |

## 功能一览

| 模块 | 说明 |
|------|------|
| 场景页（页 0） | 居中日期/大时钟/三行真实歌词、右上天气；底部卡片行支持 4 套固定布局（经典五卡：快捷应用/音乐/座舱舒适/胎压/续航；音乐大卡与车控大卡横向铺满并放大控件；隐藏卡片仅留壁纸+时钟歌词+天气，Dock 保留）。快捷应用支持编辑/拖动交换/清空，持久化 `scene_quick_apps`。首页左右滑切换预设壁纸（动态壁纸生效时禁用），不弹提示 |
| 导航页（页 1） | 左分屏大卡内嵌选定应用（默认自动优先高德），自建 `VirtualDisplay + TextureView`、平台签名触摸注入/焦点回收；支持任务隔离、占位回退、显式重试、输出面重绑、周期体检、高德按需启动和其他应用 10 秒预热；**v0.18.0 起右侧固定为媒体大卡（v0.16.0 的右侧应用切换已在 v0.18.0 回退）**：来源切换、封面、歌词、可拖动进度条 seek、上一首/播放/下一首；卡片高度 84..976、高德地图 6px 细边框（v0.17.0）；中间分隔条可拖动并持久化 `nav_split_ratio` |
| 顶部状态栏与页面胶囊 | 齿轮设置、驾驶模式胶囊、时间/电量/WiFi/气温/城市/定位；两页胶囊可点击切页 |
| 底部 Dock | macOS 风格悬浮圆角玻璃底板：分屏胶囊、返回、主页、应用、后台管理、360、迷你媒体、电源、主/副驾温度、风量、前除霜；常驻模式在其它应用前台时以悬浮窗显示并隐藏原车底栏 |
| 最近任务 | 真实任务列表/应用图标/任务快照缩略图、内存条、切回、单条关闭、锁定/清空，无权限时降级 |
| 应用抽屉 | iOS App Library 风格 6 列滚动 + 搜索（单行/不抽取/搜索动作/清除按钮）+ 惯性滚动；**v0.15.0 动态刷新：打开时实时查询 PackageManager，监听包变化广播原地更新已打开的抽屉，无需重启**；复用作快捷应用/分屏应用选择器；高德作为分屏目标时（system 包）点击图标直接进入分屏页，普通包自动全屏打开 |
| 媒体与车控 | `MediaSession` + 网易云/QQ 车机版桥、9 个媒体源、歌词时间轴/联网歌词；高德车机广播；定位+网络天气；ECARX AdaptAPI 与 TPMS 真实读取/写入，未连接实车显示「—」并标注来源 |
| 壁纸 | 9 张 `drawable-nodpi` 原创风景（WebP 1672×941，质量 86）+ 夜间罩层；自定义静态日/夜图；视频/GIF 动图壁纸日/夜导入；预设轮播（15s/30s/1min/5min）；优先级 GIF > 视频 > 自定义 > 预设 |
| 设置中心 | 双栏可滚动 Canvas 设置：启动与开机、按键增强、方控仪表、自动任务、媒体源、日夜模式（日/夜/自动 + 强调色）、壁纸、桌面卡片（4 布局缩略图 + 透明度/圆角/颜色）、歌词、分屏与画中画、Dock 与导航栏、弹窗与浮层、局域网传输、氛围灯、360 环影、启停控制、车辆信息、自动热点、ADB 调试、原厂设置、默认设置、系统诊断、重启车机、诊断日志、关于 |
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
│  │         log/（Logx/LogTags/...）, media/, live/, key/, net/LanServer
│  ├─ ui/    Ui, Icons, AppIcons, CarTop, LauncherView
│  │  ├─ widget/  BackgroundView, MapEmbed, WallpaperRenderer, VideoFrameLuma
│  │  ├─ shell/   ShellStatusBar, PageDotsView, DockBarView
│  │  └─ pages/   ScenePage, NavPage, SettingsCenter, DrawerPage, RecentsPage, ClimatePage,
│  │               MusicSourcePickerPage, WallpaperPickerPage
│  └─ res/  values（strings/colors/styles）, drawable（ic_launcher）, drawable-nodpi（9 张 preset_wallpaper_*.webp）
├─ app/src/system/AndroidManifest.xml（sharedUserId=android.uid.system）
├─ app/src/test/java/com/e03/launcher/core/（10 个测试类 61 条）
├─ docs/（索引、配置、接口、调研、验收、evidence/v0.1.0..v0.18.0）
└─ version.properties / CHANGELOG.md / tools/install_device.sh
```

## 关键配置速查

| 配置 | 值 |
|------|----|
| applicationId / namespace | `com.e03.launcher` |
| compileSdk / minSdk / targetSdk | 29 / 28 / 29 |
| Java / Kotlin | Java 8 / `jvmTarget 1.8` |
| 版本 | `version.properties`：`versionCode=18`、`versionName=0.18.0` |
| 平台密钥优先级 | `-PplatformKeyDir` > `PLATFORM_KEY_DIR` > `platform-key/platform.jks`；alias/password 默认 `platform` |
| 运行时依赖 | 无；`testImplementation junit:4.13.2` |
| 卡片布局键 | `scene_card_layout_v2` = `classic`（默认）/`music_large`/`climate_large`/`hidden` |
| 壁纸键 | `design_wallpaper_index`（0..8），预设资源 `preset_wallpaper_0..8.webp` |
| 分屏键 | `split_app_pkg`（空=自动高德，`__none__`=关闭）、`nav_split_ratio`（0.5..0.85）、`scene_card_layout_v2` |
| 分屏预热 | 高德不预热，其他应用固定 `LauncherView.PREWARM_DELAY_MS = 10000`（无设置项）；仅桌面前台且位于场景页时执行/延后重排 |

完整配置见 [docs/配置.md](docs/配置.md)，接口见 [docs/接口文档.md](docs/接口文档.md)。

## 文档

| 文档 | 内容 |
|------|------|
| [docs/README.md](docs/README.md) | 文档索引、阅读路径、证据目录总览、已交付/未交付范围 |
| [docs/配置.md](docs/配置.md) | SDK/工具链、签名密钥、三变体、平台识别、Prefs 键表、模拟器、Manifest 权限、依赖与发版 |
| [docs/接口文档.md](docs/接口文档.md) | 分层结构、页面与命中区、MapEmbed/SplitLaunchPolicy、CardLayout、Wallpapers/WallpaperRenderer、Prefs、日志、测试 |
| [docs/调研案例.md](docs/调研案例.md) | E03 打包配置结论、60 个开源案例速览、历轮参考与取舍、许可声明 |
| [docs/验收对照.md](docs/验收对照.md) | v0.18.0 需求逐条验收、自动化与模拟器实测、已知限制、真机验收清单 |
| [CHANGELOG.md](CHANGELOG.md) | 版本变更记录（v0.18.0 → v0.1.0） |

## 独立实现与参考声明

- 本工程全部 UI 与逻辑为独立编写的纯 Kotlin Canvas / 自定义 View 实现，**未复制** cardesk、uni-launcher 等参考项目的源码、图片或字体资源；调研仅作为交互与架构参考。
- `D:\code\android\cardesk`（PolyForm Noncommercial，署名为其作者）借鉴平台判定口径（dpi + 长边）、1920×1080 设计缩放与 `system` 变体思路；`D:\code\android\uni-launcher`（要求署名 **UNI桌面 (UNI Launcher) — https://github.com/flzyup/uni-launcher**）仅参考页面结构与「后台独立于 UI」方向，未引入 Flutter 或任何依赖。
- `platform-key/platform.jks` 若存在为 **AOSP 公开 testkey**，仅用于 MuMu/AOSP 模拟器验证，真机请用 OEM 平台密钥替换；密钥文件不入库。

## 已知限制

- **导航状态**。外部应用在主屏打开高德时，分屏页保留原任务并显示占用提示。「重启到分屏」会结束已确认的唯一主屏任务，可能中断导航。普通重载优先重接已有画面。
- **模拟器标签页**。MuMu 会为获得焦点的任务创建独立标签。本轮转发触摸的测试未再创建高德虚拟屏标签。桌面不控制 Windows 端的历史标签或外部程序。
- **多屏权限**。嵌入依赖系统权限，部分应用仅支持主屏。任务不在虚拟屏或无法确认安全启动时，提示重试或更换应用。
- **车控/媒体真实数据**：依赖实车 ECARX AdaptAPI / TPMS / 高德广播 / MediaSession；模拟器未连接时显示「—」或空态，不伪造数据。
- **主题 Wallpaper 夜间罩层**：预设与自定义壁纸夜间统一叠 40% 黑 + 顶部渐深，不再为每张预设单独维护夜间配色。
- **其它**：Android 12+ 最近任务可见范围受系统限制；Android 9 全局单 resumed，内嵌应用唤醒走虚拟屏栈焦点（不抢主屏）；视频/GIF 壁纸导入沿用应用内文件选择器与规格限制；在线更新/云端应用为占位入口。
