# e03-launcher · 领克 03（E03）纯 Kotlin 车机桌面 v0.2.0

面向 22 款领克 03（E03 车机）的车机 Launcher：**纯 Kotlin 自定义 View / Canvas 渲染**，运行时**零第三方依赖**（仅 Android SDK + Kotlin stdlib），同时兼容 **Android 9（API 28）** 与 **Android 10（API 29）**。

- 工程：`D:\code\android\e03-launcher`（独立工程）
- 包名 / 应用名：`com.e03.launcher` / `E03桌面`
- 版本：`0.3.0`（`versionCode 3`）
- 更新：2026-12-15
- 构建：`compileSdk 29` / `minSdk 28` / `targetSdk 29` / `jvmTarget 1.8` / JDK 17 / Gradle 8.3 / AGP 8.1.0 / Kotlin 1.8.22

v0.3.0 主题：**在 v0.2.0 桌面形态上接入真实系统能力**：已安装应用搜索/启动、标准 `MediaSession` 读取与控制、前台保活 + 开机自启、高德导航广播、定位 + 网络天气、ECARX AdaptAPI 车控桥（探测失败按来源降级）。不复制 PiP / ActivityView / VirtualDisplay 相关代码；MuMu（Android 12 / API 32）以平台签名 `system` 包实测真实应用启动、媒体播放暂停、最近任务与三页 UI，API 29 / API 28 AVD 回归无崩溃。

---

## 当前状态

| 项目 | 结果 |
|------|------|
| JVM 单测 | 30 条全部通过（`DeskStateTest` 16 + `PlatformRulesTest` 11 + `RecentTasksTest` 3） |
| 三变体构建 | `debug` / `release` / `system` 全部 BUILD SUCCESSFUL |
| 包元数据校验 | 三者 `com.e03.launcher`、versionCode 3、minSdk 28、targetSdk 29、compileSdk 29、label `E03桌面`；`release`/`system` 使用 AOSP testkey 平台证书，`system` 另带 `sharedUserId="android.uid.system"`；`debug` 为 Android Debug 证书 |
| 真实系统能力 | MuMu 实测：已安装应用搜索/启动（打开网易云音乐成功）、`MediaSession` 读取真实歌曲/封面并成功下发暂停/恢复、最近任务 3 条真实任务、前台服务运行中、天气定位联网返回 `广州市 · 多云 · 空气良`；设置面板展示各数据源与媒体授权状态 |
| MuMu 模拟器（Android 12 / API 32，x86_64，1600×900 @240dpi） | 安装 `system` APK 后 `userId=1000`、`sharedUser=android.uid.system`、`REAL_GET_TASKS: granted=true`；场景/导航/360 三页、胶囊/滑动切页、抽屉、空调（SYNC/调温联动 Dock）、设置（日/夜）、Dock 全部控件、**最近任务全流程（6 条真实任务 → 锁定 → 清空保留锁定 → 单条关闭 → 空态）** 全部实测通过并截图留证 |
| Android 10（API 29，`e03_api29` AVD，`emulator-5554`） | debug 包场景页渲染一致、最近任务优雅降级「0 个 / 暂无最近任务」，无崩溃 |
| Android 9（API 28，`e03_api28` AVD，调试用 `emulator-5556` 后已关闭） | debug 包场景页渲染一致、最近任务优雅降级，无崩溃 |
| 默认桌面 | **未修改**：MuMu 默认桌面仍为 `com.lynkdesk/.launcher.MainActivity`（验证前后已核对） |
| 图一还原 | 全部 UI 为纯 Kotlin Canvas 原创绘制，未复制 cardesk / uni-launcher 源码或资源 |

证据文件清单与步骤见 [docs/验收对照.md](docs/验收对照.md)，截图与校验记录见 `docs/evidence/v0.3.0/`（v0.2.0 / v0.1.0 证据归档在同名目录）。

---

## 功能一览

