# e03-launcher · 领克 03（E03）纯 Kotlin 车机桌面 v0.7.0

面向 22 款领克 03（E03 车机）的车机 Launcher：**纯 Kotlin 自定义 View / Canvas 渲染**，运行时**零第三方依赖**（仅 Android SDK + Kotlin stdlib），同时兼容 **Android 9（API 28）** 与 **Android 10（API 29）**。

- 工程：`D:\code\project\android\ViniLauncher`（独立工程）
- 包名 / 应用名：`com.e03.launcher` / `E03桌面`
- 版本：`0.7.0`（`versionCode 7`）
- 更新：2026-12-16
- 构建：`compileSdk 29` / `minSdk 28` / `targetSdk 29` / `jvmTarget 1.8` / JDK 17 / Gradle 8.3 / AGP 8.1.0 / Kotlin 1.8.22

v0.7.0 主题：**修 7 条实车/模拟器问题 + 权限补齐**。底部 Dock 高度 108→96 且图标/文字同比缩小；第二页左卡用自建 `VirtualDisplay + TextureView` 镜像内嵌真实高德车机版、右卡同步真实音乐（`MapEmbed`，高德任务被关闭/清空后自动重新拉起）；默认桌面启动强制接管（`HomeGuard`，`IPackageManager.setHomeActivity`）并强制隐藏状态栏（`policy_control` + `StatusBarManager.disable(0xC)`）；最近任务在 Android 12 上补 `ActivityTaskManager.getService().getTaskSnapshot` 真实缩略图并验证锁定/关闭/清空；空态音乐卡优先打开上次真实播放的播放器；设置中心「默认设置」页改为默认桌面 + 权限自检（缺什么给什么入口）；补齐 `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 与 system Manifest 10 项签名权限。

---

## 当前状态

| 项目 | 结果 |
|------|------|
| JVM 单测 | 40 条全部通过（`DeskStateTest` 17 + `PlatformRulesTest` 11 + `Camera360PolicyTest` 4 + `RecentTasksTest` 3 + `LyricsTest` 2 + `SystemPolicyTest` 2 + `MediaSourcesTest` 1） |
| 三变体构建 | `debug` / `release` / `system` 全部 BUILD SUCCESSFUL |
| 包元数据校验 | 三者 `com.e03.launcher`、versionCode 7、minSdk 28、targetSdk 29、compileSdk 29、label `E03桌面`；`release`/`system` 使用 AOSP testkey 平台证书，`system` 另带 `sharedUserId="android.uid.system"`；`debug` 为 Android Debug 证书 |
| v0.7.0 实测（Android 9 / 10 / 12） | 音乐卡/歌词/Dock 迷你媒体走真实 `MediaSession`（播放/暂停 `state 3⇄2`，日志 `E03/Media`；清空后点空态卡优先重开上次播放器）；最近任务 Android 12 走 `ActivityTaskManager.getService().getTaskSnapshot` 真实缩略图，锁定/关闭/清空实测通过；第二页左卡自建 `VirtualDisplay + TextureView` 内嵌真实高德（`E03/NavUI`）右卡真实音乐，高德任务被杀后自动重新拉起；默认桌面强制接管（`isDefault=true`）；状态栏 `policy_control immersive.status=*` + `StatusBarManager.disable(0xC)`（`mDisabled1=0xc`）；Dock 高 96；权限自检页 7 项全绿；`logcat -b crash` 无本应用崩溃 |
| Android 10（API 29，`e03_api29` AVD，`emulator-5554`，1920×1080） | `system` 包 0.7.0-system（uid 1000）：全新安装后默认桌面由 `com.android.launcher3` 强制切到 `com.e03.launcher`；首页/第二页静态占位（无高德）/权限自检/最近任务空态回归通过 |
| Android 9（API 28，`e03_api28` AVD，`emulator-5580`，1920×1080） | `system` 包 0.7.0-system（uid 1000）：首页/第二页静态占位/权限自检回归通过，`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 等权限 granted |
| 模拟器（Android 12 / API 32，x86_64，1600×900 @240dpi） | `emulator-5560` 运行 `system` 包 0.7.0-system（uid 1000），装网易云音乐 / QQ音乐 / 高德车机版完成 7 条需求全流程实测并截图留证 |
| 默认桌面 | v0.7.0 起**启动强制接管**：`emulator-5560` 与两台 AVD 上均为 `com.e03.launcher/.MainActivity`（`isDefault=true`）；设置中心「默认设置」提供开关（`force_default_home`，默认 true）可关闭，原桌面恢复命令见 `docs/验收对照.md` §6 |
| 图一还原 | 全部 UI 为纯 Kotlin Canvas 原创绘制，未复制 cardesk / uni-launcher 源码或资源 |

