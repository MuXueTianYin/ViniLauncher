# e03-launcher · 领克 03（E03）纯 Kotlin 车机桌面 v0.12.0

面向 22 款领克 03（E03 车机）的车机 Launcher：**纯 Kotlin 自定义 View / Canvas 渲染**，运行时**零第三方依赖**（仅 Android SDK + Kotlin stdlib），同时兼容 **Android 9（API 28）** 与 **Android 10（API 29）**。

- 工程：`D:\code\project\android\ViniLauncher`（独立工程）
- 包名 / 应用名：`com.e03.launcher` / `E03桌面`
- 版本：`0.12.0`（`versionCode 12`）
- 更新：2026-12-16
- 构建：`compileSdk 29` / `minSdk 28` / `targetSdk 29` / `jvmTarget 1.8` / JDK 17 / Gradle 8.3 / AGP 8.1.0 / Kotlin 1.8.22

v0.12.0 主题：**分屏/画中画卡防冻结自愈 + 启动性能优化 + Android 9/10 任务归属/唤醒兼容 + 壁纸预设改为图片缩略图（无文字）+ 设置左侧菜单 iOS/macOS 可滚动大行高**。修复分屏卡「停在最后一帧、点按无反应」：1s ticker 驱动的 `healthTick` 周期体检输出面与任务归属，承载应用被杀/挪走后自动重拉并先切回加载占位；移除 4s/6s 硬失败释放虚拟屏（避免冷启慢时把启动中任务踢回主屏引发桌面/系统无响应），看门狗改为按 5s 逐次延长至约 21s。性能：反射缓存 `PipApi` 后台预热 + 显示锁定异步并行，主线程建屏准备 124ms→4~7ms，冷启出画面 412ms→273~308ms。兼容：API 28 无 `displayId` 时用任务配置 dp 尺寸三态判定、`moveStackToDisplay(stackId)`、单 resumed 下用 `getAllStackInfos` 唤醒虚拟屏栈而不抢主屏焦点。UI：壁纸「预设风景」改为 9 张 16:9 圆角实景缩略图（无文字，选中强调色描边环 + 勾选徽标）；设置左侧菜单字号 19→22、行高 28→40、行距 29→44，支持拖动惯性滚动与滚动条、打开时自动定位当前项。

v0.11.0 主题：**高德分屏彻底稳定（冻结旋转防 90° + 已打开任务移入分屏保留状态）+ 底部 Dock 常驻悬浮窗覆盖所有应用并顶替原车底栏（参考嘟嘟会员底座）+ 动态壁纸横滑锁定且切换去文字提示 + 壁纸页/快捷卡重叠修复 + 首页五卡 iOS 小组件 + macOS 玻璃风格 + 日间/夜间/自动主题与强调色预设/自定义选色（参考溯璃后台主题色）**。分屏嵌入新增 WMS `freezeDisplayRotation(displayId,0)` 冻结虚拟屏旋转 + `DisplayListener` 兜底 + 横屏确认后再启动；已打开应用先 `moveRootTaskToDisplay` 迁入虚拟屏保留任务状态，失败回退多任务新实例；`ensureAlive` 只认本虚拟屏任务，离开分屏后正常打开高德再回分屏会重新迁回同一任务；迁移/出帧后 `restoreLauncherFocus` 把输入焦点拉回主屏。底部 Dock 在 `onStop` 以 `TYPE_APPLICATION_OVERLAY(2038)` 悬浮窗（system 包回退 2010/2006）常驻其他应用之上，`onResume` 隐藏避免与桌面内 Dock 重复，常驻时同时隐藏原车底部导航栏。主题支持 日间/夜间/自动（本地 06:00–18:00 日间）记忆与 6 个强调色预设（青碧、溯璃紫 `#7C3AED`、品牌蓝 `#2563EB`、松绿、琥珀、珊瑚）+ 自定义色相条，自动派生 accent 系并保证对比度。

---

## 当前状态