| 模块 | 说明 |
|------|------|
| 顶栏 `ShellStatusBar` | 齿轮玻璃圆（设置）、驾驶模式胶囊、右侧自右向左：`时间` · `电量% + 电池` · `WiFi` · `气温° + 太阳` · `城市` · `定位`；下方 `PageDotsView` 三页胶囊（激活青色长条，可点击切页） |
| 场景页（页 0，对照图一） | 居中日期/大时钟/歌词双行（当前行按进度逐字青色高亮）、右上天气（19° + 圆环 + 广州市·晴·空气良 + 海拔 800m）；底部五卡：快捷应用（4 格）· 音乐（来源/封面/歌名/心形/播放）· 快捷车控（主驾加热/通风/最大风量）· 胎压（俯视车模 + 四角 kPa）· 续航（386 km + 油量条） |
| 导航页（页 1） | 左地图大卡（模拟地图 + 转向指令浮层 + 三车道提示 + 剩余里程/到达胶囊）、右媒体大卡（来源/封面/歌名/双行歌词进度高亮/进度条/上一首·播放·下一首） |
| 360 页（页 2） | 左 2×2 四路模拟全景画面（前/后/左/右，引导线，中央俯视车模）；右车辆状态卡（四轮胎压、纵向车模、6 项统计、燃料剩余行） |
| 底部 Dock（108 高通栏） | 返回 · 主页 · 应用（3×3 圆点）· **后台管理（最近任务）** · 360 · 迷你媒体（封面/曲名/歌手/进度/播放）· 电源 · 主驾温度组（−/数值/+）· 风量 · 副驾温度组 · 前除霜 · 两个快捷位 |
| 最近任务（后台管理） | 真实任务列表（最多 12 个，4 列）、真实应用图标与名称、运行内存条、点击切回前台、单条「关闭任务」、`锁定/已锁定`（清空时保留）、「清空」、空态/无权限/不支持 三种状态文案；无权限/普通签名优雅降级不崩溃 |
| 应用管理 | 真实已安装应用列表（6×2 宫格、真实图标/名称/包名）、名称或包名搜索、点击启动；查询不到时才保留模拟应用兜底 |
| 真实媒体 | `MediaSession` / 通知使用权读取真实播放器歌名、歌手、封面、进度与播放状态；场景/导航/Dock 同步真实数据，控制键下发到播放器；未授权或无会话时回落到本地模拟媒体 |
| 实时数据 | 高德车机标准广播解析导航引导与日夜；定位 + open-meteo 天气与空气质量；ECARX AdaptAPI 字符串反射读续航/油量/里程并下发空调写入，探测失败显示“模拟”来源 |
| 后台与自启 | `LauncherBackendService` 前台保活 + `BootReceiver` 开机拉起；设置面板可打开通知使用权页面 |
| 空调页 | 玻璃化主副驾温度表盘（16.0–30.0，步进 0.5）、风量 7 档柱、A/C / AUTO / 内循环 / SYNC / 前除霜 / 后除霜、主驾加热/通风（互斥 0–3）、副驾加热、整机断电置灰 |
| 设置面板 | 日间/夜间主题、平台覆盖（自动/E03/820A）、系统信息（系统版本/ABI/屏幕/设计缩放/平台签名/系统 UID/默认桌面/版本/后台服务） |
| 背景 | `BackgroundView` 天空渐变 + 青绿柔光 + 日月 + 四层山峦，随主题切换 |

通用交互：左右滑循环翻页（y∈[84,972] 设计带内）、胶囊点击切页、浮层打开时禁用翻页、返回键「先关浮层→再回场景页→场景页不退出」、HOME 键「关浮层并回场景页」、1 秒 ticker 推进媒体进度与时钟。

细节（设计坐标、命中区、状态机、平台口径、Prefs 键、最近任务接口）见 [docs/接口文档.md](docs/接口文档.md)。

---

## 快速开始

前置：JDK 17、Android SDK（`platforms/android-29` 等）。`local.properties` 中的 `sdk.dir` 不进仓库，换机后请新建。

