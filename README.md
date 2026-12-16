# e03-launcher · 领克 03（E03）纯 Kotlin 车机桌面 v0.13.0

面向 22 款领克 03（E03 车机）的车机 Launcher：**纯 Kotlin 自定义 View / Canvas 渲染**，运行时**零第三方依赖**（仅 Android SDK + Kotlin stdlib），兼容 **Android 9（API 28）** 与 **Android 10（API 29）**。

- 包名 / 应用名：`com.e03.launcher` / `E03桌面`
- 版本：`0.13.0`（`versionCode 13`，单一来源 `version.properties`）
- 更新：2026-12-16
- 工具链：`compileSdk 29` / `minSdk 28` / `targetSdk 29` / `jvmTarget 1.8` / JDK 17 / Gradle 8.3 / AGP 8.1.0 / Kotlin 1.8.22
- 文档索引：[docs/README.md](docs/README.md) · 变更记录：[CHANGELOG.md](CHANGELOG.md)

## v0.13.0 要点

1. **分屏任务隔离 + 10 秒后台预热高德**：高德 `MainMapActivity` 是 `singleTask`，主屏启动会占用唯一任务。`MapEmbed` 删除全部自动任务迁移；其它屏已有该应用任务时显示占位「正在主屏运行」，不自动搬回虚拟屏、不重新拉起（用户显式点「重试」才先回收其它屏任务再在虚拟屏新开）；支持多实例的应用用 `MULTIPLE_TASK` 在虚拟屏开独立实例；桌面抽屉/快捷卡/最近任务点击正在内嵌运行的分屏应用直接切到分屏页。桌面就绪后固定 **10 秒**用离屏 `ImageReader` Surface 建虚拟屏并启动分屏应用，切到分屏页时直接重绑 `TextureView` Surface（不重启应用；实测冷启首帧 92ms、切页首帧 24ms）。
2. **4 套固定卡片布局**：经典五卡（默认，保持原排布）/ 音乐大卡 / 车控大卡 / 隐藏卡片（仅壁纸+时钟歌词+底部 Dock）。设置页提供带迷你预览的缩略图方案选择器，保留卡片透明度/圆角/颜色，全部持久化（`scene_card_layout_v2`）。
3. **9 张新预设壁纸**：替换为用户选择的 9 张图，居中裁切压缩为 1920×1080 JPEG（q83，共约 1.89 MiB）放入 `res/drawable-nodpi/`；`WallpaperRenderer` 改为 Bitmap 降采样解码 + LRU 缓存（10 条/40MB）+ 居中裁切 + 夜间暗部罩层；名称与描述同步更新。
4. **诊断日志补全**：新增主屏/分屏配置与旋转、任务快照、启动决策、预热全链路、页面切换/浮层、焦点回收、触摸失败等结构化日志字段（INFO/WARN 落盘）。
5. **文档精简重构**：根 README、docs 索引、配置、接口、验收、调研合并为高信息密度文档，并同步 CHANGELOG 与 `docs/evidence/v0.13.0/` 证据。

## 当前状态

| 项目 | 结果 |
|------|------|
| JVM 单测 | **56 条全部通过**（10 个测试类，含新增 CardLayout/Wallpapers/SplitLaunchPolicy 4 条） |
| 三变体构建 | `debug` 6,336,135 B / `release` 5,061,128 B / `system` 5,061,544 B，全部 `BUILD SUCCESSFUL` |
| 包元数据 | 三者 `com.e03.launcher`、`versionCode 13`、`minSdk 28`、`targetSdk 29`、`compileSdk 29`；`release/system` 用 AOSP testkey，`system` 带 `sharedUserId=android.uid.system`，`debug` 为 debug 证书 |
| 实测环境 | MuMu Android 12（`emulator-5562`，1600×900@240dpi）安装 `system` 包（uid 1000）完成 v0.13.0 全流程实测；crash buffer 0 条 |
| Android 9/10 兼容 | 保持 `minSdk 28`/`targetSdk 29`；v0.13.0 只用 API 28+ 公开/既有反射能力（`ImageReader` 为 API 19+，`Display.getRealMetrics` 兼容 API 28）；Android 9/10 AVD 回归基线沿 v0.9.0 记录 |
| 当前实测结论 | 10s 预热就绪 `prewarmFrames=44`、切页 `attachMs=24`；高德主屏占用时任务保持 `display=0` 不被搬运，占位显示；显式重试回收后 276ms 出画面；4 套卡片与壁纸选择均界面实测并持久化；证据见 `docs/evidence/v0.13.0/` |