| 项目 | 结果 |
|------|------|
| JVM 单测 | 52 条全部通过（`DeskStateTest` 17 + `PlatformRulesTest` 11 + `Camera360PolicyTest` 4 + `RecentTasksTest` 3 + `LyricsTest` 2 + `SystemPolicyTest` 2 + `MediaSourcesTest` 1 + `ScheduledTasksTest` 2 + `WallpaperAndSplitTest` 5 + `ThemeColorsTest` 5） |
| 三变体构建 | `debug` / `release` / `system` 全部 BUILD SUCCESSFUL |
| 包元数据校验 | 三者 `com.e03.launcher`、versionCode 12、minSdk 28、targetSdk 29、compileSdk 29、label `E03桌面`；`release`/`system` 使用 AOSP testkey 平台证书，`system` 另带 `sharedUserId="android.uid.system"`；`debug` 为 Android Debug 证书 |
| v0.12.0 实测（MuMu Android 12 system 包，`adb reboot` 后） | 冷启分屏：主线程建屏准备 `setupMs=4~7`、出画面 `elapsedMs=273~308`（v0.11 为 `setupMs=124`/`elapsedMs=412`），旋转异常 `rotation=1` 被监听重锁回 0 后启动无 90°；分屏页强杀承载应用后 `healthTick` 自动重拉（日志 `任务不在虚拟屏，重新拉起 attempt=1` → `已出画面`）；正常打开高德→回桌面进分屏 `moveRootTaskToDisplay` 迁移同一任务 `#370` 保留状态；底部 Dock 悬浮窗在高德全屏仍 `mDisplayId=0`；设置左栏大字号可拖动滚动并点击底部项（`01`~`03`）；壁纸页 9 张图片缩略图无文字、选中环+勾选，点击第 4 张持久化 `index=3`（`04`/`05`）；证据见 `docs/evidence/v0.12.0/` |
| v0.11.0 实测（MuMu Android 12 system 包） | 高德冷启进分屏强制横屏 + 冻结旋转无 90°；先正常全屏打开高德再切分屏 `moveRootTaskToDisplay` 迁入同一任务并出画面可触摸；离开分屏后正常打开高德再回分屏自动重新迁回同一任务；底部 Dock 常驻悬浮窗在高德全屏（`08`）与系统设置全屏（`09`）底部可见可点，常驻时隐藏原车底部导航栏，回桌面自动隐藏；动态 GIF 壁纸首页横滑跳过且无 Toast（`16`），静态预设仍可横滑切换无 Toast（`18`）；壁纸设置页/快捷应用编辑胶囊无重叠（`02`/`01`/`13`）；首页五卡新样式与点击（音乐来源 `12`、座舱加热 `14`）；主题 日间/夜间/自动可记忆、自动切夜间（`06`）、预设（`03`）与自定义色相（`04`）生效；证据见 `docs/evidence/v0.11.0/` |
| v0.10.0 实测（MuMu Android 12 system 包） | 视频壁纸/GIF 动图壁纸共用应用内选择器：规格提示（视频 ≤2560×1440@60 帧/MP4/<500MB；GIF ≤5MB）→ Download 目录缩略图 → `test_anim.gif`（52.9KB）导入成功并启用、`big_anim.gif`（5.1MB）被拒；设置中心全部页面 iOS/macOS 分组卡片风格无溢出；分屏设置可选任意应用（高德/图库实测内嵌出画面、可交互），未启用/失败显示占位与重试，`PICTURE_IN_PICTURE_SETTINGS` 系统页可打开；首页/分屏音乐卡来源行弹出 9 来源选择器，选网易云音乐即切换并拉起；证据见 `docs/evidence/v0.10.0/` |
| Android 9 / 10 兼容 | `minSdk 28` / `targetSdk 29`，仅使用 API 28+ 公开/反射能力（`ImageDecoder/AnimatedImageDrawable` 为 API 28 新增，`PICTURE_IN_PICTURE_SETTINGS` action 为 API 26+，悬浮窗 `TYPE_APPLICATION_OVERLAY` 为 API 26+，`Context.DISPLAY_SERVICE`/`DisplayManager` 为 API 17+）；v0.12.0 针对 API 28 补齐任务归属 dp 尺寸兜底、`moveStackToDisplay(stackId)` 与单 resumed 虚拟屏栈唤醒；v0.9.0 在 Android 9/10 AVD 回归通过，v0.12.0 未引入更高 API |
| 模拟器（Android 12 / API 32，x86_64，1600×900 @240dpi） | `emulator-5562` 运行 `system` 包 0.12.0-system（uid 1000），完成 v0.12.0 全流程实测（含 `adb reboot` 重启后冷启分屏）并截图留证 |
| 默认桌面 | v0.7.0 起**启动强制接管**：运行环境为 `com.e03.launcher/.MainActivity`（`isDefault=true`）；设置中心「默认设置」提供开关（`force_default_home`，默认 true）可关闭，原桌面恢复命令见 `docs/验收对照.md` §6 |
| 图一还原 | 全部 UI 为纯 Kotlin Canvas 原创绘制，未复制 cardesk / uni-launcher 源码或资源 |