```bash
# 单测（纯 JVM，30 条）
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
# Android 9（e03_api28，API 28）
emulator -avd e03_api28 -port 5556 -no-snapshot -no-boot-anim -no-audio -no-window -gpu swiftshader_indirect -memory 3072
adb -s emulator-5556 install -r app/build/outputs/apk/debug/app-debug.apk
adb -s emulator-5556 shell am start -W -n com.e03.launcher/.MainActivity

# Android 10（e03_api29，API 29）
emulator -avd e03_api29 -port 5560 -no-snapshot -no-boot-anim -no-audio -no-window -gpu swiftshader_indirect -memory 3072
adb -s emulator-5560 install -r app/build/outputs/apk/debug/app-debug.apk
```

> Google APIs 镜像的平台证书不是 AOSP testkey，`system` 包安装会报 `INSTALL_FAILED_SHARED_USER_INCOMPATIBLE`，故这两个 AVD 用 debug 包验证 UI 与最近任务降级。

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
│     ├─ main/AndroidManifest.xml（HOME+LAUNCHER+DEFAULT、singleTask、landscape、service、4 项任务权限）
│     ├─ system/AndroidManifest.xml（sharedUserId=android.uid.system）
│     ├─ main/res/（strings/colors/styles/ic_launcher.xml，纯 XML 无位图）
│     ├─ main/kotlin/com/e03/launcher/
│     │  ├─ MainActivity.kt
│     │  ├─ core/（Design、Palette、DeskState、PlatformProfile、Prefs、RecentTasks）
│     │  ├─ service/LauncherBackendService.kt（空壳）
│     │  └─ ui/（Ui、Icons、AppIcons、CarTop、LauncherView、widget/BackgroundView、
│     │          shell/ShellStatusBar、PageDotsView、DockBarView、
│     │          pages/ScenePage、NavPage、PanoPage、DrawerPage、RecentsPage、
│     │                ClimatePage、SettingsPanel、MockMap）
│     └─ test/java/com/e03/launcher/core/（DeskStateTest、PlatformRulesTest、RecentTasksTest）
├─ docs/（README、配置.md、接口文档.md、调研案例.md、验收对照.md、evidence/v0.1.0、evidence/v0.2.0）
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
| 版本 | `0.3.0` / `3` | `version.properties` |
| 平台密钥 | `-PplatformKeyDir` > `PLATFORM_KEY_DIR` > `platform-key/platform.jks`；alias/password 默认 `platform`；缺失回落 debug 并告警 | `app/build.gradle.kts` |
| 平台密钥文件 | `platform-key/platform.jks`（AOSP testkey，alias/password `platform`，SHA-256 `c8a2e9bc…192ab8`，公开测试密钥） | 本机文件，不入库 |
| system 变体 | `initWith(release)` + `versionNameSuffix="-system"` + `src/system/AndroidManifest.xml` | `app/build.gradle.kts` |
| 任务权限 | `GET_TASKS` / `REAL_GET_TASKS` / `REMOVE_TASKS` / `REORDER_TASKS` | `app/src/main/AndroidManifest.xml` |
| 运行时依赖 | 无（仅 `testImplementation junit:4.13.2`） | `app/build.gradle.kts` |

每一项配置的完整说明见 [docs/配置.md](docs/配置.md)。

---

## 文档

| 文档 | 内容 |
|------|------|
| [docs/README.md](docs/README.md) | 文档索引、证据清单（v0.1.0 / v0.2.0）、已交付/未交付范围 |
| [docs/配置.md](docs/配置.md) | 每个配置分节：SDK/Gradle/JDK、平台签名密钥（含 AOSP testkey）、构建变体与命令、平台识别与覆盖、MuMu 与 AVD 模拟器、Manifest 与权限、依赖、发版步骤 |
| [docs/接口文档.md](docs/接口文档.md) | 分层结构、3 页 + Dock + 浮层 + 最近任务的坐标与命中区、手势/按键语义、状态模型、最近任务接口、平台接口、Prefs、后台服务 |
| [docs/调研案例.md](docs/调研案例.md) | E03 打包配置结论 + 60 个 GitHub 调研项目 + 本轮补充参考（图一 LynkDesk/cardesk、最近任务与平台签名实践）+ 横向取舍 + 许可声明 |
| [docs/验收对照.md](docs/验收对照.md) | 需求逐条对照、自动化检查、MuMu Android 12 实测轨迹、debug 降级、API 29 / API 28 AVD 兼容轨迹、真机验收清单、已修复问题、已知限制 |
| [CHANGELOG.md](CHANGELOG.md) | 版本变更记录 |