## 功能一览

| 模块 | 说明 |
|------|------|
| 场景页（页 0） | 居中日期/大时钟/三行真实歌词、右上天气；底部卡片行支持 4 套固定布局（经典五卡：快捷应用/音乐/座舱舒适/胎压/续航；音乐大卡与车控大卡横向铺满并放大控件；隐藏卡片仅留壁纸+时钟歌词+天气，Dock 保留）。快捷应用支持编辑/拖动交换/清空，持久化 `scene_quick_apps`。首页左右滑切换预设壁纸（动态壁纸生效时禁用），不弹提示 |
| 导航页（页 1） | 左分屏大卡内嵌选定应用（默认自动优先高德），自建 `VirtualDisplay + TextureView`、平台签名触摸注入/焦点回收；支持任务隔离、占位回退、显式重试、输出面重绑、周期体检、10s 后台预热；右媒体大卡（来源切换、封面、歌词、可拖动进度条 seek、上一首/播放/下一首）；中间分隔条可拖动并持久化 `nav_split_ratio` |
| 顶部状态栏与页面胶囊 | 齿轮设置、驾驶模式胶囊、时间/电量/WiFi/气温/城市/定位；两页胶囊可点击切页 |
| 底部 Dock | macOS 风格悬浮圆角玻璃底板：分屏胶囊、返回、主页、应用、后台管理、360、迷你媒体、电源、主/副驾温度、风量、前除霜；常驻模式在其它应用前台时以悬浮窗显示并隐藏原车底栏 |
| 最近任务 | 真实任务列表/应用图标/任务快照缩略图、内存条、切回、单条关闭、锁定/清空，无权限时降级 |
| 应用抽屉 | iOS App Library 风格 6 列滚动 + 搜索 + 惯性滚动；复用作快捷应用/分屏应用选择器；点击正在内嵌运行的分屏应用直接切到分屏页（任务隔离） |
| 媒体与车控 | `MediaSession` + 网易云/QQ 车机版桥、9 个媒体源、歌词时间轴/联网歌词；高德车机广播；定位+网络天气；ECARX AdaptAPI 与 TPMS 真实读取/写入，未连接实车显示「—」并标注来源 |
| 壁纸 | 9 张 `drawable-nodpi` 实景预设（新图，JPEG 1920×1080 q83）+ 夜间罩层；自定义静态日/夜图；视频/GIF 动图壁纸日/夜导入；预设轮播（15s/30s/1min/5min）；优先级 GIF > 视频 > 自定义 > 预设 |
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
- 本机 MuMu Android 12：`adb -s emulator-5562 install -r app/build/outputs/apk/system/app-system.apk`，启动 `am start -W -n com.e03.launcher/.MainActivity`。MuMu 平台证书为 AOSP testkey；Android 9/10 兼容用 `e03_api28`/`e03_api29` AOSP default 镜像 AVD（见 [docs/配置.md](docs/配置.md)）。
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
│  └─ res/  values（strings/colors/styles）, drawable（ic_launcher）, drawable-nodpi（9 张 preset_wallpaper_*.jpg）
├─ app/src/system/AndroidManifest.xml（sharedUserId=android.uid.system）
├─ app/src/test/java/com/e03/launcher/core/（10 个测试类 56 条）
├─ docs/（索引、配置、接口、调研、验收、evidence/v0.1.0..v0.13.0）
└─ version.properties / CHANGELOG.md / tools/install_device.sh
```

## 关键配置速查

| 配置 | 值 |
|------|----|
| applicationId / namespace | `com.e03.launcher` |
| compileSdk / minSdk / targetSdk | 29 / 28 / 29 |
| Java / Kotlin | Java 8 / `jvmTarget 1.8` |
| 版本 | `version.properties`：`versionCode=13`、`versionName=0.13.0` |
| 平台密钥优先级 | `-PplatformKeyDir` > `PLATFORM_KEY_DIR` > `platform-key/platform.jks`；alias/password 默认 `platform` |
| 运行时依赖 | 无；`testImplementation junit:4.13.2` |
| 卡片布局键 | `scene_card_layout_v2` = `classic`（默认）/`music_large`/`climate_large`/`hidden` |
| 壁纸键 | `design_wallpaper_index`（0..8），预设资源 `preset_wallpaper_0..8.jpg` |
| 分屏键 | `split_app_pkg`（空=自动高德，`__none__`=关闭）、`nav_split_ratio`（0.5..0.85）、`scene_card_layout_v2` |
| 分屏预热 | 固定 `LauncherView.PREWARM_DELAY_MS = 10000`（无设置项）；仅桌面前台且位于场景页时执行/延后重排 |

完整配置见 [docs/配置.md](docs/配置.md)，接口见 [docs/接口文档.md](docs/接口文档.md)。

## 文档

| 文档 | 内容 |
|------|------|
| [docs/README.md](docs/README.md) | 文档索引、阅读路径、证据目录总览、已交付/未交付范围 |
| [docs/配置.md](docs/配置.md) | SDK/工具链、签名密钥、三变体、平台识别、Prefs 键表、模拟器、Manifest 权限、依赖与发版 |
| [docs/接口文档.md](docs/接口文档.md) | 分层结构、页面与命中区、MapEmbed/SplitLaunchPolicy、CardLayout、Wallpapers/WallpaperRenderer、Prefs、日志、测试 |
| [docs/调研案例.md](docs/调研案例.md) | E03 打包配置结论、60 个开源案例速览、历轮参考与取舍、许可声明 |
| [docs/验收对照.md](docs/验收对照.md) | v0.13.0 需求逐条验收、自动化与模拟器实测、已知限制、真机验收清单 |
| [CHANGELOG.md](CHANGELOG.md) | 版本变更记录（v0.13.0 → v0.1.0） |

## 独立实现与参考声明

- 本工程全部 UI 与逻辑为独立编写的纯 Kotlin Canvas / 自定义 View 实现，**未复制** cardesk、uni-launcher 等参考项目的源码、图片或字体资源；调研仅作为交互与架构参考。
- `D:\code\android\cardesk`（PolyForm Noncommercial，署名为其作者）借鉴平台判定口径（dpi + 长边）、1920×1080 设计缩放与 `system` 变体思路；`D:\code\android\uni-launcher`（要求署名 **UNI桌面 (UNI Launcher) — https://github.com/flzyup/uni-launcher**）仅参考页面结构与「后台独立于 UI」方向，未引入 Flutter 或任何依赖。
- `platform-key/platform.jks` 若存在为 **AOSP 公开 testkey**，仅用于 MuMu/AOSP 模拟器验证，真机请用 OEM 平台密钥替换；密钥文件不入库。

## 已知限制

- **分屏任务隔离**：高德 `MainMapActivity` 为 `singleTask`，同一时间只能存在一个任务。主屏被其它方式（非本桌面抽屉/快捷卡/最近任务）打开高德时，分屏页会显示「正在主屏运行」占位；点「重试」会回收主屏任务后在虚拟屏重新启动（会重置高德状态）。支持多实例的应用则用 `MULTIPLE_TASK` 并行。
- **MuMu 宿主行为**：MuMu 宿主会把虚拟屏应用注册为独立标签页，手动点击该宿主标签页会把 MuMu 画布切到虚拟屏分辨率并旋转窗口（Android 侧虚拟屏仍锁定 0° 横屏）；真机无此宿主标签页。桌面内点「E03桌面」标签可恢复。
- **分屏预热**：固定 10 秒，无设置项；桌面不在前台时延后到下次回到桌面重新计时；预热失败静默，不影响正常打开分屏页。需要 `system` 包（uid 1000）。
- **部分第三方应用仅支持主屏**：会在看门狗超时后回退占位（可重试/更换应用），不会黑屏；若应用拒绝虚拟屏并误在主屏新建任务，只清理本次新建任务。
- **预设壁纸**：9 张新图已居中裁切到 1920×1080、q83 压缩；竖屏/异形屏会居中裁切显示（与自定义壁纸一致）。
- **车控/媒体真实数据**：依赖实车 ECARX AdaptAPI / TPMS / 高德广播 / MediaSession；模拟器未连接时显示「—」或空态，不伪造数据。
- **主题 Wallpaper 夜间罩层**：预设与自定义壁纸夜间统一叠 40% 黑 + 顶部渐深，不再为每张预设单独维护夜间配色。
- **其它**：Android 12+ 最近任务可见范围受系统限制；Android 9 全局单 resumed，内嵌应用唤醒走虚拟屏栈焦点（不抢主屏）；视频/GIF 壁纸导入沿用应用内文件选择器与规格限制；在线更新/云端应用为占位入口。