证据文件清单与步骤见 [docs/验收对照.md](docs/验收对照.md)，截图与校验记录见 `docs/evidence/v0.12.0/`（v0.11.0 及更早证据归档在同名目录）。

---

## 功能一览

| 模块 | 说明 |
|------|------|
| 顶栏 `ShellStatusBar` | 齿轮玻璃圆（设置）、驾驶模式胶囊、右侧自右向左：`时间` · `电量% + 电池` · `WiFi` · `气温° + 太阳` · `城市` · `定位`；下方 `PageDotsView` 两页胶囊（激活青色长条，可点击切页） |
| 场景页（页 0） | 居中日期/大时钟/三行真实歌词（上一句/当前句/下一句，当前句按行时间高亮；无会话时不画模拟歌词）、右上天气；底部五卡（**v0.11.0 iOS 小组件 + macOS 玻璃风格重排**）：**快捷应用（头部独立行标题 + 编辑/完成胶囊；4 格 38px 真实图标 + 15 号标签，点格子选应用/清空、拖动交换，持久化 `scene_quick_apps`）** · 音乐（**v0.10.0 顶部来源胶囊「来源 ⌄」点击切换**、圆角 18 封面/歌名/圆形心形/实心 accent 播放圆，空态可点击打开）· 座舱舒适（pad16 圆形控制盘 + ON 标签/档位条）· 胎压（未连接胶囊 badge + CarTop + 四轮 28 号数值）· 续航（50 号大数值 + accent 进度条端点白点 + footer） |
| 导航页（页 1） | 左分屏大卡（**v0.10.0 内嵌任意已选应用**，默认自动优先高德；**v0.11.0 冻结虚拟屏旋转防 90°、已打开任务 `moveRootTaskToDisplay` 迁入保留状态、迁移/出帧后焦点回主屏桌面**；**v0.12.0 周期自愈 `healthTick`：输出面丢失重绑、承载任务消失自动重拉并先回加载占位（连续失败 3 次回退失败占位带重试）；看门狗 5s 逐次延长至约 21s 不再 4s 硬失败；API 28 dp 尺寸任务归属兜底 + `moveStackToDisplay(stackId)` + 单 resumed 唤醒虚拟屏栈；反射缓存后台预热 + 锁方向异步并行，冷启出画面 273~308ms**；`settings → 分屏与画中画` 或点占位「选择分屏应用」均可选择；自建 `VirtualDisplay + TextureView` 1:1 建屏可触摸，首帧后显示；未启用/加载中/失败回退占位与原因提示，支持重试与直接换应用，不再黑屏）、右媒体大卡（**v0.10.0 来源行可直接点击切换来源**/封面/歌名/三行歌词/**可拖动进度条 seek**/上一首·播放·下一首，空态可点开播放器）；**中间可拖动分隔条（默认地图 74%，比例持久化 `nav_split_ratio`）**，外边距 20 / 卡间 12，音乐卡按宽度响应式缩排 |
| 底部 Dock（96 高通栏） | **v0.9.0 按 macOS Dock 风格重排**：悬浮圆角玻璃底板（32..1888 × 10..86）、居中分组与分隔线；**分屏胶囊移到最左侧最前**（图标+文字，第二页高亮）→ 返回 · 主页 · 应用（全部应用抽屉）· 后台管理（叠放任务卡）· 360 · 迷你媒体（真实封面/曲名/歌手/进度/上一首·播放·下一首）· 电源 · 主驾温度组 · 风量 · 副驾温度组 · 前除霜；**v0.11.0 常驻悬浮窗（参考嘟嘟会员底座）：`onStop` 以 `TYPE_APPLICATION_OVERLAY(2038)`（system 包可回退 2010/2006）显示在其他应用之上、`onResume` 隐藏（回桌面用桌面内 Dock 不重复），顶替原车底栏并隐藏原车底部导航栏，设置「Dock 与导航栏」可开关（默认开）** |
| 最近任务（后台管理） | 真实任务列表、真实应用图标与名称、**真实任务快照缩略图**（API 28 `IActivityManager` / API 29+ `IActivityTaskManager`）、运行内存条、点击切回前台、单条关闭、锁定/清空（`IActivityManager.removeTask` 真实移除并回显「已关闭 / 已清理 N 个」）、空态/无权限/不支持降级；支持 Home 双击打开/自测 |
| 应用管理 | 真实已安装应用列表（**v0.9.0 iOS App Library 风格**：磨砂面板 + 放大 squircle 图标 + 仅显示应用名隐藏包名 + 搜索栏 + 6 列纵向滚动 + 惯性 + 滚动条）、名称或包名搜索、点击启动；同一抽屉复用作快捷应用选择器（标题提示、可清空当前格） |
| 真实媒体 | `MediaSession` + 网易云定向按键 + QQ 车机版广播/URI；场景/导航/Dock 同步真实数据与封面；**无会话时显示「暂无播放 / 未连接播放器」并点击打开播放器（优先正在播放 → 上次播放 `last_media_pkg` → 当前会话 → 媒体源列表）**；**启动后自动拉起并播放默认播放器**（默认源未指定时用上次真实播放的播放器）；9 个固定媒体源、默认源下拉、**v0.10.0 桌面音乐卡来源行直接弹出选择器切换（已安装即拉起）**、歌词时间轴；进度条支持点按/拖动 seek；普通包缺 `MEDIA_CONTENT_CONTROL` 时启动一次性引导通知使用权 |
| 默认桌面与状态栏 | 启动自动强制设为默认 HOME（`HomeGuard`：`IPackageManager.setHomeActivity` 两级反射 + `replacePreferredActivity` 兜底，设置页可关 `force_default_home`）；默认强制隐藏状态栏（`policy_control immersive.status=*` + `StatusBarManager.disable(0xC)`，`hide_status` 默认 true）；**v0.11.0 底部 Dock 常驻（`dock_persistent_overlay` 默认 true）同时写 `immersive.navigation=*` 隐藏原车底部导航栏** |
| 实时数据 | 高德车机标准广播、定位+网络天气、ECARX AdaptAPI 空调/360/驾驶模式写入与传感器读取、TPMS 四轮胎压；**未连接实车时数值显示「—」并标注来源，不伪造数据** |
| 后台与自启 | 前台服务保活 + 可开关的桌面开机启动 + 语音键/方控增强 + Home 双击最近任务 + 方控仪表桥（探测/状态） |
| 空调页 | 主/副驾温环（16.0–31.0）、风量 7 档 + 最大风量、A/C/AUTO/内循环/SYNC/前后除霜、座椅、7 种吹风模式；写入按 cardesk 口径修正风量/循环/SYNC/BLOWING |
| 设置中心 | 双栏 Canvas 设置（**v0.10.0 iOS/macOS 风格重构；v0.11.0 新增日夜模式三态胶囊 + 6 个强调色预设（含溯璃紫 `#7C3AED`、品牌蓝 `#2563EB`）+ 自定义色相条，Dock 与导航栏页新增底部 Dock 常驻开关与 `policy_control` 显示；v0.12.0 左侧菜单按 iOS/macOS 侧栏加大：字号 22、行高 40、行距 44、图标底 28，可上下拖动 + 惯性滚动 + 细滚动条，打开时自动定位当前项**）：启动与开机、按键增强、方控仪表、**自动任务（示例/新建/开关/删除 + AlarmManager 开机任务 + 进桌面延迟任务）**、媒体源、日夜模式、**壁纸**、**桌面卡片（透明度/圆角滑杆 + 颜色胶囊 + 5 卡尺寸/显示 + 恢复默认）**、歌词、**分屏与画中画（v0.10.0 实页：选择任意已安装应用/恢复自动高德/关闭分屏/重新加载/打开系统画中画设置）**、Dock 与导航栏、**弹窗与浮层（空调/抽屉/最近任务/设置四档透明度 + 恢复默认）**、**局域网传输（真 HTTP 文件服务）**、云端应用（占位）、在线更新（占位）、**氛围灯（偏好保存 + 颜色预览，实车通道未接入如实提示）**、360 环影、**启停控制（ISS AdaptAPI 0x20020100 读写，未连接如实提示）**、**车辆信息**、**自动热点**、**ADB 调试**、**原厂设置**、**默认设置**、**系统诊断**、**重启车机**、**诊断日志**、关于 |
| 壁纸 | 9 张预设风景（随日夜换色调）、默认日夜壁纸、自定义静态日/夜图（**v0.9.0 参考嘟嘟桌面：规格提示 ≤5000×4000 + 应用内目录浏览 + 缩略图懒加载/文件大小 + 超限拒绝与原因**）、视频壁纸日/夜（**v0.10.0 改为应用内选择器，嘟嘟规格 ≤2560×1440@60 帧/MP4/<500MB，目录内 `.mp4` 抽帧缩略图**）、**GIF 动图壁纸日/夜（v0.10.0 新增，≤5MB、GIF 格式，`AnimatedImageDrawable` 循环播放）**、预设轮播（15 秒 / 30 秒 / 1 分钟 / 5 分钟）；**已移除在线壁纸区域**；**v0.11.0 首页横滑：动态壁纸（视频/GIF 生效）时禁用横滑切静态，静态预设间仍可横滑；切换不弹文字提示**；**v0.12.0 设置壁纸页「预设风景」改为 9 张 146×82（16:9）圆角实景缩略图一排（`WallpaperRenderer` 按当前日/夜配色真实渲染，无文字标签），选中强调色描边环 + 右上角圆形勾选徽标**；类型优先级 GIF > 视频 > 自定义静态 > 预设，互斥启用 |