---

## 独立实现与参考声明

- **参考图一（LynkDesk 车控桌面，`com.lynkdesk`）** 为本轮 UI 目标；**`D:\code\android\cardesk`**（Kotlin 原生桌面）与图一同源。本工程借鉴其桌面形态（三页场景/导航/360、通栏 Dock、玻璃卡 `Glass.card` 观感、最近任务逻辑）与工程方式（纯 Kotlin、策略层与 UI 层解耦、`dpi + 长边` 平台识别、`1920×1080` 设计缩放、`system` buildType + `src/system` Manifest 平台签名打包）。cardesk 采用 PolyForm Noncommercial 许可并带署名要求；**本工程全部 UI 与逻辑为独立编写的纯 Kotlin Canvas 实现，未复制其源码、图片或字体资源**。
- **`D:\code\android\uni-launcher`**（Flutter 桌面，820A 平台）：仅参考其页面结构/视觉方向（场景首页、导航组合页、应用抽屉、气候页、设置面板、底部 Dock、最近任务思路）与「后台独立于 UI」的方向；其许可要求署名 **UNI桌面 (UNI Launcher) — https://github.com/flzyup/uni-launcher**；**本工程未复制其源码、资源，也未引入 Flutter 或其任何依赖**。
- 最近任务读取/切回/关闭使用 Android 公开框架 API（`ActivityManager.getRecentTasks` / `moveTaskToFront` / `removeTask` 及 `IActivityManager` 反射兜底），不引入任何第三方库。
- `platform-key/platform.jks` 为 **AOSP 公开 testkey**（DN `CN=Android, O=Android, C=US`，不是 Google 或任何 OEM 的生产密钥），仅用于 MuMu/AOSP 风格模拟器与 E03 平台签名口径的本地验证；密钥文件不入库；真机请用 `-PplatformKeyDir` 指向 OEM 平台密钥。`system`/`release` 在未配置平台密钥时回落 debug 签名并输出告警，此类包**仅限模拟器验证，不可用于真实车机**。
- 文档 [docs/调研案例.md](docs/调研案例.md) 中列出的开源项目仅作为调研与结论依据，不构成代码来源或依赖。

---

## 已知限制（v0.2.0 范围外）

- 360 画面仍为本地模拟（`MockMap` / `PanoPage`）；车辆数据中只有 ECARX AdaptAPI 实际读到的续航/油量/里程会覆盖模拟值，其余字段及未探测到网关时仍为本地模拟，不代表实车状态。
- 应用抽屉为真实已安装应用与真实启动；快捷应用卡同步前 4 个已安装应用，查询不到应用时回落到本地模拟列表。
- `LauncherBackendService` 为前台保活服务并支持开机自启；媒体 / 导航 / 天气 / 车控桥接按权限与设备能力降级，设置面板显示实际数据来源。
- 最近任务在 Android 10+ 依赖 `REAL_GET_TASKS`（需系统签名 / uid 1000）：`debug`/`release` 普通包在无权限时优雅降级（空列表或「无权限」文案）；MuMu（Android 12）的 `debug` 包实测返回可见的 1 条任务且无崩溃；Android 12+ 系统对最近任务可见范围更严格，列表可能少于系统总任务数。
- Google APIs 镜像 AVD 不能安装 `system` 包（平台证书非 AOSP testkey），Android 9/10 车载身份（uid 1000）请用 AOSP testkey 风格系统镜像或实车验收。
- 真机安装（平台签名 + `sharedUserId` 生效、默认桌面、车机横屏/沉浸式表现）需使用你的平台密钥构建 `system` 包后在实车验收，清单见 [docs/验收对照.md](docs/验收对照.md) §6。