证据文件清单与步骤见 [docs/验收对照.md](docs/验收对照.md)，截图与校验记录见 `docs/evidence/v0.7.0/`（v0.6.0 及更早证据归档在同名目录）。

---

## 功能一览

| 模块 | 说明 |
|------|------|
| 顶栏 `ShellStatusBar` | 齿轮玻璃圆（设置）、驾驶模式胶囊、右侧自右向左：`时间` · `电量% + 电池` · `WiFi` · `气温° + 太阳` · `城市` · `定位`；下方 `PageDotsView` 两页胶囊（激活青色长条，可点击切页） |
| 场景页（页 0） | 居中日期/大时钟/三行真实歌词（上一句/当前句/下一句，当前句按行时间高亮；无会话时不画模拟歌词）、右上天气；底部五卡：快捷应用（真实图标 4 格）· 音乐（来源/封面/歌名/心形/播放，空态可点击打开）· 快捷车控 · 胎压（TPMS 或「—」）· 续航（AdaptAPI 或「—」） |
| 导航页（页 1） | 左地图大卡（已装高德且 `system` 包时用自建 `VirtualDisplay + TextureView` **内嵌真实高德车机版画面**，可触摸、翻页往返保留、任务被关闭/清空后自动重新拉起；无高德或普通包时回退「未在导航」+「打开高德地图」按钮 + 静态底图）、右媒体大卡（来源/封面/歌名/三行歌词/进度条/上一首·播放·下一首，空态可点开播放器） |
| 底部 Dock（96 高通栏，v0.7.0 降高） | 返回 · 主页 · 应用 · **后台管理** · 360（直接调原车 360）· 迷你媒体（真实封面/曲名/歌手/进度/**上一首·播放·下一首**）· 电源 · 主驾温度组 · 风量 · 副驾温度组 · 前除霜 · 两个快捷位；图标/文字/进度条同比缩小 |
| 最近任务（后台管理） | 真实任务列表、真实应用图标与名称、**真实任务快照缩略图**（API 28 `IActivityManager` / API 29+ `IActivityTaskManager`）、运行内存条、点击切回前台、单条关闭、锁定/清空（`IActivityManager.removeTask` 真实移除并回显「已关闭 / 已清理 N 个」）、空态/无权限/不支持降级；支持 Home 双击打开/自测 |
| 应用管理 | 真实已安装应用列表（6×2 宫格、真实图标/名称/包名）、名称或包名搜索、点击启动；从 Dock 快捷位打开抽屉即为该槽位选应用（持久化 `dock_quick_apps`） |
| 真实媒体 | `MediaSession` + 网易云定向按键 + QQ 车机版广播/URI；场景/导航/Dock 同步真实数据与封面；**无会话时显示「暂无播放 / 未连接播放器」并点击打开播放器（优先正在播放 → 上次播放 `last_media_pkg` → 当前会话 → 媒体源列表）**；9 个固定媒体源、默认源下拉、启动后自动播放；内置歌词或联网歌词兜底；普通包缺 `MEDIA_CONTENT_CONTROL` 时启动一次性引导通知使用权 |
| 默认桌面与状态栏 | 启动自动强制设为默认 HOME（`HomeGuard`：`IPackageManager.setHomeActivity` 两级反射 + `replacePreferredActivity` 兜底，设置页可关 `force_default_home`）；默认强制隐藏状态栏（`policy_control immersive.status=*` + `StatusBarManager.disable(0xC)`，`hide_status` 默认 true） |
| 实时数据 | 高德车机标准广播、定位+网络天气、ECARX AdaptAPI 空调/360/驾驶模式写入与传感器读取、TPMS 四轮胎压；**未连接实车时数值显示「—」并标注来源，不伪造数据** |
| 后台与自启 | 前台服务保活 + 可开关的桌面开机启动 + 语音键/方控增强 + Home 双击最近任务 + 方控仪表桥（探测/状态） |
| 空调页 | 主/副驾温环（16.0–31.0）、风量 7 档 + 最大风量、A/C/AUTO/内循环/SYNC/前后除霜、座椅、7 种吹风模式；写入按 cardesk 口径修正风量/循环/SYNC/BLOWING |
| 设置中心 | 双栏 Canvas 设置：启动与开机、按键增强、方控仪表、自动任务、媒体源、日夜模式、**壁纸**、歌词、双画中画、Dock 与导航栏、弹窗与浮层、**局域网传输（真 HTTP 文件服务）**、云端应用、在线更新、氛围灯、360 环影、启停控制、**车辆信息（车控通道 / 行驶数据 / 空调 / 驾驶模式）**、**自动热点**、**ADB 调试**、**原厂设置**、**默认设置（默认桌面 + 权限自检）**、**系统诊断**、**重启车机**、**诊断日志**、关于；未接入入口显示占位页 |
| 壁纸 | 9 张预设风景（随日夜换色调）、默认日夜壁纸、自定义静态日/夜图、视频壁纸日/夜、预设轮播（15 秒 / 30 秒 / 1 分钟 / 5 分钟）、在线壁纸库（下载 → 校验 → 设为日间 / 夜间） |

通用交互：左右滑翻页（y∈[84,984] 设计带内，2 页不循环；第二页内嵌地图区域不拦截横滑，留给高德拖地图，翻页走右侧媒体卡 / 顶部胶囊 / Dock 主页）、胶囊点击切页、浮层打开时禁用翻页、返回键「先关浮层→再回场景页→场景页不退出」、HOME 键「关浮层并回场景页」、1 秒 ticker 推进媒体进度与时钟。

细节（设计坐标、命中区、状态机、平台口径、Prefs 键、最近任务接口）见 [docs/接口文档.md](docs/接口文档.md)。

---

## 快速开始

前置：JDK 17、Android SDK（`platforms/android-29` 等）。`local.properties` 中的 `sdk.dir` 不进仓库，换机后请新建。

```bash
# 单测（纯 JVM，40 条）
./gradlew :app:testDebugUnitTest --offline

# 三变体构建
./gradlew :app:assembleDebug --offline
./gradlew :app:assembleRelease --offline
./gradlew :app:assembleSystem --offline

# 带真实平台密钥构建 system（密钥目录内放 platform.jks，默认 alias/password = platform）
./gradlew :app:assembleSystem -PplatformKeyDir="D:/keys/e03" --offline
# 或使用环境变量 PLATFORM_KEY_DIR，或放到仓库根 platform-key/platform.jks（已在 .gitignore）
./gradlew :app:assembleSystem -PplatformKeyAlias=xxx -PplatformKeyPassword=xxx --offline
```

### MuMu 模拟器（Android 12 / API 32）

MuMu 平台证书为 AOSP testkey，仓库根 `platform-key/platform.jks` 即该公开测试密钥（已忽略不入库，见 `docs/配置.md` §3）。MuMu 上通过 `adb -s 127.0.0.1:16384` 连接：

```bash
adb connect 127.0.0.1:16384
adb -s 127.0.0.1:16384 install -r app/build/outputs/apk/system/app-system.apk
adb -s 127.0.0.1:16384 shell am start -W -n com.e03.launcher/.MainActivity
```

> 安装 `system` 包后 `userId=1000`、`REAL_GET_TASKS: granted=true`，最近任务可用；仅想体验 UI 也可装 `debug` 包（最近任务会降级）。
> MuMu 模拟器管理器当前无 Android 9/10 镜像：`minSdk 28` 的包直接在 Android 12 镜像运行；**Android 9 / Android 10 兼容性由 `e03_api28` / `e03_api29` AVD 验证**（见下）。

### Android Studio AVD（Android 9 / 10）

```bash
# Android 9（e03_api28，API 28，AOSP default 镜像，平台证书 = AOSP testkey）
emulator -avd e03_api28 -port 5580 -no-snapshot -no-boot-anim -no-audio -no-window -gpu swiftshader_indirect -memory 3072
adb -s emulator-5580 install -r app/build/outputs/apk/system/app-system.apk
adb -s emulator-5580 shell am start -W -n com.e03.launcher/.MainActivity

# Android 10（e03_api29，API 29，AOSP default 镜像，平台证书 = AOSP testkey）
emulator -avd e03_api29 -port 5554 -no-snapshot -no-boot-anim -no-audio -no-window -gpu swiftshader_indirect -memory 3072
adb -s emulator-5554 install -r app/build/outputs/apk/system/app-system.apk
```

> 两台 AVD 必须用 **`default`（AOSP）镜像**：其平台证书就是 AOSP testkey，`system` 包可直接装出 `uid 1000` 并拿到 `REAL_GET_TASKS` / `REMOVE_TASKS` / `MEDIA_CONTENT_CONTROL`，最近任务与真实媒体才能验证。
> `Google APIs` / `Google Play` 镜像证书不是 testkey，会报 `INSTALL_FAILED_SHARED_USER_INCOMPATIBLE`，只能装 `debug` 包。
> **端口占用坑**：MuMu 常占用 5556 / 5560（控制台）与 5557 / 5561（adb），AVD 撞端口时能启动但 `adb` 一直看不到设备；换 `-port 5580` 之类空闲端口即可（`emulator -list-avds`、`Get-NetTCPConnection -LocalPort 5556` 可自查）。

车机/模拟器安装辅助：`tools/install_device.sh [--serial <adb序列号>] [--set-home] [apk路径]`（默认 `app/build/outputs/apk/system/app-system.apk`；`--set-home` 才会修改默认桌面）。

---

## 目录结构

```
e03-launcher/
├─ build.gradle.kts / settings.gradle.kts / gradle.properties
├─ version.properties（versionCode / versionName 单一来源）
├─ local.properties（不入库）
├─ platform-key/platform.jks（AOSP testkey，已忽略不入库）
├─ gradlew / gradlew.bat / gradle/wrapper/
├─ tools/install_device.sh
├─ app/
│  ├─ build.gradle.kts（三 buildType、平台签名配置、回落告警）
│  └─ src/
│     ├─ main/AndroidManifest.xml（HOME+LAUNCHER+DEFAULT、singleTask、landscape、service、4 项任务权限、REQUEST_IGNORE_BATTERY_OPTIMIZATIONS）
│     ├─ system/AndroidManifest.xml（sharedUserId=android.uid.system + 状态栏/输入/网络/诊断系统权限）
│     ├─ main/res/（strings/colors/styles/ic_launcher.xml，纯 XML 无位图）
│     ├─ main/kotlin/com/e03/launcher/
│     │  ├─ MainActivity.kt
│     │  ├─ core/（Design、Palette、DeskState、PlatformProfile、Prefs、RecentTasks、HomeGuard、SystemPolicy、
│     │  │        Wallpapers/CustomWallpaper/VideoWallpaper/VideoSpec/VideoProbe/WallpaperCarousel、
│     │  │        wallpaperstore/WallpaperStore、SystemOps、SystemSettingsCatalog、
│     │  │        HotspotController、AdbBridge/AdbDebug/AdbAutoStart、log/、net/LanServer、
│     │  │        key/、live/、media/）
│     │  ├─ service/LauncherBackendService.kt（前台保活 + 方控/360/媒体桥）
│     │  └─ ui/（Ui、Icons、AppIcons、CarTop、LauncherView、
│     │          widget/BackgroundView、MapEmbed、WallpaperRenderer、VideoFrameLuma、
│     │          shell/ShellStatusBar、PageDotsView、DockBarView、
│     │          pages/ScenePage、NavPage、DrawerPage、RecentsPage、ClimatePage、
│     │                LibraryPickerPage、SettingsCenter、MockMap）
│     └─ test/java/com/e03/launcher/core/（DeskStateTest、PlatformRulesTest、RecentTasksTest、NewFeaturesTest 共 7 个测试类 40 条）
├─ docs/（README、配置.md、接口文档.md、调研案例.md、验收对照.md、evidence/v0.1.0..v0.7.0）
├─ README.md / CHANGELOG.md
```

---

## 关键配置速查

| 配置 | 值 | 位置 |
|------|----|------|
| applicationId / namespace | `com.e03.launcher` | `app/build.gradle.kts` |
| compileSdk / minSdk / targetSdk | 29 / 28 / 29 | `app/build.gradle.kts` |
| Java / Kotlin 目标 | Java 8 / `jvmTarget = "1.8"` | `app/build.gradle.kts` |
| JDK | 17（`org.gradle.java.home`） | `gradle.properties` |
| Gradle / AGP / Kotlin | 8.3 / 8.1.0 / 1.8.22 | wrapper / `build.gradle.kts` |
| 版本 | `0.7.0` / `7` | `version.properties` |
| 平台密钥 | `-PplatformKeyDir` > `PLATFORM_KEY_DIR` > `platform-key/platform.jks`；alias/password 默认 `platform`；缺失回落 debug 并告警 | `app/build.gradle.kts` |
| 平台密钥文件 | `platform-key/platform.jks`（AOSP testkey，alias/password `platform`，SHA-256 `c8a2e9bc…192ab8`，公开测试密钥） | 本机文件，不入库 |
| system 变体 | `initWith(release)` + `versionNameSuffix="-system"` + `src/system/AndroidManifest.xml` | `app/build.gradle.kts` |
| 任务权限 | `GET_TASKS` / `REAL_GET_TASKS` / `REMOVE_TASKS` / `REORDER_TASKS` | `app/src/main/AndroidManifest.xml` |
| system 特权权限（v0.7.0） | 新增 `CHANGE_NETWORK_STATE`、`INJECT_EVENTS`、`INTERNAL_SYSTEM_WINDOW`、`STATUS_BAR_SERVICE`、`STATUS_BAR`、`EXPAND_STATUS_BAR`、`SET_APPOP`、`READ_LOGS`、`MANAGE_USB` | `app/src/system/AndroidManifest.xml` |
| 运行时依赖 | 无（仅 `testImplementation junit:4.13.2`） | `app/build.gradle.kts` |

每一项配置的完整说明见 [docs/配置.md](docs/配置.md)。

---

## 文档

| 文档 | 内容 |
|------|------|
| [docs/README.md](docs/README.md) | 文档索引、证据清单（v0.1.0..v0.7.0）、已交付/未交付范围 |
| [docs/配置.md](docs/配置.md) | 每个配置分节：SDK/Gradle/JDK、平台签名密钥（含 AOSP testkey）、构建变体与命令、平台识别与覆盖、MuMu 与 AVD 模拟器（含 AOSP default 镜像与端口占用坑）、Manifest 与权限、依赖、发版步骤 |
| [docs/接口文档.md](docs/接口文档.md) | 分层结构、2 页 + Dock + 浮层 + 最近任务 + 设置中心的坐标与命中区、手势/按键语义、状态模型、HomeGuard / SystemPolicy / MapEmbed / RecentTasks（含任务快照转换）、平台接口、壁纸与系统能力接口、局域网服务、Prefs、后台服务 |
| [docs/调研案例.md](docs/调研案例.md) | E03 打包配置结论 + 60 个 GitHub 调研项目 + 历轮补充参考（图一 LynkDesk/cardesk、最近任务与平台签名、v0.5.0 壁纸/热点/ADB、v0.6.0 媒体/最近任务/LAN、v0.7.0 Dock/默认桌面/内嵌高德/状态栏）+ 横向取舍 + 许可声明 |
| [docs/验收对照.md](docs/验收对照.md) | 需求逐条对照（v0.7.0 七条 + 权限）、自动化检查、v0.7.0 实测（音乐/任务/第二页/默认桌面/状态栏/Dock/权限）、历轮实测轨迹、debug 降级、API 29 / API 28 AVD 兼容轨迹、真机验收清单、已修复问题、已知限制 |
| [CHANGELOG.md](CHANGELOG.md) | 版本变更记录 |

---

## 独立实现与参考声明

- **参考图一（LynkDesk 车控桌面，`com.lynkdesk`）** 为本轮 UI 目标；**`D:\code\android\cardesk`**（Kotlin 原生桌面）与图一同源。本工程借鉴其桌面形态（场景/导航两页、通栏 Dock、玻璃卡 `Glass.card` 观感、最近任务逻辑）与工程方式（纯 Kotlin、策略层与 UI 层解耦、`dpi + 长边` 平台识别、`1920×1080` 设计缩放、`system` buildType + `src/system` Manifest 平台签名打包）。cardesk 采用 PolyForm Noncommercial 许可并带署名要求；**本工程全部 UI 与逻辑为独立编写的纯 Kotlin Canvas 实现，未复制其源码、图片或字体资源**。
- **`D:\code\android\uni-launcher`**（Flutter 桌面，820A 平台）：仅参考其页面结构/视觉方向（场景首页、导航组合页、应用抽屉、气候页、设置面板、底部 Dock、最近任务思路）与「后台独立于 UI」的方向；其许可要求署名 **UNI桌面 (UNI Launcher) — https://github.com/flzyup/uni-launcher**；**本工程未复制其源码、资源，也未引入 Flutter 或其任何依赖**。
- 最近任务读取/切回/关闭使用 Android 公开框架 API（`ActivityManager.getRecentTasks` / `moveTaskToFront` / `removeTask` 及 `IActivityManager` 反射兜底），不引入任何第三方库。
- `platform-key/platform.jks` 为 **AOSP 公开 testkey**（DN `CN=Android, O=Android, C=US`，不是 Google 或任何 OEM 的生产密钥），仅用于 MuMu/AOSP 风格模拟器与 E03 平台签名口径的本地验证；密钥文件不入库；真机请用 `-PplatformKeyDir` 指向 OEM 平台密钥。`system`/`release` 在未配置平台密钥时回落 debug 签名并输出告警，此类包**仅限模拟器验证，不可用于真实车机**。
- 文档 [docs/调研案例.md](docs/调研案例.md) 中列出的开源项目仅作为调研与结论依据，不构成代码来源或依赖。

---

## 已知限制（v0.7.0 范围外）

- 第二页内嵌高德（`MapEmbed`）依赖已安装高德车机版（优先真车诊断包 `com.autonavi.amapautp.yh`，其次 `com.autonavi.amapauto`，`MainMapActivity` 全名 `com.autonavi.amapauto.MainMapActivity`）与 `system` 包（uid 1000 + `INJECT_EVENTS`）：自建 `VirtualDisplay` + `TextureView` 镜像，API 32 触摸走 `InputManager.injectInputEvent` + `setDisplayId`，API 28/29 优先 `createInputForwarder`；未装高德 / 普通包建屏失败时回退原静态占位 + 「打开高德地图」按钮。高德任务被最近任务关闭/清空后，再切回导航页或收起浮层会自动重新拉起；高德自身升级若改包名或主 Activity 类名需同步 `MapEmbed`。
- 默认桌面强制接管（`HomeGuard`，`force_default_home` 默认 true）启动时会把本桌面设为系统默认 HOME；需要还原原桌面时关闭设置页开关后执行 `cmd package set-home-activity <原桌面组件>`。普通 `debug` 包无权限时如实失败并走 `RoleManager` / 系统设置页降级。
- 隐藏状态栏默认开启（`hide_status` 默认 true）：同时写 `policy_control immersive.status=*` 与反射 `StatusBarManager.disable(0xC)`（需 system 权限 `STATUS_BAR_SERVICE` / `WRITE_SECURE_SETTINGS`）；个别深度定制 ROM 可能对第三方应用忽略 `disable`，以实车为准。
- Dock 高度为 96 设计像素（原 108），v0.7.0 按截图红框调整的是**底部 Dock**，顶部 `ShellStatusBar` 仍为 84。
- 内嵌高德运行在独立虚拟屏上：触摸注入后需要 `restoreLauncherFocus` 把系统焦点抢回主屏；如果车机系统对 `setFocusedTask/setFocusedRootTask` 限制不同，焦点回收效果需实车验证。
- 360 画面由原车 AVM/PAC 窗口显示：桌面假 360 页已删除，Dock 360 键直接调原车 360；无车控时只提示，不画模拟全景。车机挡位只通过 `CarSignalManager` 反射读取，模拟器用“模拟挡位/模拟雷达”验证策略。
- 车辆数据（续航 / 燃料 / 总里程 / 空调 / 驾驶模式）依赖 ECARX AdaptAPI，胎压依赖 TPMS 通道；模拟器无该 SDK，**所有数值显示「—」并标注来源**，不伪造。真车接入后自动转为实测值。空调页在未连接实车时只改本地状态（页面底部如实提示）。
- 媒体控制依赖播放器发布 `MediaSession`：模拟器自带音乐不发布会话，需安装 QQ 音乐车机版 / 网易云音乐等；无会话时卡片显示「暂无播放 / 未连接播放器」，点击打开已配置播放器。`system` 包才能用 `MediaSessionManager.getActiveSessions(null)` 读取全部会话，debug 包需手动授予通知使用权。
- 最近任务缩略图走隐藏 API：Android 10+ 为 `HardwareBuffer.createFromGraphicBuffer` + `Bitmap.wrapHardwareBuffer`，Android 9 为 `Bitmap.createHardwareBitmap`；个别 ROM 拦截或任务无快照时退回应用图标（`E03/Recent` 日志会写明原因）。
- 按键增强依赖车机 OEM 按键广播与 `com.ecarx.xui.adaptapi.input.Input` 反射；模拟器 Input 不可用时显示不可用，Home 双击兜底与设置页自测可用。
- 方控仪表为原车 MediaCenter 桥的精简反射实现；无权限/SDK 时显示不可用。隐藏原车状态栏/Dock、ADB 开关、热点开关、重启车机均需 `system` 包（平台签名 + uid 1000），普通 debug 包显示不可用或如实失败。
- 视频壁纸经系统文件选择器导入后的播放未在本轮模拟器验证（第三方桌面镜像下选择器自动化不稳定）；导入按钮已确认拉起系统选择器，规格判定与播放逻辑为上一版既有代码。
- 在线壁纸依赖公网 R2 清单（`file.chuxi.bid`）；下载慢或断网时浮层显示失败原因，不影响本地壁纸。
- `LauncherBackendService` 为前台保活服务并支持桌面开机启动开关；`BootReceiver` 在真实车机是否收到广播需实车验证。歌词联网兜底按歌名/歌手请求公开接口，无网络时保留“暂无歌词”。
- 最近任务在 Android 10+ 依赖 `REAL_GET_TASKS`（需系统签名 / uid 1000）：`debug`/`release` 普通包在无权限时优雅降级（空列表或「无权限」文案）；Android 12+ 系统对最近任务可见范围更严格，列表可能少于系统总任务数。
- 局域网传输为极简 HTTP/1.1（`GET /`、`GET /f/<name>`、`PUT /u/<name>`），无鉴权、无断点续传，只在本机热点/同一局域网内使用；文件写在应用外部私有目录 `Android/data/com.e03.launcher/files/LanTransfer`。
- Google APIs / Google Play 镜像 AVD 不能安装 `system` 包（平台证书非 AOSP testkey），Android 9/10 车载身份（uid 1000）请用 `default`（AOSP）镜像或实车验收。
- 真机安装（平台签名 + `sharedUserId` 生效、默认桌面、车机横屏/沉浸式表现）需使用你的平台密钥构建 `system` 包后在实车验收，清单见 [docs/验收对照.md](docs/验收对照.md) §6。