通用交互：**首页左右滑切换预设壁纸（v0.9.0，取消横滑进分屏页；y∈[84,984] 设计带内，避开快捷卡编辑区；第二页不响应横滑）**、分屏页走 Dock 左侧分屏胶囊 / 顶部两页胶囊 / Dock 迷你媒体，胶囊点击切页、浮层打开时禁用横滑、返回键「先关浮层→再回场景页→场景页不退出」、HOME 键「关浮层并回场景页」、1 秒 ticker 推进媒体进度与时钟。

细节（设计坐标、命中区、状态机、平台口径、Prefs 键、最近任务接口）见 [docs/接口文档.md](docs/接口文档.md)。

---

## 快速开始

前置：JDK 17、Android SDK（`platforms/android-29` 等）。`local.properties` 中的 `sdk.dir` 不进仓库，换机后请新建。

```bash
# 单测（纯 JVM，47 条）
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
│     │  │        Wallpapers/CustomWallpaper/VideoWallpaper/GifWallpaper/VideoSpec/VideoProbe/WallpaperCarousel、
│     │  │        SplitScreen、wallpaperstore/WallpaperStore、SystemOps、SystemSettingsCatalog、
│     │  │        HotspotController、AdbBridge/AdbDebug/AdbAutoStart、log/、net/LanServer、
│     │  │        key/、live/、media/）
│     │  ├─ service/LauncherBackendService.kt（前台保活 + 方控/360/媒体桥）
│     │  └─ ui/（Ui、Icons、AppIcons、CarTop、LauncherView、
│     │          widget/BackgroundView、MapEmbed、WallpaperRenderer、VideoFrameLuma、
│     │          shell/ShellStatusBar、PageDotsView、DockBarView、
│     │          pages/ScenePage、NavPage、DrawerPage、RecentsPage、ClimatePage、
│     │                MusicSourcePickerPage、WallpaperPickerPage、SettingsCenter、MockMap）
│     └─ test/java/com/e03/launcher/core/（9 个测试类 47 条；v0.10.0 新增 WallpaperAndSplitTest 5 条）
├─ docs/（README、配置.md、接口文档.md、调研案例.md、验收对照.md、evidence/v0.1.0..v0.8.0）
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
| 版本 | `0.10.0` / `10` | `version.properties` |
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
| [docs/README.md](docs/README.md) | 文档索引、证据清单（v0.1.0..v0.8.0）、已交付/未交付范围 |
| [docs/配置.md](docs/配置.md) | 每个配置分节：SDK/Gradle/JDK、平台签名密钥（含 AOSP testkey）、构建变体与命令、平台识别与覆盖、MuMu 与 AVD 模拟器（含 AOSP default 镜像与端口占用坑）、Manifest 与权限、依赖、发版步骤 |
| [docs/接口文档.md](docs/接口文档.md) | 分层结构、2 页 + Dock + 浮层 + 最近任务 + 设置中心的坐标与命中区、手势/按键语义、状态模型、HomeGuard / SystemPolicy / MapEmbed / RecentTasks（含任务快照转换）、平台接口、壁纸与系统能力接口、局域网服务、Prefs、后台服务 |
| [docs/调研案例.md](docs/调研案例.md) | E03 打包配置结论 + 60 个 GitHub 调研项目 + 历轮补充参考（图一 LynkDesk/cardesk、最近任务与平台签名、v0.5.0 壁纸/热点/ADB、v0.6.0 媒体/最近任务/LAN、v0.7.0 Dock/默认桌面/内嵌高德/状态栏、v0.8.0 车机 Dock 好评/进度 seek/分屏/快捷卡交互、v0.9.0 MuMu 标签页/嘟嘟壁纸导入/macOS Dock/iOS App Library、v0.10.0 iOS/macOS 设置分组/嘟嘟画中画与壁纸规格/GIF 动图/PIP 系统入口）+ 横向取舍 + 许可声明 |
| [docs/验收对照.md](docs/验收对照.md) | 需求逐条对照（v0.10.0 四条 + 调研）、自动化检查、v0.10.0 实测（视频/GIF 导入与拒绝、分屏任意应用内嵌与占位回退、系统画中画入口、设置 macOS/iOS 风格、音乐来源直接切换）、历轮实测轨迹、debug 降级、API 29 / API 28 AVD 兼容轨迹、真机验收清单、已修复问题、已知限制 |
| [CHANGELOG.md](CHANGELOG.md) | 版本变更记录 |

---

## 独立实现与参考声明

- **参考图一（LynkDesk 车控桌面，`com.lynkdesk`）** 为本轮 UI 目标；**`D:\code\android\cardesk`**（Kotlin 原生桌面）与图一同源。本工程借鉴其桌面形态（场景/导航两页、通栏 Dock、玻璃卡 `Glass.card` 观感、最近任务逻辑）与工程方式（纯 Kotlin、策略层与 UI 层解耦、`dpi + 长边` 平台识别、`1920×1080` 设计缩放、`system` buildType + `src/system` Manifest 平台签名打包）。cardesk 采用 PolyForm Noncommercial 许可并带署名要求；**本工程全部 UI 与逻辑为独立编写的纯 Kotlin Canvas 实现，未复制其源码、图片或字体资源**。
- **`D:\code\android\uni-launcher`**（Flutter 桌面，820A 平台）：仅参考其页面结构/视觉方向（场景首页、导航组合页、应用抽屉、气候页、设置面板、底部 Dock、最近任务思路）与「后台独立于 UI」的方向；其许可要求署名 **UNI桌面 (UNI Launcher) — https://github.com/flzyup/uni-launcher**；**本工程未复制其源码、资源，也未引入 Flutter 或其任何依赖**。
- 最近任务读取/切回/关闭使用 Android 公开框架 API（`ActivityManager.getRecentTasks` / `moveTaskToFront` / `removeTask` 及 `IActivityManager` 反射兜底），不引入任何第三方库。
- `platform-key/platform.jks` 为 **AOSP 公开 testkey**（DN `CN=Android, O=Android, C=US`，不是 Google 或任何 OEM 的生产密钥），仅用于 MuMu/AOSP 风格模拟器与 E03 平台签名口径的本地验证；密钥文件不入库；真机请用 `-PplatformKeyDir` 指向 OEM 平台密钥。`system`/`release` 在未配置平台密钥时回落 debug 签名并输出告警，此类包**仅限模拟器验证，不可用于真实车机**。
- 文档 [docs/调研案例.md](docs/调研案例.md) 中列出的开源项目仅作为调研与结论依据，不构成代码来源或依赖。

---

## 已知限制（v0.8.0 范围外）

- 第二页分屏卡（`MapEmbed`，v0.10.0 起支持任意应用）依赖 `system` 包（uid 1000 + `INJECT_EVENTS`）：默认自动优先高德车机版（诊断包 `com.autonavi.amapautp.yh` → `com.autonavi.amapauto`，高德优先显式 `MainMapActivity`），也可在设置「分屏与画中画」或占位按钮选择任意已安装应用；自建 `VirtualDisplay` + `TextureView` 镜像，按实际屏幕物理像素 1:1 建屏（`setTransform` 放大铺满），API 32 触摸走 `InputManager.injectInputEvent` + `setDisplayId`，API 28/29 优先 `createInputForwarder`。未启用/未安装/建屏失败/应用拒绝多屏/6 秒无画面时自动回退占位并说明原因（可选「重试」「选择分屏应用」），不会黑屏；若应用拒绝虚拟屏并误在桌面新建任务导致迁移失败，仅清理本次新建任务以免抢占桌面。部分第三方应用声明仅主屏显示，此类应用会走上述回退，建议改用支持多屏的应用或打开系统画中画设置；高德自身升级若改包名或主 Activity 类名需同步 `SplitScreen`/`MapEmbed`。
- 旋转 90° 修复（v0.8.0）：虚拟屏建屏瞬间 WMS 会先给一帧竖屏配置；`MapEmbed` 建屏后先 `setIgnoreOrientationRequest(displayId, true)` + `dontOverrideDisplayInfo`，延迟约 180ms 确认横屏配置生效后再启动高德，避免 MuMu 的 `RecentTaskMonitor/VAddressShellNotifier#notifyOpenTab` 带竖屏方向建标签页。Android 12 不调用 2 参 `updateTapExcludeRegion(IWindow, Region)`（实测会让主屏该矩形触摸被 InputDispatcher 丢弃），改为 `setFocusedTask`/`setFocusedRootTask` 回收焦点；Android 9/10 仍走 6 参旧路径。不同 ROM 对虚拟屏方向/焦点方法若有差异，以实车验证为准。
- 内嵌高德性能：已缓存触摸转发与焦点回收反射方法、桌面 taskId，焦点只在 DOWN/UP 后回收，TextureView `isOpaque=true`，内嵌时跳过底层 MockMap 重绘，ticker 只刷新当前可见页；MuMu 上虚拟屏拖动出帧约 23fps（降低到 0.6x 分辨率仍约 23fps，模型/宿主机上限），真车表现以实车为准。
- 默认桌面强制接管（`HomeGuard`，`force_default_home` 默认 true）启动时会把本桌面设为系统默认 HOME；需要还原原桌面时关闭设置页开关后执行 `cmd package set-home-activity <原桌面组件>`。普通 `debug` 包无权限时如实失败并走 `RoleManager` / 系统设置页降级。
- 隐藏状态栏默认开启（`hide_status` 默认 true）：同时写 `policy_control immersive.status=*` 与反射 `StatusBarManager.disable(0xC)`（需 system 权限 `STATUS_BAR_SERVICE` / `WRITE_SECURE_SETTINGS`）；个别深度定制 ROM 可能对第三方应用忽略 `disable`，以实车为准。
- Dock 高度为 96 设计像素（原 108），顶部 `ShellStatusBar` 仍为 84；v0.8.0 起快捷应用配置只在首页左下卡（Dock 两个「+」槽已移除），换成分屏切换胶囊。
- 进度条 seek 走 `MediaController.TransportControls.seekTo`（网易云实测生效）；QQ 车机版等不支持 `ACTION_SEEK_TO` 的播放器是否生效取决于其 MediaSession 实现，失败时只记日志不报错。开机自动播放默认播放器的行为依赖播放器被拉起后响应媒体键 play。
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
