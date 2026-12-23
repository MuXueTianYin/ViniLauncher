# Changelog

本项目遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.0.0/) 的格式，版本号见 `version.properties`。

## [未发布]

### 变更

- **车机胎压与油量实读（`core/live/VehicleBridge.kt`、`core/DeskState.kt`、`ui/pages/ScenePage.kt`、`ui/pages/VehicleStatusPage.kt`、`ui/pages/SettingsCenter.kt`）**：
  - 胎压改走原车 `com.ecarx.xui.adaptapi.tpms.TPMS.getTireState(1/3/2/4).getPressure()`（左前/右前/左后/右后 kPa），并用 `getTireWarning` / `hasPressureWarning` / `isQuickLeaking` 映射提醒/报警/故障，桌面卡片与车况页按状态着色；无读数不伪造。
  - 油量按原厂口径读取：`ISensor.getSensorLatestValue(1050112)` 返回液位 mL（原厂 `getFuLvlIndcdValValue` 为 `FuLvlIndcdVal * 200`），并沿用 E03 实际油箱 50L（标称 55L→50L）换算百分比；`FuLvlIndcdVal` 信号（CarSignalManager）仅作兜底。实车 `46000mL / 50000mL → 92%`（约 46.0L），与仪表一致。
  - 续航先读 `SENSOR_TYPE_ENDURANCE_MILEAGE(1050624)` 与 `ScrDstToEmpty/DstToEmpty`；实车这些信号恒为 0，再按原车 LynkDesk 同款方式读取 AdaptAPI 持有的 `ECarXCarPhevManager.getPA_TS_DTEIndicated().getData()`（仪表真实续航），实车读到 `560 km`。全部读不到时才显示“— / 暂无续航读数”，不写死、不伪造。
- **底部状态栏空调开关（`ui/shell/DockBarView.kt`）**：电源键改为 Control Center 风格圆底开关，开启为强调色实心圆底 + 反色电源图标，关闭为中性浅底 + 描边 + 弱化图标，桌面 Dock 与常驻悬浮 Dock 同步生效，位置与点击区域不变。
- **空调状态低频回读（`ui/LauncherView.kt`）**：复用现有 1s 车控后台任务每 2s 读取一次 `VehicleBridge.readAcPowerRaw()`（AdaptAPI `POWER`），仅 `0/1` 生效；仅在与本地状态不同时更新并重绘场景、Dock、悬浮 Dock 与空调浮层，不新增线程且无高频重绘。本地写入后 3s 内忽略回读，避免车控生效延迟导致按钮状态回跳；首次回读与状态变化写入 `E03/Hvac` 日志。
- **关闭空调写入顺序（`core/live/VehicleBridge.kt`）**：真车实测 `ClimateOn=Off` 后继续写风量/内外循环/温度会让空调重新开启；`apply` 改为开启时先写 `POWER=1`，关闭时其他信号写完后最后写 `POWER=0`。

### 验证

- `./gradlew --offline :app:testDebugUnitTest :app:assembleSystem` 通过；真车无线安装 `0.26.10-system`（`192.168.43.1:5555`）：启动回读 `raw=0` 自动同步为关闭；点击电源键开启后等待 >6s 保持开启；再点关闭等待 >6s 保持关闭、无回跳，车控 `PA_CL_ClimateOn` 事件为 `Off`；再点恢复开启事件为 `On`；`com.tencent.wecarflow` 保持 `enabled=3, stopped=true`。
- 同一车机实测：日志 `sensorFuel=46000.0 capacity=55000.0 FuLvlIndcdVal=230 pct=92`，车况页油量显示 `92%`（约 46.0 L）、胎压四轮实时 kPa 且均“正常”；续航日志 `getPA_TS_DTEIndicated data=560 availability=1`，桌面续航卡显示 `560 km`、剩余 `92%`。新增 `VehicleDisplayTest` 覆盖换算与胎压告警等级。

## [0.26.19] - 2026-12-23

砍掉氛围灯入口；新增 U 盘文件浏览；诊断能力异步探测。

### 变更

- **氛围灯**：E03 无实车适配层，设置侧栏入口下线（偏好键保留）。
- **U盘文件**（设置→应用）：扫描可移动卷，浏览目录，APK 安装、文件删除清理。
- **系统诊断**：能力探测改后台线程 + 签名/UID 缓存，打开页不再主线程同步扫权限；切换其它设置页不再清空能力缓存。
- 版本：`0.26.18`（48）→ `0.26.19`（49）。

### 验证

- `./gradlew --offline :app:assembleSystem` 通过；MuMu 覆盖安装 `0.26.19-system`（versionCode 49）。

## [0.26.18] - 2026-12-23

自定义开机场景温度/风量改为细步进。

### 变更

- **设置→空调联动→自定义**：温度改为 −/＋（0.5°C，16–31），风量改为 −/＋（1–7 档 / 最大），与空调页步进一致。
- 版本：`0.26.17`（47）→ `0.26.18`（48）。

### 验证

- `./gradlew --offline :app:assembleSystem` 通过；MuMu 覆盖安装 `0.26.18-system`（versionCode 48）。

## [0.26.17] - 2026-12-23

修复 360 设置页底部裁切；设置增加开机空调场景。

### 变更

- **360 环影页**：内容底边超出原 `rightMaxScroll=520`，底部「实车信号」被裁成空白残片；改为按内容高度计算滚动上限，并修正状态文案（模拟器显示「未连接车控」）。
- **空调场景**：抽出 `ClimateScenes`；设置→空调联动新增「开机空调场景」（开关 + 冬季/雨天/夏天/自定义预设）；桌面就绪后写入一次。自定义可调温度/风量/A/C/除霜/循环/座椅。
- 版本：`0.26.16`（46）→ `0.26.17`（47）。

### 验证

- `./gradlew --offline :app:testDebugUnitTest :app:assembleSystem` 通过；MuMu `127.0.0.1:16512` 覆盖安装 `0.26.17-system`（versionCode 47）。

## [0.26.16] - 2026-12-23

车况加满估算与行程账本四卡排版修复；确认仪表 DIM 已在设置内。

### 变更

- **车况加满估算（`VehicleStatusPage`）**：面板上移后百分比胶囊曾溢出圆角卡片并与「选择剩余油量」重叠；改为标签与 chips 同行、整体收进卡片底边。
- **行程账本统计卡**：缩短「估算油费 / 本月时长」副文案，数值/单位/说明垂直间距拉开。
- **仪表盘投屏**：对照 HYWebviewE03Tools / HYcarpay / LBSNavi / XCSystemUI 后确认本仓 `InstrumentCast` + 设置→方控仪表（导航/媒体 DIM）已覆盖主路径，不重复实现；HYcarpay 的仪表副屏 Presentation 地图叠加暂不接入。
- 版本：`0.26.15`（45）→ `0.26.16`（46）。

### 验证

- `./gradlew --offline :app:testDebugUnitTest :app:assembleSystem` 通过；MuMu `127.0.0.1:16512` 覆盖安装 `0.26.16-system`（versionCode 46）。

## [0.26.15] - 2026-12-23

保养记录面板；车况浮层去重胎压并上移；续航卡入口文案同步。

### 变更

- **保养账本（`ServiceLedger` / `ServiceLedgerStore` / `ServiceEntryPage`）**：车辆状态新增「保养」Tab；预设 15 项多选（机油机滤/滤芯/刹车/轮胎等，对照 LubeLogger·Fuelio·Mashina 常见类目）+ 手填自定义；总里程默认带入车机 `odoKm`（可改）；费用/备注可选；本地 JSON，最多 100 条。
- **车况页布局**：去掉底部四轮胎压小卡（胎压只留首页「胎压监测」卡）；底部改为「最近保养」+「座舱空调」；整页面板上移 24 设计像素；Tab 为 车况 / 行程账本 / 保养 / 场景。
- **续航卡脚注**：无活动行程时改为 `车况 · 加油 · 保养 ›`，避免与胎压卡职责重叠。
- 版本：`0.26.14`（44）→ `0.26.15`（45）。

### 验证

- `./gradlew --offline :app:testDebugUnitTest :app:assembleSystem` 通过；新增 `ServiceLedgerTest` 3 条（增删/JSON/截断）。

## [0.26.14] - 2026-12-22

续航卡露出本段行程一眼看；行程信号补实车车速；去掉车辆演示默认值。

### 变更

- **续航卡**：实车且有活动行程时脚注 `本段 X.X km · 约 ¥N ›`（`TripLedger.currentTrip` 估算费用）；点进车况页。
- **TripLedger**：进行中行程补算油耗/费用；新行程油价优先最近加油记录；`syncTripLedger` 附带 `VehicleSignals` 仪表车速（有则传）。
- **DeskState**：移除胎压/行程演示默认值，未连接只显示「—」。
- 版本：`0.26.13`（43）→ `0.26.14`（44）。

## [0.26.13] - 2026-12-22

空调面板 Dock 二次点击收回；360 仅读实车 CarSignal；局域网传输/调试合并。

### 变更

- **空调**：Dock 吹风键在空调浮层已打开时再次点击 → 收回（toggle）。
- **360 实车信号（`VehicleSignals` + `Camera360Link`）**：仪表车速 `getVehSpdIndcdVal(29535)`、转向 `getCtraIndcnLe/Ri` + `getIndcrTurnSts1WdSts`、车门四门状态、雷达 `getIndcnOfParkAssiSts`；取消模拟输入与 GPS 回退；设置页改为「实车信号」状态行。
- **局域网**：设置→网络与升级→「局域网」合并传输与调试；`LanServer` `/debug`、`/debug/prefs.json`、`/debug/logs.txt`、`/debug/status.txt`（端口 8686）；标签/路径分列排版避免贴死。
- 版本：`0.26.12`（42）→ `0.26.13`（43）。

## [0.26.12] - 2026-12-22

去掉首页「回家 / 公司」胶囊（保留状态栏瞥视与语音键动作）；DIM 媒体投屏补专辑封面 Uri。

### 变更

- **首页**：移除 `ScenePage` 左上「回家 / 公司」快捷胶囊；状态栏下一机动瞥视与方控语音键「回家 / 公司」动作保留。
- **DIM 媒体封面（`InstrumentCast`）**：从 MediaSession 取 `ALBUM_ART_URI`/`ART_URI` 或位图，落盘 `/sdcard/Music/mediacenter/images/probe_cover.jpg`，经 `IPlaybackInfo.getArtwork` / `Media.setAlbumCover2` 推送；封面晚到时会重新推送。
- 版本：`0.26.11`（41）→ `0.26.12`（42）。

### 验证

- JVM 单测 + `assembleSystem`；MuMu 覆盖安装确认首页无回家/公司胶囊、设置文案含封面。

## [0.26.11] - 2026-12-22

导航进行中时顶部状态栏显示下一机动瞥视；首页与语音键可一键触发高德「回家 / 公司」（地址只在高德内设置）。

### 变更

- **状态栏下一机动（`core/live/AmapNavBridge.kt`、`ui/shell/ShellStatusBar.kt`、`core/DeskState.kt`）**：解析高德 `KEY_TYPE=10001/10003/12205` 引导帧，生成 `glanceText`（箭头 + 距离 + 路名）；导航中缩短驾驶模式胶囊，中部显示瞥视胶囊，点击进入分屏导航页；15 秒无新帧自动收回。
- **一键回家/公司（`AmapNavBridge.navigateFavorite`、`ui/pages/ScenePage.kt`、`ui/LauncherView.kt`、`core/key/KeyRuntime.kt`）**：桌面左上「回家 / 公司」胶囊；多路径广播 `KEY_TYPE 10040/10042` + `AUTO_WIDGET_GO_*` + `ecarx.navi.GO_*` 并拉起高德；不在桌面存地址。
- **语音键动作（`core/Prefs.kt`、`ui/pages/SettingsCenter.kt`）**：新增 `ACTION_NAVI_HOME=7` / `ACTION_NAVI_COMPANY=8`，方控仪表→按键增强动作 chips 含「回家」「公司」，并提示地址取自高德。
- 版本：`0.26.10`（40）→ `0.26.11`（41）。

### 验证

- 132 条 JVM 单测 / 0 failures；system APK `0.26.11-system`（versionCode 41，uid 1000）SHA-256 `E074D0B69B0E64EA7CBCF3EF7FFB0A4A2A639FDF52BFDA81DFF49FB274A8756B`。
- MuMu `127.0.0.1:16512`：注入 `AUTONAVI_STANDARD_BROADCAST_SEND` KEY_TYPE=10001 后状态栏出现「← 320 米 · 人民路」；首页「回家」拉起高德并 toast「正在导航到家（地址取自高德）」（高德未设家则提示「未设置家」）；设置→方控仪表启用按键增强后 chips 可见「回家」「公司」。证据 [00-verify-v02611.txt](docs/evidence/v0.26.11/00-verify-v02611.txt) + 5 张截图。

## [0.26.10] - 2026-12-18

壁纸改为统一可视化图库（不限制张数、缩略图 LRU 有界），日夜模式新增 4 种同步方式，设置页按 iOS/macOS 分组风格重排并修复选择器头部重叠。

### 变更

- **统一壁纸库（`core/WallpaperLibrary.kt` 新增）**：
  - 单一来源：`prefs.wallpaperLibraryId`（空 = 预设 `prefs.wallpaper`）；原来 6 个自定义/视频/GIF 开关（`wallpaperCustom`、`videoWallpaperEnabled`、`gifWallpaperEnabled`、`wallpaperDefaultDayNight` 等）只在启动时由 `migrateLegacy(context, prefs)` 一次性迁移进图库并清空，不再参与渲染/轮播/横滑判断，消除旧优先级矩阵与日夜槽冲突。
  - 图库按 `img_<ts>.jpg` / `vid_<ts>.mp4` / `gif_<ts>.gif` 命名（旧文件迁移为 `img_legacy_day.jpg` 等），静态与 GIF 存应用私有 `filesDir/wallpaper_library`，视频存 `getExternalFilesDir("wallpaper_library")`（Android 9/10 无需放宽存储权限，mediaserver 可按路径读取）。
  - 缩略图统一 480×270 JPEG 落盘 `cacheDir/wallpaper_thumbs`，内存 LRU 上限 48 张、全屏大图单槽缓存；异步逐张生成并回填，张数不设硬上限。
  - `CustomWallpaper` 抽出 `importToFile` / `importUriToFile` / `decodeBytesToFile`；`BackgroundView` 与 `GlassBackdrop` 改读 `WallpaperLibrary`；`LauncherView` 新增统一 `applyWallpaper()`（GIF > 视频 > 图片单一分支）；`MainActivity` 导入入口改为按类型打开应用内选择器。
- **设置 → 壁纸（`ui/pages/SettingsCenter.kt`）**：
  - 预设风景下方新增「自定义壁纸 · N 项」4 列缩略图网格，与预设一致的选中描边 + 对勾；非照片类型显示「动图/视频」角标，右上角 × 删除；空态提示「还没有自定义壁纸」。
  - 右上角「＋ 照片 / ＋ 视频 / ＋ 动图」三段胶囊入口；导入成功自动选中生效并 toast；切换预设/自定义统一写 `wallpaperLibraryId` 与 `wallpaperDefaultDayNight`。
  - 壁纸页纳入设置中心滚动分支，内容随网格行数增长可滚动；轮播区始终位于网格下方。
- **选择器头部（`ui/pages/WallpaperPickerPage.kt`）**：路径文本按 1440 宽截断并加 214px 分隔线；「↑ 上一级」移到右上 `(1648,168)-(1782,204)`，与路径/关闭按钮不再重叠。
- **日夜模式多同步源（`core/DayNightSync.kt`、`core/LightSensorPolicy.kt`、`core/live/LightSensorBridge.kt`、`VehicleBridge`、`Prefs` 新增/修改）**：
  - 新增 `theme_auto_source`：`time`（06:00 日间 / 18:00 夜间）、`amap`（随高德导航日夜广播）、`light`（环境光传感器，带 12/40 lux 回差防抖）、`headlight`（原车 AdaptAPI 日夜信号 2101248，映射 2101249=日 / 2101250=夜）。
  - 自动模式下 `Prefs.nightMode` 经 `DayNightSync.resolve` 解析；所选信号暂缺时自动降级跟随时间，界面状态行显示来源与降级原因，不出现逻辑冲突。
  - `LauncherView` 挂载/卸载时启停 `LightSensorBridge`；`checkAutoTheme` 在来源/状态变化时重绘设置浮层并记录当前来源。
- **设置 → 日夜模式 UI**：外观主题分组（日间/夜间/自动 + 琉璃质感）、自动同步方式 2×2 卡片（图标 + 标题 + 说明 + 单选，点选即切到自动并保存）、当前外观状态卡（当前外观 + 系统时间 + 来源/降级状态）、主题色分组整体下移并随页面滚动。
- **单测**：新增 `WallpaperLibraryAndDayNightTest.kt`（10 条：日夜来源规范化/时间窗/各信号与回退/原车信号映射、光感回差与非法采样、库文件命名/唯一 ID/旧开关优先级迁移/删除当前项清理）；总 103 条 / 20 类。
- 版本：`0.26.9`（39）→ `0.26.10`（40）。

### 验证

- 103 条 JVM 单测（20 类）全部通过；三变体 + 车机副本验签通过：debug 5,291,756 B（`7d84998e…3d47c0991`）、release 4,499,309 B（`d54c6c32…9bfa039c`）、system/车机副本 4,500,609 B（`70211337…ec2a7df`）。
- MuMu 127.0.0.1:7555（Android 12，1600×900）仅覆盖安装 system 包 `0.26.10-system`（versionCode 40，uid 1000）：壁纸页显示迁移后的动图/视频缩略图网格；通过应用内选择器导入 `Download/test_wall.png` 成功并立即生效（toast、选中描边、当前壁纸文案、桌面背景同步变化）；点预设恢复、点动图切换、× 删除均生效；选择器路径与「↑ 上一级」无重叠；日夜模式 2×2 四种同步方式可点选，切「跟随光感」显示「环境光传感器暂无采样，暂时跟随时间」，滚到底部色带与提示完整可见，无崩溃/ANR。证据 [00-verify-v02610.txt](docs/evidence/v0.26.10/00-verify-v02610.txt) + 6 张截图。

## [0.26.9] - 2026-12-18

- 主动进入双侧分屏或在分屏卡上选应用时，先复用已内嵌任务。确认是所选应用的独立后台进程或唯一外部任务后，停止应用再在对应虚拟屏启动。可能打断导航、播放或未保存的操作。
- 修复 MuMu 右侧多余标签。保留视频详情页所需的受信显示，按任务通知宿主关闭对应标签。车机不依赖 MuMu 接口。

## [0.26.8] - 2026-12-18

第二页分屏音乐卡歌词支持自动换行（最多两行），解决长句被单行省略号截断；高亮擦除跨行连续。

### 变更

- **歌词折行（`ui/pages/NavPage.kt`）**：
  - `wrapLines(text, size, maxWidth, maxLines, bold = false)` 新增 `bold` 宽度测量；中文逐字折行，英文等带空格文本优先在靠近行尾的空格处断词（`space >= slice.length / 2`），避免截断单词并跳过换行后的空格；超过行数时末行仍用 `Ui.fitText` 追加省略号兜底。
  - `drawMediaCard` 主歌词 / 上句 / 下句由单行 `Ui.fitText` 改为各最多 2 行：主歌词以 `LYRIC_MAIN_OFFSET = 420` 为中心上下展开，行高 `LYRIC_LINE_HEIGHT_FACTOR = 1.28`；上句块底边位于主歌词块顶部上方 `LYRIC_LINE_GAP = 26`、下句块顶部位于主歌词块底部下方 26；最坏 2+2+2 行仍位于 meta 行与进度条（584）之间，不重叠。
  - 高亮擦除按各行实测宽度之和计算总宽，`wipe` 连续分配：第一行填满后剩余进度继续擦除第二行，逐行 `clipRect` 叠加 `accentLight`，实现跨行连续高亮。
  - 清理不再使用的 `LYRIC_PREV_OFFSET` / `LYRIC_NEXT_OFFSET`，新增 `LYRIC_LINE_GAP` / `LYRIC_LINE_HEIGHT_FACTOR` 常量。
- 版本：`0.26.7`（37）→ `0.26.8`（38）。

### 验证

- 93 条 JVM 单测（17 类）全部通过；三变体 + 车机副本验签通过：debug 5,250,416 B（`c6dfb780…12e5be09`）、release 4,468,525 B（`3d23ae1f…46e1cb51`）、system/车机副本 4,469,821 B（`1d8805a4…81f12d4`）。
- MuMu emulator-5560 安装 `0.26.8-system`（versionCode 38，uid 1000），网易云音乐播放《Hong Kong (feat. ...)》：第二页音乐卡主歌词由“And in the morning we turne...”改为两行 `And in the morning we` / `turned to strangers`（无省略号、与上/下句及进度条/控制键无重叠）；放大图确认第一行全蓝、第二行 `turn` 蓝 + `ed to strangers` 黑，高亮跨行连续；另一句中文歌词单行布局正常。证据 [00-verify-v0268.txt](docs/evidence/v0.26.8/00-verify-v0268.txt) + 3 张截图。

## [0.26.7] - 2026-12-18

优化歌词高亮/进度同步：修复时间基准与倍速、增加 20fps 本地歌词推进与会话事件即时回调。

### 变更

- **修复位置时间基准与倍速（`core/media/MediaBridge.kt`、`core/Lyrics.kt`）**：
  - 新增纯函数 `extrapolatePositionMs(baseMs, updateTimeMs, nowMs, speed, durationMs)`：elapsed 截断负值、speed 非法/为 0 回退 1x、结果限制在 `[0, duration]`。
  - `MediaBridge.snapshot()` 原用 `SystemClock.uptimeMillis() - lastPositionUpdateTime`，但 `PlaybackState` 的 `updateTime` 是 `SystemClock.elapsedRealtime()` 时基（AOSP `PlaybackState.java` 文档确认），休眠后会造成负值/位置冻结或滞后；现改用 `elapsedRealtime()` 并乘 `playbackSpeed`，快照新增 `playbackSpeed`。
  - QQ 通道记录 `qqReceivedAt`，`qqSnapshot` 在广播间隔内按倍速 1x 补间 `curr_time`，避免歌词静止。
- **新增会话变化即时回调**：`MediaBridge.onSessionStateChanged` + `bindControllerCallback()` 为选中 `MediaController` 注册 `onPlaybackStateChanged/onMetadataChanged`，切会话时反注册旧回调；QQ 新广播也触发；桌面收到后立即 `syncMediaState()`，暂停/播放/切歌/seek 不再等 1 秒轮询。
- **桌面 20fps 歌词推进（`ui/LauncherView.kt`）**：
  - 抽出 `syncMediaState()` 并记录锚点（位置、elapsedRealtime、倍速）；新增 `mediaTicker`（`MEDIA_TICK_MS=50L`），仅在桌面可见、无浮层、播放中且有歌词时运行（首页看歌词开关、第二页看是否音乐卡模式），本地锚点推算位置并重算 `lyricIndex/lyricWipe`，只重绘当前页/Dock/悬浮 Dock，不重复拉取封面元数据。
  - `onResume` 立即同步；`showPage`/`closeOverlay`/`invalidateMedia` 调度 ticker；`showOverlay`/`onLauncherStopped`/`onLauncherDestroyed`/`onDetachedFromWindow` 停止 ticker；`seekMedia` 更新锚点；原 1 秒 ticker 继续负责时钟/天气/导航/车控与 InstrumentBridge 上报。
- **单测**：`LyricsTest` 新增 `playbackPositionExtrapolatesWithRealtimeAndSpeed`；总 93 条 / 17 类。
- 版本：`0.26.6`（36）→ `0.26.7`（37）。

### 验证

- 93 条 JVM 单测（17 类）全部通过；三变体 + 车机副本验签通过：debug 5,247,456 B（`2d8ef9e2…b7b939f0`）、release 4,467,125 B（`160dc82a…f74ef698`）、system/车机副本 4,468,421 B（`1e5bc0bd…d8c6520daf`）。
- MuMu emulator-5560 安装 `0.26.7-system`（versionCode 37，uid 1000），网易云音乐播放《演员》《谢谢一辈子》：首页逐字高亮连续推进并正确切行（间隔约 1 秒两张截图对比）、第二页音乐卡同步高亮、切歌自动更新；暂停→播放状态 3→2→3 即时同步；CPU 约 3.7%、无崩溃/ANR。证据 [00-verify-v0267.txt](docs/evidence/v0.26.7/00-verify-v0267.txt) + 3 张截图。

## [0.26.6] - 2026-12-18

修复常驻底部状态栏（Dock 悬浮窗）未使用最高层级的问题：system 包改为 `TYPE_SYSTEM_ERROR(2010)`，覆盖所有应用与系统栏。

### 变更

- **悬浮窗类型优先级（`LauncherView.overlayWindowTypes()`）**：
  - 修复前因先判断 `Settings.canDrawOverlays(context)` 直接返回 `TYPE_APPLICATION_OVERLAY`(2038)，system 包也从未走到 `TYPE_SYSTEM_ERROR`(2010) + `INTERNAL_SYSTEM_WINDOW` 分支（实测日志 `type=2038`）。
  - 现在：`INTERNAL_SYSTEM_WINDOW` 已授权时优先 `TYPE_SYSTEM_ERROR`(2010)，失败回退 `TYPE_APPLICATION_OVERLAY`(2038)；无该权限的 debug/release 包保持 `TYPE_APPLICATION_OVERLAY`。
  - 移除 `TYPE_SYSTEM_OVERLAY`(2006) 候选（Android 12 `DisplayPolicy` 会强制 `FLAG_NOT_TOUCHABLE`，不可点击）；清理未使用的 `Settings` 导入。
- **层级说明**：Android 12 `WindowManagerPolicy` 层级表中 `TYPE_APPLICATION_OVERLAY=12` 低于输入法 15/状态栏 17/通知栏 19/导航栏 24/25；`TYPE_SYSTEM_ERROR=27` 为可交互类型最高，仅低于系统内部放大/指针/无障碍等 28–35 层。
- **实测**：MuMu emulator-5560 上网易云音乐全屏时 Dock 窗口 `ty=SYSTEM_ERROR`、`mBaseLayer=271000`（高于 NotificationShade 191000 / StatusBar 171000 / InputMethod 151000 / ScreenDecor 251000），截图完整显示在最上层，点击 Dock 主页键正常回桌面；普通非 system 包仍按 `APPLICATION_OVERLAY` 运行。
- 版本：`0.26.5`（35）→ `0.26.6`（36）。

### 验证

- 92 条 JVM 单测（17 类）全部通过；三变体与车机副本验签通过：debug 5,239,948 B（`e2486e22…56594b43`）、release 4,461,441 B（`9b81f7ff…1dbd01b9`）、system/车机副本 4,462,741 B（`16fb2ed2…547685679`）。
- MuMu emulator-5560 安装 `0.26.6-system`（versionCode 36，uid 1000）：Dock 覆盖所有应用与系统栏，触摸正常；证据 [00-verify-v0266.txt](docs/evidence/v0.26.6/00-verify-v0266.txt) + 截图。

## [0.26.5] - 2026-12-18

顶部状态栏进一步精简为 48 设计像素的紧凑样式，并同步缩小控件与适配所有顶部锚定面板。

### 变更

- **状态栏高度 64 → 48（设计像素）+ 控件同步收窄**：
  - `Design.STATUS_BAR_H = 48f`；`ShellStatusBar` 中心 `cy=24`：齿轮圆心 (56,24) 半径 18、图标 22，命中区 20..92×0..48；驾驶模式胶囊 86..260×8..40（高 32）、圆点半径 7/3.5、字号 17，命中区 80..266×2..46；右侧时间 20 粗体、百分比 17、图标 22/20/18、温度/城市 18/17，间距收紧并保持同轴居中。
  - `PageDotsView`：胶囊 126×28、激活条 34×8、圆点 8、间隔 10；`LauncherView` 放置 `(886,6,148,36)` 使胶囊在 48 高状态栏内居中；壁纸横滑带顶部随 `STATUS_BAR_H` 变 48。
- **页面/浮层适配**：
  - `NavPage.CARD_TOP=48`，卡片高度 912→928（底边 976 不变），内嵌地图/媒体区域自动增高。
  - `DrawerPage`：面板 48..952，标题/副标题/搜索/关闭/清空/网格整体再上移 16（标题 114、副标题 162、行 84..144、网格裁剪 182..902、起始 190）。
  - `RecentsPage`：`PANEL_TOP=48`、`PANEL_H=884`（底边保持 932）。
  - `SettingsCenter`：左/右面板与底部 scrim 顶部改为 48，关闭按钮 70..122，页面标题中心 y=100（与关闭按钮对齐，左栏随面板自动上移）。
  - `AppManagerPage` / `AutoStartPage` / `BootAppsPage`：面板顶 48，返回/关闭/安装按钮 78..134，标题 98，筛选/开关/列表与副标题整体上移 16。
  - `ScenePage`：首页日期/大时钟/歌词/天气整体上移 16，保持与原状态栏比例一致的顶部留白。
- 版本：`0.26.4`（34）→ `0.26.5`（35）。

### 验证

- 92 条 JVM 单测（17 类）全部通过；三变体构建与车机副本验签通过：debug 5,240,352 B（`f4d5c6cd…52a94cb3`）、release 4,461,589 B（`cf9998ea…23e0729`）、system/车机副本 4,462,889 B（`0ad4ce38…d8b660f`）。
- MuMu 实例 3（`emulator-5560`，Android 12，1600×900）覆盖安装 `0.26.5-system`（versionCode 35，uid 1000）：首页/设置中心/导航页/应用抽屉/最近任务/应用管理页均验证紧凑状态栏与面板适配、无重叠截断；齿轮与页面胶囊点击正常、无崩溃；单 home 任务（#847）与单窗口保持。证据：[00-verify-v0265.txt](docs/evidence/v0.26.5/00-verify-v0265.txt) + 6 张截图。

## [0.26.4] - 2026-12-18

缩小顶部状态栏并适配页面；修复同一桌面出现重复任务/重复「E03桌面」标签的问题。

### 变更

- **顶部状态栏高度 84 → 64（设计像素）与适配**：
  - `Design.STATUS_BAR_H = 64f` 统一口径；`ShellStatusBar` 中心 `cy=32`，齿轮/驾驶模式胶囊/右侧城市天气 WiFi 电量时间重新居中（齿轮命中 20..90×4..60，胶囊 86..276×12..52）。
  - `LauncherView` 状态栏视图高度 64；页面指示胶囊 y 14→6（居中）；首页壁纸横滑手势区顶部 84→64。
  - `NavPage.CARD_TOP = Design.STATUS_BAR_H`：第二页左右卡片顶部上移 20，高度 892→912（底边仍 976），内嵌虚拟屏区域随 `mapInnerRect()/mediaEmbedRect()` 自适应。
  - `DrawerPage` 面板 64..952，标题/搜索/关闭/清空上移 20，网格裁剪 198..902，起始 y 206；`RecentsPage` `PANEL_TOP=STATUS_BAR_H`、`PANEL_H=868`（底边保持 932），内容随之上移 20。设置中心及其它浮层原本不低于 64，未受影响。
- **桌面单任务归一化（修复重复「E03桌面」标签）**：
  - 根因：MuMu 顶部标签由 Android 任务驱动（`RecentTaskMonitor` 的 `VAddressShellNotifier#notifyOpenTab/notifyCloseTab`，id=`task:<taskId>`）。Android 12 上 HOME+LAUNCHER+singleTask 桌面若先以非 HOME 方式（LAUNCHER 意图、显式组件、MuMu 商店安装后自动打开等）启动，会先建一个 `type=standard` 任务；随后按 HOME 时系统在 home root task 新建 `type=home` 实例，形成两个 MainActivity 实例/窗口和两个「E03桌面」宿主标签。
  - 修复：`MainActivity.homeIntent(context, openSplit)`（`ACTION_MAIN + CATEGORY_HOME + 显式组件 + NEW_TASK`，可选 `EXTRA_OPEN_SPLIT`）供 `BootReceiver`、`LauncherBackendService` 通知点击、`TaskScheduler` 自动任务与 `LauncherView.bringLauncherFront()` 使用；`MainActivity.onCreate` 对非 HOME 意图先转入 HOME 任务并 `finishAndRemoveTask()` 结束当前标准任务；HOME 启动及 HOME `onNewIntent` 时通过 `ActivityManager.appTasks` 按 `packageName` 过滤清理同包遗留任务（避免 system 共享 uid 1000 下误清理其他 uid 1000 应用任务）；`onNewIntent` 同时支持 `EXTRA_OPEN_SPLIT`。
  - 实测（MuMu 实例 3，Android 12，1600×900）：HOME 启动仅 1 个 home 任务；显式/LAUNCHER 启动均先建标准任务→转入 home 任务→`notifyCloseTab` 关闭标准标签，最终只剩 1 个 home 任务；重复 HOME 与 `--activity-multiple-task` 均不新增任务；最终 `0.26.4-system`（34）仅 1 个 home 任务与 1 个 MainActivity 窗口；截图见 `docs/evidence/v0.26.4/`。
- **调研**：[调研案例.md](docs/调研案例.md) §21 记录 Android 任务/返回堆栈与 HOME 任务模型、MuMu RecentTaskMonitor 标签联动、桌面单任务方案与顶部状态栏紧凑化参考；未复制外部代码或引入依赖。
- 版本：`0.26.3`（33）→ `0.26.4`（34）。

### 验证

- 92 条 JVM 单测（17 类）全部通过；三变体构建与车机副本验签通过：debug 5,858,512 B（`11ac9d91…f95a501`）、release 4,461,537 B（`d8fe5b5d…7ce72e673`）、system 4,462,833 B（`8b448291…742fc36df9`），车机副本与 system 同字节。
- MuMu 实例 3（`emulator-5560`，Android 12，1600×900）覆盖安装 `0.26.4-system`（versionCode 34，uid 1000）实测状态栏/导航页/抽屉/最近任务/设置页适配与单任务归一化。证据：[00-verify-v0264.txt](docs/evidence/v0.26.4/00-verify-v0264.txt) + 5 张截图。

## [0.26.3] - 2026-12-17

- 分屏加载占位延迟：左右 `MapEmbed` 已有首帧时，切回分屏/重载只保留画面并排程 500ms；新首帧到达即取消，`onFailed` 仍立即回退失败占位。超过 500ms 才显示「正在加载 / 选择分屏应用」，并写 `E03/NavUI` 日志供验证。未改 `MapEmbed` 的 VirtualDisplay/PiP 逻辑。
- 默认打包名统一为项目名：debug/release/system 各自输出 `viniLauncher.apk`，验签车机副本为 `viniLauncher-车机版.apk`；`tools/install_device.sh` 与文档路径同步。
- 云端更新默认发布 system 变体（版本名带 `-system`），不再上传 debug/release；在线更新检查接口参数保持 `platform=e03&channel=stable`。
- 调研：Android `ContentLoadingProgressBar`（延迟显示避免 flash）、Apple HIG Loading / Progress Indicators、Material 3 与 NN/g 的 200ms/1s 反馈门槛；未复制外部代码或引入依赖。

## [0.26.2] - 2026-12-17

- 新装默认日间云蓝，保留旧模式与配色。新增色号编辑、色块预览和输入校验，调整琉璃高光与边缘反射。拖动色带复用壁纸模糊缓存。
- 主动进入分屏时，左右两侧分别复用内嵌任务，或在核实唯一主屏任务并移除后重新内嵌。任务归属不明时保留原任务。自动任务与后台检查不移除主屏任务。

## [0.26.1] - 2026-12-17

- `assembleRelease` 同时交付普通包与 `release/E03-system-车机版.apk`。车机副本来自 system，校验 APK 签名、指定证书、共享身份和分屏权限声明。缺平台密钥时 release / system 构建失败。实车仍需匹配固件的 OEM 证书和系统授权。
- 首页点续航进入车况、行程账本和场景，胎压卡只展示数据。首屏可选剩余油量，直接看需加升数和费用。油价、标号沿用最近输入，可带入记录并核对后保存。

## [0.26.0] - 2026-12-17

车辆状态 → 行程账本、记录加油浮层、玻璃琉璃质感主题，以及续航卡加油估算优化。

### 新增

- **车辆状态浮层（首页胎压卡进入）**，三个 tab：
  - **车况**：续航 / 油量 / 总里程 + 四轮胎压 + 空调摘要 + 车控写入状态；未连接车辆时数值显示「—」，不伪造实车数据。
  - **行程账本**：本月里程 / 平均油耗 / 估算油费 / 本月时长；行程子 tab 支持最近 4 条 / 全部记录、单条删除、清空本月 / 全部；加油子 tab 有本月汇总与记录列表。自动入账算法按参考 App（LynkDesk 1.0.1432）字节码口径移植：READY 且移动（总里程 / 小计里程增长 ≥1m 或车速 >3）开始行程；连续 10 分钟没动或熄火 30 秒结算；90 秒冷却；里程两来源差 >1.5km 取较大者；仪表小计时长与墙上时钟差 >3 分钟以仪表为准；油量优先小计油耗 → 油位差 → 怠速油耗 → 平均油耗估算。
  - **场景**：冬季上车 / 雨天除雾 / 夏天降温，一键写入空调 `ClimateState`（经 AdaptAPI 下发）。
- **记录加油浮层**：日期（今天，只读）+ 总里程（可空，实车预填）+ 加油量 + 单价（预填上次油价）+ 标号 92/95/98 + 备注；总价按「加油量 × 单价」实时计算；保存写入本地账本并跳到加油 tab；真实 EditText 输入（设计坐标定位，随内容缩放）。
- **玻璃琉璃质感主题（默认开启）**：`Ui.card` 统一入口贴壁纸 192×108 缩略图的分离盒式模糊底 + 顶部高光 + 琉璃渐变描边（描边左上角强调色辉光）；日 / 夜两套色调，alpha 随「卡片透明度」滑杆按比例缩放；视频壁纸时使用透明贴图保持黑底观感，无模糊底时自动回退普通卡片。设置 → 外观主题新增「玻璃琉璃质感」开关，「恢复默认布局与风格」一并恢复为开启。
- **续航卡加油估算优化**：油箱容量默认 50L 并加副标题说明；保留手填油价 / 剩余油量（升或百分比）、车辆读数一键切换。

### 变更

- `Prefs` 新增 `glass_theme`（默认 `true`）；`tank_liters` 默认值改为 `"50"`。
- 行程账本持久化：`e03_trip_ledger / ledger_json_v1`（SharedPreferences 存 JSON，`JsonLite` 编解码，损坏或为空回退空账本）。
- 行程自动入账只在 `VehicleBridge.isReal` 时喂真实 AdaptAPI 信号（总里程、油量百分比换算升数），不向账本写入模拟数据。

### 修复

- **TripLedger JSON 恢复丢失进行中行程**：`active` 节点实际写的是对象，恢复时却按数组读取，重启后进行中的行程会丢；改为按对象读取，并补回归测试。

### 测试

- 新增 `TripLedgerTest` 7 条（启动 / 熄火结算 / 怠速入账 / 仪表时长与里程差 / JSON 往返与容错 / 月汇总与清空 / 上限与进行中预览）、`GlassFxTest` 4 条（盒式模糊 / tint 透明度缩放 / 描边高光日夜值）；全仓 88 条 / 17 类，debug、release、system 三变体各跑一遍全部通过。

### 文档

- `docs/调研案例.md` §17：玻璃拟态 / Liquid Glass / 背景模糊 / 油耗行程账本 50+ 例与取舍。
- README、`docs/配置.md`、`docs/接口文档.md`、`docs/验收对照.md`、`docs/evidence/v0.26.0/` 同步。
- `version.properties`：`0.25.0`（29）→ `0.26.0`（30）。

### 验证

- 88 条 JVM 单测（17 类）通过；debug / release / system 三变体构建并验签通过（大小与 SHA-256 见 evidence）。
- MuMu `127.0.0.1:16512`（`emulator-5562`，Android 12）覆盖安装 `system` 包实测：胎压卡进入车辆状态、行程账本空态与汇总、记录加油保存 / 打开加油 tab、删除与清空、场景一键应用、设置玻璃主题开关与日 / 夜对比、续航卡默认 50L 估算；crash=0。

## [0.25.0] - 2026-12-17

- 常驻 Dock 跟随显示区域调整，保留手动收起。MuMu 独立应用标签按物理屏挂载，系统限制悬浮窗的页面仍遵守系统策略。
- 已选右侧应用可从快捷应用、抽屉和播放器入口打开。回首页断开输出，返回复用任务。网易云车机版避免双开，已有外部单任务时保留占用提示。
- 点击续航卡可估算加满升数和费用。保存油箱容量和油价，油量缺失时可手填升数或百分比。移除示例续航和油量。

## [0.24.3] - 2026-12-17

修复卸载已成功却提示失败的问题，并完善 ADB 调试页用于真机联调；调研真机联调除 ADB 外的可集成方案。

### 修复

- **卸载「已成功却提示失败」（`AppManager`、`DrawerPage`、`AppManagerPage`）**：
  - 根因：Android 12+ 结果回调 `PendingIntent` 带 `FLAG_IMMUTABLE`，系统无法把 `EXTRA_STATUS` 等 extras 写入回调 Intent，读取默认值 `STATUS_FAILURE=1` 误判失败。
  - `PendingIntentFlags.resultUpdate()`：API 31+ 显式 `FLAG_MUTABLE(0x02000000)`、API <31 使用 `FLAG_UPDATE_CURRENT`；`uninstall()` 与 `installApk()` 共用。
  - `uninstallSucceeded(status, stillInstalled)`：`status == STATUS_SUCCESS || 包已不存在` 才算成功；卸载结果日志补充 `stillInstalled/ok`；去掉「正在卸载…」中间 Toast，最终结果 Toast 立即显示。

### 新增 / 变更

- **ADB 调试真机联调增强（`AdbDebug`、`AdbBridge`、`SettingsCenter.drawAdb`）**：
  - 顶部「联调连接」卡片：大号 `adb connect IP:5555` + 「复制命令」（剪贴板/Toast/日志）+ 可连接/未就绪状态；`localIPv4()` 优先 wlan/eth/热点等局域网接口，跳过蜂窝/隧道接口。
  - `enableWirelessSession()`：写端口并重启 adbd 后等待 5555 监听；未监听且具 `MANAGE_USB` 时借 USB 功能位点火再切端口重试；最终未监听如实返回失败「无线 ADB 未生效」。
  - 自动开关打开时立即执行完整链路（USB→`enableUsbSession`，无线→`enableWirelessSession`）；操作行新增「刷新状态」（后台线程重读）；「开发者选项」AOSP 组件失败回落 `Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS`。
  - 状态区重排为 8 行（身份/开发者选项/USB 调试/ADB 服务/无线端口/本机 5555/恢复记录/前置检查），整页在 1080 面板内不溢出。
- **测试**：新增 `AdbDebugTest` 3 条（连接命令格式/占位、USB 点火成功、无 MANAGE_USB 失败回滚）+ `AppManagerTest.uninstallSucceeded` 1 条，全仓 74 条 / 14 类。
- **调研**：`docs/调研案例.md` §15（卸载误报根因 + 真机联调 72 例与推荐路线：ADB 主路径、局域网 Web 调试台、截屏/远程控制、云端诊断、RNDIS 等）。
- **文档/服务端**：`docs/evidence/v0.24.3/`（`00-verify-v0243.txt` + 8 张截图）、README/配置/接口/验收/索引同步；`pgsql/launcher_cloud_seed.sql` 版本更新为 28/0.24.3，上传 `e03-launcher-0.24.3-system.apk` 并替换线上版本记录（云端应用仍为高德地图/ES文件浏览器）。
- `version.properties`：`0.24.2`（27）→ `0.24.3`（28）。

### 验证

- 74 条 JVM 单测（14 类）通过；debug 5,083,180 B / release 4,332,261 B / system 4,333,557 B（`31297eb3…dace75a6`，`0.24.3-system`/28）三变体构建并验签通过。
- MuMu `emulator-5562` 实测：修复前复现卸载 `status=1` 误报；修复后卸载 HY仪表方控助手 `status=0 stillInstalled=false ok=true`、抽屉 18→17 并弹「已卸载」；应用管理安装备份 APK `ok=true status=0 INSTALL_SUCCEEDED`；ADB 调试页复制命令成功、刷新显示「状态已刷新」、开启无线 ADB 后 5555/running/adb_enabled=1/恢复记录 有·无·有、恢复全部设置并重启后原值恢复；crash=0。
- 线上 `update/check?versionCode=27` 返回 `hasUpdate=true 0.24.3`；新包 Range 206，旧 0.24.2 包 404。

## [0.24.2] - 2026-12-17

全部应用抽屉新增长按上下文菜单（参考 iOS HIG Context Menus / macOS HIG / Nova·Lawnchair 等），支持卸载、禁用（冻结）等常用管理操作。

### 新增

- **全部应用抽屉长按管理（`DrawerPage`、`LauncherView.openDrawer`、`Ui.Icons`）**：
  - 长按 450ms（移动 >12 设计像素/滑动取消，选择器模式不启用）触发触感并弹出锚定图标的毛玻璃上下文菜单（宽 384，header 图标/名称/版本/包名，行高 54，面板加深蒙层，上下左右按位置自适应夹紧）。
  - 操作：应用详情（系统应用详情页）、强制停止、清除缓存、禁用（冻结）/启用、清除数据、卸载（红色粗体置底 + 分隔线）；`AppManager.isProtected` 受保护应用只显示 应用详情/清除缓存。
  - 确认弹窗：禁用/清除数据/卸载 走 760×320 iOS Alert 风格确认框（取消返回菜单）；卸载前 `extractApk` 备份到 `Download/E03Backup` 后 `uninstall`；禁用后立即从抽屉隐藏并提示到「设置 → 应用管理 → 已禁用」恢复；操作后刷新 `InstalledApps` 并回调 `onMutated` 同步快捷卡/右侧分屏。
  - `Icons.Kind` 新增 `LOCK`、`TRASH` 线性图标；抽屉副标题/底部提示补充「长按图标可管理」。
- 文档：`docs/调研案例.md` §14（18 项 iOS/macOS/Android 桌面与冻结工具调研）、`docs/evidence/v0.24.2/`（`00-verify-v0242.txt` + 5 张截图）；README/docs/接口文档/配置/验收/索引同步。

### 变更

- `version.properties`：`0.24.1`（26）→ `0.24.2`（27）。
- 服务端：`pgsql/launcher_cloud_seed.sql` 版本更新为 27/0.24.2，上传 `e03-launcher-0.24.2-system.apk` 并替换线上版本记录（云端应用仍为高德地图/ES文件浏览器）。

### 验证

- 70 条 JVM 单测（13 类）通过；debug 5,074,640 B / release 4,326,697 B / system 4,327,993 B（`882528ee…af78a4f48c`，`0.24.2-system`/27）构建成功。
- MuMu `emulator-5562` 实测：长按 ES文件浏览器 弹出 6 项菜单；确认弹窗取消正常；清除缓存 `ok=true`；应用详情跳转 `InstalledAppDetails`；受保护「设置」仅显示 2 项；禁用红绿灯领航后 `enabled=3`、抽屉 17→16 并提示恢复；重新启用后抽屉刷新回 17；crash=0。
- 线上 `update/check?versionCode=26` 返回 `hasUpdate=true` 0.24.2；APK Range 请求 206。

## [0.24.1] - 2026-12-17

按反馈替换云端应用列表、去掉界面来源网站，并在关于页补充作者与免责声明。

### 变更

- **云端应用列表替换（服务端数据 + 种子）**：`biz_launcher_app` 与 `pgsql/launcher_cloud_seed.sql` 由 2 个示例替换为 **高德地图**（`com.autonavi.amapauto` 9.5.0.600013 / versionCode 26000001 / 154,947,836 B / `amap-auto-9.5.0.600013.apk` / 导航）与 **ES文件浏览器**（`com.estrongs.android.pop` 4.4.3.6 / versionCode 10352 / 64,302,116 B / `es-file-explorer-4.4.3.6.apk` / 工具）；旧示例 APK 与 0.24.0 包从站点移除；线上版本表更新为 0.24.1（26）。
- **界面去掉来源网站显示（`SettingsCenter`）**：云端应用顶部改为「已上架 N 款应用」；在线更新加载文案改为「正在检查更新…」、底部说明改为「下载后会自动校验大小与 SHA-256，校验失败会删除残包并提示重试」；界面不再出现 `muxuetianyin.cn`。
- **关于页作者与免责声明（`SettingsCenter.drawPage/drawAbout`）**：`about` 纳入右侧滚动分支（`rightMaxScroll=180`）；新增「关于作者」分组（984..1200）：作者 **Suzuriel** + 「个人爱好开发 · E03 车机桌面」+ 三行免责声明（个人爱好开发、仅供测试交流、免费不担保；风险自负、车控注意安全、遵守交规；欢迎反馈、转载请注明作者）。
- 版本 `0.24.0`（25）→ `0.24.1`（26）；更新 README/docs 配置/接口/验收/索引/证据 `docs/evidence/v0.24.1/`。

### 验证

- 70 条 JVM 单测（13 类）通过；debug 5,050,252 B / release 4,306,177 B / system 4,307,477 B（`9d383dcd…67c3cd`，`0.24.1-system`/26）构建成功。
- 公网接口 `app/list` 返回高德地图/ES文件浏览器；三 APK Range 请求 206；`update/check?versionCode=25` 返回 `hasUpdate=true` 0.24.1；模拟器覆盖安装 0.24.1-system 成功（uid 1000、crash=0），云端应用页无来源网址、关于页滚动显示作者与免责声明完整。
- 说明：ES 4.4.3.6 @Balatan 为第三方修改签名，与模拟器旧版 ES 4.3.0.1 签名不同，直接覆盖安装会被 PackageInstaller 拒绝，需先卸载旧版 ES；高德与本机已装版本一致显示「已安装」。

## [0.24.0] - 2026-12-17

补充云端应用与在线更新（车机端页面 + 后端接口 + 部署到 `muxuetianyin.cn`），并按图一红框优化按键增强页 UI。

### 新增

- **云端服务客户端（`core/cloud/CloudApi.kt`、`core/cloud/CloudCenter.kt`、`LogTags.UPDATE`）**：
  - `CloudApi`：`BASE_URL=https://muxuetianyin.cn`、`GET /app-api/launcher/app/list`、`GET /app-api/launcher/update/check?versionCode=&platform=e03&channel=stable`；`CloudApp`/`UpdateInfo`/`Result` 数据类；纯 Kotlin `parseAppsResponse/parseUpdateResponse`（校验 `code==200`、兼容 Jackson 长整型字符串、跳过缺字段坏条目）、`formatBytes`；10 秒超时 HttpURLConnection。
  - `CloudCenter`：单例状态机（应用列表/更新检查/下载安装进度/速度/阶段/结果消息，云端应用与更新消息分离）、单线程后台执行 + 主线程回调、`bind/unbind` 驱动设置页刷新；`installApp/installUpdate` 下载到 `cacheDir/cloud/`，复用 `FileDownload` 校验长度 + SHA-256（本地同大小同摘要缓存直接复用），通过主线程 `AppManager.installApk` 静默安装；日志 `E03/ApkStore`、`E03/Update`。
- **云端应用页（`SettingsCenter.drawApkStore`）**：替换占位；货架信息组（来源/已上架数量/刷新按钮）、应用卡片（首字色块图标/名称/版本/大小/分类/描述/按钮状态：安装、更新、已安装、进度%、稍候）、下载进度条与详情、加载/空/错误占位、>6 项上下滚动（复用 p360 滚动与命中过滤）。
- **在线更新页（`SettingsCenter.drawUpdate`）**：替换占位；当前版本卡片 + 状态文本（检查中/检查失败/下载安装中/结果/发现新版本/已是最新版本）+ 检查更新按钮；新版本卡片（版本号、强制更新徽标、标题、大小、发布时间、自动换行更新日志最多 9 行、下载进度条/速度或立即更新/立即强制更新按钮）；进入页面自动检查一次。
- **图一按键增强页 UI 优化（`SettingsCenter.drawKeys`）**：方控与 Home 两组「自测」由灰色 `chipRow` 改为 `actionRow`（左侧「自测」+ 说明文字，右侧强调色操作按钮 单击/长按、单击/双击），重排分组高度与行距（方控组 586..756、Home 组 808..1052）消除按钮溢出分组底框/贴边。
- **测试**：新增 `CloudApiTest` 5 条（BaseResponse 解析含字符串数值、错误码/坏 JSON、更新字段、无更新/错误、formatBytes）；全仓 70 条 / 13 类。
- **文档与证据**：根 README、docs（配置 §4.1 云端服务、接口文档 §0、验收对照 §0、索引、调研案例 §13 云端应用商店/在线更新 56 案例）、`docs/evidence/v0.24.0/`（`00-verify-v0240.txt` + 7 张截图）。

### 变更

- `version.properties`：`0.23.1`（24）→ `0.24.0`（25）。
- `SettingsCenter`：`drawPage` 将 `apkstore` 纳入右侧滚动分支并接入 `drawApkStore/drawUpdate`；`onDetachedFromWindow` 解绑 `CloudCenter`。
- **配套后端（suzuriel-base 仓库）**：`suzuriel-module-client` 新增 `com.suzuriel.client.launcher`（`BizLauncherAppDO`/`BizLauncherVersionDO`、Mapper、VO、Service/Impl、`LauncherCloudAppController`、`LauncherCloudAdminController`）；`pgsql/launcher_cloud.sql` + `launcher_cloud_seed.sql` + `import-all.ps1`；部署 `e03-backend`/`e03-redis`/PostgreSQL 15/RabbitMQ 3.12 与 Nginx `/app-api/`、`/admin-api/` 反代至 `muxuetianyin.cn`。

### 修复

- 修正设置页在线更新状态行显示云端应用安装结果串页问题（拆分为 `updateMessage` / `lastMessage`）。
- 后端 `LauncherCloudServiceImpl` 清理命名并统一 ID 校验。

### 验证

- 70 条 JVM 单测（13 类）全部通过；`assembleDebug`（5,049,424 B）、`assembleRelease`（4,305,429 B）、`assembleSystem`（4,306,729 B，`0.24.0-system`/versionCode 25）构建成功。
- `muxuetianyin.cn` 实测：`/app-api/launcher/app/list` 返回 2 款应用、`/update/check?versionCode=24` 返回 hasUpdate=true 0.24.0、`versionCode=25` 返回 false；管理端登录后 app 列表分页/版本分页/新增/修改/详情/删除全部 code=200（无 token 401）。
- MuMu Android 12 `system` 包（`emulator-5562`）实测：云端应用列表加载 2 款 → 下载红绿灯领航 4.7MB（速度/进度/进度条）→ SHA-256 校验 → 自动安装成功（`com.mojoxing.light` 2.6.2）；在线更新显示已是最新 0.24.0、临时上架 0.24.1（强制更新）显示新版本卡 → 下载 4,306,729 B 校验后静默自更新并重启；按键增强页自测行布局正常；crash=0。证据见 `docs/evidence/v0.24.0/`。

## [0.23.1] - 2026-12-17

按使用反馈精简 360 环影设置并清理界面参考来源标注：挡位联动交给原车避免冲突、左右转向灯合并为单开关；仅改设置页文案，不改变其它功能逻辑；反编译产物归档入库。

### 变更

- **设置页去掉参考来源标注（仅文案）**：`SettingsCenter` 中「方控多媒体键接管（参考 E03Tools）」「仪表盘投屏（DIM · 参考 E03Tools）」「环境检测（参考 HYWebview 3.7）」「碰撞预警 / 雷达（参考 L工具箱 / 车速事件）」「车速事件（参考车速事件 E03 2.40）」「车门联动（参考车速事件 2.40 · 实车待验证）」「自动切换内外循环（参考车速事件 2.40 · 实车待验证）」「预设参考溯璃项目…」及对应说明行全部改为不含参考来源的表述；参考来源仅保留在文档与代码注释。复查 `app/src/main/kotlin` 的界面字符串已无来源名称。
- **移除 360 挡位联动**（避免与原车 360 冲突）：`Camera360Policy.Input`/`decide` 移除 gear/prevGear/reverseTrigger/rdTrigger/dTrigger/reverseView/rdView/npClose 与 `Action.Close`；`Camera360Link` 移除挡位读取/模拟挡位相关逻辑；`Prefs` 移除 `camera360_reverse_trigger / rd_trigger / d_trigger / np_close_v2 / reverse_view_v2 / rd_view_v2 / sim_gear`；设置 360 页移除倒档 / R→D / D 挡 / N·P 挡开关、倒车视角、R→D 视角与调试「模拟挡位」，保留「按键视角」「默认视角（车速/转向/车门）」与「视角延迟」，并注明挡位由原车处理。
- **左右转向灯合并为单开关**：`Prefs.camera360TurnLeft/TurnRight` → `camera360TurnTrigger`（`camera360_turn_trigger`，默认 false）；`Camera360Policy.Input.turnLeft/turnRight` → `turnTrigger`；双闪仍独立 `camera360Hazard`；设置页仅保留「转向灯触发 360」「双闪触发 360」「转向灯消失自动关闭 360」与关闭延时。迁移 `migrateCamera360Legacy()`：旧 `camera360_turnlamp_trigger` 或 v0.23 左/右任一开启 → `camera360_turn_trigger=true`；旧总开关开启且未设置时 → `camera360_radar_open=true`。
- **360 页重排与滚动范围**：视角与延迟（186..350）→ 碰撞预警 / 雷达（442..618）→ 车速联动（678..1028）→ 转向灯联动（1088..1326）→ 车门联动（实车待验证，1386..1478）→ 调试（模拟转向灯/车速/雷达/车门，1538..1910）；`rightMaxScroll` 1270→870。
- **单测**：`Camera360PolicyTest` 精简为 3 条（雷达+车门；减速越过阈值；转向灯左/右共用一个开关 + 双闪独立）；全仓 65 条 / 12 类。
- **反编译产物入库**：新增 [docs/reference/e03tools-ltools-speed240/jadx-output.zip](docs/reference/e03tools-ltools-speed240/jadx-output.zip)（12,946,506 B，2770 条目，含 E03Tools 1.5.4 / LTools 1.4.6 / 车速事件E03 2.40 的 jadx sources、resources 与 manifest-tree.txt）。
- 版本：`0.23.0`（23）→ `0.23.1`（24）。

### 验证

- 65 条 JVM 单测（12 类）全部通过；`assembleDebug / assembleRelease / assembleSystem` 成功；debug 4,988,448 B（`ee05e394…f271fc8`）、release 4,258,421 B（`a4129da6…7c4b784d`）、system 4,259,717 B（`25528034…a26e40c`），`0.23.1-system` / `versionCode 24` / `userId=1000`。
- MuMu（实例 3「车机测试」，127.0.0.1:16480，Android 12 1600×900）：设置→360 环影实测确认无挡位联动/倒车视角/R→D 视角/模拟挡位，转向灯联动为单个「转向灯触发 360」+ 双闪独立，全部标题与说明无参考来源标注，滚动到底部无截断。证据：`docs/evidence/v0.23.1/00-verify-v0231.txt` + 4 张截图。

## [0.23.0] - 2026-12-17

解析 E03Tools 1.5.4、LTools 1.4.6（L工具箱）、车速事件E03 2.40，按其 E03 优化思路整合并入本桌面：360 影像增强全套独立开关、方控多媒体键接管 + 按键增强、开机自启应用列表、仪表盘投屏（DIM 导航 + 媒体）、应用管理备份恢复/安装 APK、低风险车控 3 项，并完成稳定性与功能冲突修复。

### 新增/变更

- **360 影像增强全套独立开关（`core/live/Camera360.kt`、`core/Prefs.kt`、`SettingsCenter.drawCamera360`）**：
  - 取消旧总开关一票控制；倒档 / R→D / D 挡 / N·P 关闭 / 碰撞预警（雷达）触发 / 雷达消失延时关闭 / 减速触发（阈值 10/15/20/30 km/h + 自动关闭 3/5/8/10s）/ 左转向灯 / 右转向灯 / 双闪（各自独立开关 + 消失延时关闭 1/3/5s）/ 车门联动 / 超速提醒 全部独立开关。
  - `Camera360Policy.Input` 新增 `gear/prevGear/reverseTrigger/rdTrigger/dTrigger/reverseView/rdView/dView/npClose/delayMs/radarActive/radarOpen/speedKmh/prevSpeedKmh/speedTrigger/speedTriggerKmh/turnLamp/prevTurnLamp/turnLeft/turnRight/hazard/doorActive/prevDoor/doorClose` 等字段，`Action.OpenOnly` 携带 `reason`；`decide` 按 挡位 → 减速越过阈值 → 转向灯（off→left/right/hazard）边沿 → 雷达 → 车门 顺序判定；`Deduper` key 含 `gear|radarActive|speedKmh|turnLamp|doorActive`。
  - `Camera360Link` 记录 `openedBy`（挂入倒挡/倒挡切前进挡/进入前进挡/雷达/减速至阈值/转向灯/双闪/车门打开），雷达/转向灯/减速自动关闭只关闭对应触发源打开的 360（`closeIfCause`），`ignoreTriggersMinutes(5)` 静默 5 分钟；新增 `simulateTurnLamp(hazard)`、`simulateDoor`；日志 tag `E03/Cam360`。
  - `Prefs` 新增 `camera360_reverse_trigger / rd_trigger / d_trigger`（默认 false）、`camera360_turn_left / turn_right / hazard`、`camera360_turn_auto_close / turn_close_sec(3)`、`camera360_speed_auto_close / speed_close_sec(5)`、`camera360_door_trigger / camera360_sim_door`；`camera360_radar_open` 默认改为 false；`migrateCamera360Legacy()` 首次升级把旧 `camera360_enabled_v2=true` 映射为 reverse/rd/d（及未设置时的 radar_open），旧 `turnlamp_trigger=true` 映射 left/right，写 `camera360_independent_v2` 标记。
  - 设置「360 环影」页重写为分组可滚动（挡位联动 / 碰撞预警·雷达 / 车速事件 / 转向灯联动 / 车门联动 / 调试模拟输入），`rightMaxScroll=1270`；`LauncherView.toggleCam360` 不再依赖旧总开关。
- **方控多媒体键接管 + 按键增强（`core/key/KeyRuntime.kt`、`AndroidManifest.xml`、`SettingsCenter.drawKeys`、`LauncherView`）**：
  - 清单新增 `ECARX_KEY_SEEK_INC`、`ECARX_KEY_SEEK_DEC`、`ECARX_KEY_RNEXT_EVENT`、`ECARX_KEY_RPREVIOUS_EVENT`（保留 `priority=2147483647`）；`media_key_takeover` 默认 true。
  - `OemKeyReceiver`：处理 `MEDIA_BUTTON`（仅 ACTION_UP）与 ecarx 媒体动作；`mediaKeyCode` 优先扫描 extras 整数 `85/87/88/89/90`，再按 action 名 `NEXT/PREV/SEEK_INC/SEEK_DEC` 解析；`RMULTIFUNCTION/RSRC/CUSTOM` 无媒体键码时交回 OEM 语音键分发（不抢占语音键）；同键 500ms 去重；直连 `MediaBridge` next/prev/playPause/play/pause 并 `abortBroadcast`；日志 `E03/Keys` `方控多媒体键接管 key=… action=…`。
  - 语音键动作扩展：`KEY_ACTION_*` 新增 4=`ACTION_IGNORE_360`（忽略 360 触发 5 分钟）、5=`ACTION_ISS_TOGGLE`（启停开关，后台读取取反+Toast）、6=`ACTION_OPEN_APP`（打开 `voice_open_app_pkg` 指定应用）；标签 7 种；`drawKeys` 重排为语音区（7 chips，按键增强关时折叠）/ 方控媒体接管区（开关、最近按键、自测）/ Home 区；`keySlot` 支持「目标应用」行（`onPickKeyApp` 复用 `DrawerPage`）。
- **开机启动应用列表（`core/BootApps.kt`、`ui/pages/BootAppsPage.kt`、`BootReceiver`、`LauncherView`）**：
  - `BootApps.schedule(context, trigger)`：开关 + 列表非空 + 同次开机只执行一次（`bootAppsLastBootAt` 与 `now-elapsedRealtime` 差 <120s 跳过）+ 延迟 `bootAppsDelaySec`；按列表顺序拉起，跳过自身/已在前台/默认音乐源（由音乐自启动状态机接管），失败最多重试 3 次、间隔 2s；日志 `开机自启应用排程/拉起/跳过/失败/完成`。
  - 触发点：`BootReceiver`（开机广播）与 `LauncherView.onHostResume` 首次 `autoTriggersDone`（桌面就绪）；`Prefs` 新增 `boot_apps_enabled / boot_apps_delay_sec(10，选项 5/10/15/30) / boot_apps_list / boot_apps_last_boot_at`。
  - 设置「启动与开机」新增「开机启动应用（任意应用）」开关/延时/列表入口；`BootAppsPage` 为 iOS 风格勾选列表（图标/名称/包名/复选框/滚动条/惯性滚动），勾选即保存。
- **仪表盘投屏 DIM 导航 + 媒体（`core/live/InstrumentCast.kt`、`SettingsCenter.drawCluster`、`LauncherBackendService`）**：
  - 反射双接口：新 AdaptAPI `com.ecarx.xui.adaptapi.diminteraction.DimInteraction.create(context)` → `getNaviInteraction()/getMediaInteraction()`（代理 `INaviInteraction$INavigationInfo` / `IMediaInteraction$IPlaybackInfo`）；旧服务 `com.ecarx.dim_interaction/.server.DiServer` bind + `IAdapterDI$Stub.asInterface` → `getINavigationDI/getIMediaDI`（旧 bean `Turn`/`Media`）。
  - 导航：监听高德广播 `KEY_TYPE=10001 \| ICON \| NEXT_ROAD_NAME \| SEG_REMAIN_DIS/TIME \| ROUTE_REMAIN_DIS/TIME`，ICON<=0 或 12 秒无数据自动收回；`mapAmapIcon/mapWhiteArrow` 与 E03Tools 同源。媒体：每 1.5 秒轮询 MediaSession 推歌名/歌手/专辑/播放状态/进度（未推封面）。
  - `InstrumentCast.sync(context)` 在 `LauncherBackendService.onCreate` 与开关切换时调用；`Prefs` 新增 `dim_nav_cast`/`dim_media_cast`；设置「方控仪表」新增 DIM 区域（导航/媒体投屏开关、DIM 连接状态、投屏状态）；开启媒体投屏时若 `session_bridge_enabled` 为 true 自动关闭原车 MediaCenter 桥接并 Toast，避免仪表媒体来源冲突；模拟器无 DIM 服务显示不可用且不崩溃。
- **应用管理备份恢复 / 安装 APK（`core/AppManager.kt`、`ui/pages/AppManagerPage.kt`、`app/src/system/AndroidManifest.xml`）**：
  - system 清单新增 `INSTALL_PACKAGES`（实测 `granted=true`）。
  - `AppManager` 新增 `data class ApkFile(file,name,displayPath,size)`、`ACTION_INSTALL_RESULT`、`listInstallableApks(context)`（扫描 `Download` 与 `Download/E03Backup`，Backup 优先、按时间倒序）、`installApk(context, file, displayName, onDone)`（`PackageInstaller` 会话写入并 commit + 动态结果接收器；对 ROM 先回 `STATUS_PENDING_USER_ACTION` 再自动安装的情况，解析目标包名/版本并延迟 1.5s 复查后上报「自动安装完成」）。
  - `AppManagerPage` 顶部新增「安装/恢复」按钮与弹层（列出 APK、路径、大小、滚动、安装中防重复、结果 Toast）；卸载确认文案改为提示自动备份，确认后先 `extractApk` 备份到 `Download/E03Backup` 再卸载，日志 `应用管理：卸载前备份`。
- **低风险车控 3 项（`core/live/VehicleAuto.kt`、`VehicleBridge`、`SettingsCenter.drawAutoHvac`）**：
  - `VehicleBridge` 新增 `readIssRaw()`、`readAcPowerRaw()`、`setRecirculation(inner)`、`toggleIss(onResult)`。
  - `VehicleAuto.start(context, prefs)` 每 2 秒轮询：`issKeepEnabled` 时每 6 秒读启停，==1 则关闭并日志 `启停守护：检测到启停开启，自动关闭`；`autoRecircEnabled` 且空调开启时先内循环、满 `autoRecircInnerMin` 切外循环、满 `autoRecircOuterMin` 切回内循环、空调关闭重置；纯函数 `nextRecircPhase` 可单测；模拟器无车控句柄不写入。
  - 设置车控组新增「空调联动」页（开关、内循环 15/30/45/60 分、外循环 3/5/10/15 分、车控状态、说明）；启停页文案改为「自动保持关闭启停（含持续守护）」；`Prefs` 新增 `auto_recirc_enabled / auto_recirc_inner_min(30) / auto_recirc_outer_min(5)`。
- **稳定性与冲突检查修复**：
  - 减速触发在默认视角为「无」（`OpenOnly`）分支补自动关闭排程，实测 5s 后自动关闭。
  - 应用安装回调先 `PENDING_USER_ACTION` 后自动安装时不再误报「需用户确认」。
  - 进程内共享 `activeOverlayDockView/activeOverlayDockWm`，`hidePersistentDock` 清理其它 LauncherView 实例残留的常驻 Dock 悬浮窗并记日志 `底部 Dock 悬浮窗清理其它实例残留`，解决遮挡设置页问题。
  - 内部冲突规则：DIM 媒体投屏 ↔ 原车 MediaCenter 桥接互斥；方控媒体键 ↔ OEM 语音键分流；360 自动关闭仅针对对应触发源；开机应用列表跳过默认音乐源。
- **解析文档**：新增 [docs/reference/e03tools-ltools-speed240/README.md](docs/reference/e03tools-ltools-speed240/README.md)（E03Tools 1.5.4 / LTools 1.4.6 / 车速事件E03 2.40 完整解析与本轮取舍）。
- **单测**：`Camera360PolicyTest` 重写为独立开关 6 条（倒档/RD+NP/雷达+车门/挡位映射/减速触发/转向灯 left·right·hazard）；新增 `V023FeaturesTest`（`nextRecircPhase`、`mapAmapIcon/mapWhiteArrow`）；总 68 条 / 12 类。
- 版本：`0.22.0`（22）→ `0.23.0`（23）。

### 验证

- 68 条 JVM 单测（12 类）全部通过；`assembleDebug / assembleRelease / assembleSystem` 成功；debug 5,303,644 B（`d9b7a207…ef9d90`）、release 4,272,213 B（`0da143e0…cb60ca`）、system 4,273,509 B（`523f5daa…21b8dd`），`0.23.0-system` / `versionCode 23` / `userId=1000`。
- MuMu 5560：360 独立开关迁移与双闪触发/3s 消失自动关闭、车门模拟、减速 60→10 + 5s 自动关闭、忽略 360 5 分钟动作；方控媒体键接管（显式广播 `key=89 action=快退`，语音键广播不抢占）；开机启动应用列表勾选 + 5s 延时拉起 E03Tools 并写入 `boot_apps_last_boot_at`；DIM 投屏开关持久化、不可用降级、与 MediaCenter 桥接互斥；应用安装（自动安装完成）、卸载前备份与备份恢复；空调联动页展示与模拟器不写入；干净单实例无残留 Dock 悬浮窗。证据：`docs/evidence/v0.23.0/00-verify-v0230.txt` + 11 张截图。

## [0.22.0] - 2026-12-17

重排底部 Dock（三段分组 + 独立收起钮），修复重启/关机（多路径自动重试），音乐开机自启动改为状态机重试，新增系统环境优化页与 360 环影车速联动增强，并加入 HYWebview / 车速事件 / 应用管家 解析文档。

### 新增/变更

- **底部 Dock 三段分组重排（`ui/shell/DockBarView.kt`）**：
  - 底板 `32..1840`；分隔线 `712 / 1162`；中媒体组平移（缩略图 762..808、文本 824、进度 762..958、prev/play/next 998/1040/1082）；左侧功能组保持原位。
  - 右侧车控组均匀重排：电源 1224、主驾温度 1296/1360/1424、风量 1508、副驾温度 1580/1644/1708、前除霜 1786，触摸命中区同步。
  - 收起按钮由底板内挪至右侧独立圆钮（中心 1880、半径 22、独立底板色 + 阴影 + 描边 + chevron-down，触摸半径 26）；收起态仍为右下角小胶囊「展开」把手与切片悬浮窗。
- **重启 / 关机多路径（`core/SystemOps.kt` + `SettingsCenter.drawRestart`）**：
  - 原 `PowerManager.reboot(null)` 在 Android 12 被 `ShutdownThread` 拒绝（illegal reason: Null）且 binder 挂起；改为 `reboot/shutdown(context, onStep)` 顺序尝试 `PowerManager("userrequested")` → `PowerManager("TriggeredByNemu")` → `svc power reboot/shutdown` → `/system/bin/reboot [-p]` → `su -c reboot [-p]`。
  - PowerManager 调用在独立线程执行并等待 1.2 秒，超时记日志继续下一方案；关机走反射 `PowerManager.shutdown(false, reason, false)`。
  - 页面改为「立即重启」「立即关机」+ 二次确认（确认重启车机 / 确认关闭车机 / 取消）+「尝试记录」卡片（最多 7 条）与 `powerBusy` 防重复；不暴露 recovery/bootloader。
- **音乐开机自启动状态机（`core/media/MediaBridge.kt`、`MediaNotificationListener.kt`、`BootReceiver.kt`、`service/LauncherBackendService.kt`）**：
  - `launchDefaultIfNeeded` 先补齐通知使用权，拉起默认播放器后按 tick 轮询（每秒，最多 10 次）：会话就绪但未播放时 `transport("play")`（tick 4/7 重发）；未就绪时 tick 1/2 发全局播放键、tick 2/5 重试拉起；`STATE_PLAYING` 记成功，超时记日志并允许后续触发点重试。
  - 多触发点：`LauncherView.onResume`、`BootReceiver`（开机广播延迟 2 秒）、`MediaNotificationListener.onListenerConnected` → `MediaBridge.onListenerConnected()`；`LauncherBackendService.onCreate` 调 `ensureNotificationAccess` 开机自动补齐媒体授权。
  - 日志：`启动默认播放器 … mode=state-machine`、`自动启动音乐全局播放键/重试拉起/下发播放/成功/超时`。
- **系统环境检测与优化页（`AppManager.packageEnabledState` + `SettingsCenter`）**：
  - 设置左侧「系统」分组新增「环境优化」：展示文件读写、安装 APK、悬浮窗、通知使用权（可一键授权）、GPS 5 项真实权限状态；检测 `com.qihoo360.vehiclesafe`（360 车机卫士）与 `com.ecarx.eas.otaservice`（官方 OTA 升级）状态（未安装/已启用/已禁用）。
  - 支持手动「禁用/恢复」+ 深色遮罩二次确认卡片（含风险说明），不自动禁用；调用 `AppManager.setEnabled`，日志 `系统环境优化 pkg=… enabled=… ok=…`；页面底部说明参考 HYWebview 3.7 环境检测。
- **360 环影联动增强（`core/live/Camera360.kt`、`core/Prefs.kt`、`SettingsCenter.drawCamera360`）**：
  - `Camera360Policy.Input` 新增车速/转向灯字段；`decide` 增加减速越过阈值触发（1..阈值，默认 15 km/h）、转向灯边沿（off→left/right）触发，默认视角取 `dView`；`Deduper` key 加入 `speedKmh/turnLamp`。
  - `Camera360Link` 每秒同步挡位/车速（模拟或 GPS 回退）/模拟转向灯；雷达消失且开启自动关闭时延时 `set360(false)`；超速提醒（阈值 + 重复间隔，Toast + 日志）；新增 `simulateSpeed/simulateTurnLamp`。
  - Prefs 新增 `camera360_speed_trigger`、`camera360_speed_kmh(15)`、`camera360_turnlamp_trigger`、`camera360_radar_auto_close`、`camera360_radar_close_sec(3)`、`camera360_over_speed_kmh(0)`、`camera360_over_speed_repeat_min(5)`、`camera360_sim_speed(-1)`、`camera360_sim_turnlamp(off)`。
  - 设置「360 环影」页改为内容区可上下拖动/惯性滚动（标题固定、裁剪 150..1056、滚动条、hit 随滚动偏移并过滤不可见项）；新增车速事件分组与调试模拟输入（模拟转向灯/模拟车速）。
- **单测**：`NewFeaturesTest` 新增 `speedTriggerOpensOnlyOnDecelerationCrossing`、`turnLampOpensOnEdgeWithDefaultView`。
- **解析文档**：新增 `docs/reference/appmanager-1.9.0-gongqian/README.md`、`docs/reference/hywebview-3.7/README.md`、`docs/reference/speed-event-1.5/README.md`。
- 版本：`0.21.0`（21）→ `0.22.0`（22）。

### 验证

- 66 条 JVM 单测（11 类）全部通过；`assembleDebug / assembleRelease / assembleSystem` 成功；debug 4,885,832 B（`a3941dd3…da4f7fe0`）、release 4,180,365 B（`165436fe…f327a637`）、system 4,181,649 B（`dba43318…5a39985`），`0.22.0-system` / `versionCode 22` / `userId=1000`。
- MuMu 5560：Dock 三段分组/独立收起钮（`collapsed=true` 持久化、干净单实例展开/收起）；重启（`userrequested` 拒绝后多路径回退，uptime=9 重连）与关机（adbd offline，MuMuManager 重新拉起后 uptime=27s）；音乐自启动状态机（多次重启 tick 6/7/8/9 成功，含 `state=0/6/8` 等待重试）；环境优化页（临时同包名测试包验证 360/OTA 禁用 enabled=3、恢复 enabled=1，确认弹窗与风险说明，测试后卸载）；360 联动（转向灯、雷达 1s 延时关闭、60→10 车速触发、超速 Toast 且重复间隔内只提醒一次）。证据：`docs/evidence/v0.22.0/00-verify-v0220.txt` + 9 张截图。

## [0.21.0] - 2026-12-17

研究「应用管家 1.9.0 公签版」的平台公签机制与权限，补齐本桌面最高权限；新增应用管理、自启动管理模块并接入设置中心；底部 Dock 可收起为右下角小胶囊；媒体授权改为自动开启并纳入一键申请。

### 新增/变更

- **公签研究与最高权限（`app/src/system/AndroidManifest.xml`）**：
  - 公签 APK `com.yunpan.appmanage` 证书 DN `CN=Android, OU=Android, O=Android, L=Mountain View, ST=California, C=US`，SHA-256 `c8a2e9bccf597c2fb6dc66bee293fc13f2fc47ec77bc6b2b0d52c11f51192ab8`（AOSP 公共平台测试证书），Manifest 无 `sharedUserId`，设备上为普通 uid 10043，凭平台签名获授 101 项 signature/privileged 权限。本仓库 `platform-key/platform.jks` 与 `app-system.apk` 为同证书；`release` = 公签证书普通应用（≈公签版），`system` = 公签证书 + `sharedUserId="android.uid.system"`（uid 1000，已授予 294 项权限，最高权限）。
  - system 清单补齐 33 项平台权限：`FORCE_STOP_PACKAGES`、`KILL_UID`、`KILL_BACKGROUND_PROCESSES`、`CLEAR_APP_USER_DATA`、`CLEAR_APP_CACHE`、`DELETE_CACHE_FILES`、`DELETE_PACKAGES`、`GET_PACKAGE_SIZE`、`SUSPEND_APPS`、`INTERACT_ACROSS_USERS_FULL`、`START_ACTIVITIES_FROM_BACKGROUND`、`MANAGE_NOTIFICATION_LISTENERS`、`MANAGE_NOTIFICATIONS`、`GET_APP_OPS_STATS`、`UPDATE_APP_OPS_STATS`、`MANAGE_APP_OPS_MODES`、`BATTERY_STATS`、`READ_NETWORK_USAGE_HISTORY`、`ACCESS_CONTENT_PROVIDERS_EXTERNALLY`、`CAPTURE_VIDEO_OUTPUT`、`DUMP`、`SET_TIME_ZONE`、`MODIFY_DAY_NIGHT_MODE`、`READ_PRIVILEGED_PHONE_STATE`、`MANAGE_USERS`、`CREATE_USERS`、`WRITE_SYNC_SETTINGS`、`MODIFY_AUDIO_SETTINGS`、`ACCESS_NOTIFICATION_POLICY`、`BLUETOOTH_PRIVILEGED`、`NETWORK_STACK`。
- **媒体授权自动开启（`core/media/MediaBridge.kt` / `SettingsCenter`）**：
  - `notificationAccessGranted` 改用 `NotificationManager.isNotificationListenerAccessGranted(component)` 真实状态（异常回退读 `enabled_notification_listeners`）。
  - 新增 `enableNotificationAccess(context): Boolean`：①反射 `ServiceManager` → `INotificationManager.Stub.asInterface` 调用 `setNotificationListenerAccessGranted(component, true[, fromUser])`（兼容 2/3 参）；②`cmd notification allow_listener pkg/component`；③写 `enabled_notification_listeners` + `notification_enabled=1` 兜底；均失败返回 false。
  - 权限自检媒体行以通知使用权为完成口径；一键申请 `NOTIFY` 步骤先自动开启（成功直接推进，失败打开系统通知使用权页）；关于页「媒体授权」按钮同口径；一键申请说明文案同步。
- **应用管理（`core/AppManager.kt` + `ui/pages/AppManagerPage.kt`）**：
  - 核心：`listApps`、纯逻辑 `filterApps`（全部/个人/系统/已禁用 + 名称/包名模糊搜索）、`isProtected`（本桌面/默认桌面/核心系统包保护）、`launch`、`forceStop`（`ActivityManager.forceStopPackage` 反射 + `am force-stop` 回退）、`setEnabled`（`DISABLED_USER/ENABLED`）、`clearData`（`IPackageManager.clearApplicationUserData` + 观察者代理，回退 `pm clear --user 0`）、`clearCache`（`deleteApplicationCacheFiles` 系列 + 代理）、`uninstall`（`PackageInstaller.uninstall` + 动态结果接收器）、`extractApk`（Android 10+ MediaStore `Download/E03Backup/`，回退外部下载目录）。
  - UI（iOS/macOS 风格）：圆角分段筛选、圆角搜索框（透明 EditText + 搜索键 + × 清除）、圆角列表行（图标/名称/包名·版本·uid·大小/系统·个人标签/已禁用/chevron）、空态/滚动条/惯性滑动；操作面板 2×4 按钮（启动、强制停止、禁用/启用、卸载、清除数据、清除缓存、提取 APK、应用详情），禁用/卸载/清除数据二次确认，核心应用显示保护阻断；日志 `E03/Sys`。
- **自启动管理（`AppManager.listBootReceivers/setBootReceiverEnabled` + `ui/pages/AutoStartPage.kt`）**：
  - 按接收器列出监听 `BOOT_COMPLETED`（`MATCH_DISABLED_COMPONENTS`）的应用（应用名 + 组件名 + 已启用/已禁用），默认个人应用、可切换含系统应用；点「禁止/允许」调用 `setComponentEnabledSetting(DISABLED/ENABLED, DONT_KILL_APP)` 并刷新；核心应用显示「已保护」。
- **设置中心与宿主集成（`SettingsCenter` / `LauncherView`）**：
  - 左侧导航新增「应用」分组：应用管理、自启动管理（新增 GRID/ACTIVITY 图标），含统计概览与「打开」入口；点击直接打开模块页，返回键回到设置对应项。
  - `LauncherView.openAppManager()/openAutoStart()`，`onPackagesChanged` 同步刷新两个模块页。
- **底部 Dock 收起（`DockBarView` / `LauncherView` / `Prefs`）**：
  - Dock 最右（前除霜右侧）新增 chevron-down 收起按钮；收起后绘制右下角小胶囊把手（124×56 设计，chevron-up + 「展开」），其余区域触摸穿透；`Prefs.dockCollapsed`（`dock_collapsed`）持久化。
  - 常驻悬浮窗同步：收起时 `overlayDockParams` 收缩为右下角切片窗口（`COLLAPSED_SLICE_W=192`，`windowOffsetX=COLLAPSED_SLICE_LEFT=1728`）并 `updateViewLayout`；展开恢复原布局。`LauncherView.toggleDockCollapsed()` 统一同步并写日志 `底部状态栏收起状态切换`。
- **单测**：新增 `AppManagerTest` 2 条（分类筛选、搜索名称/包名忽略大小写）。
- 版本：`0.20.0`（20）→ `0.21.0`（21）。

### 验证

- 64 条 JVM 单测（11 类）全部通过；`assembleDebug / assembleRelease / assembleSystem` 成功；debug 5,270,784 B、release 4,137,433 B、system 4,138,713 B，system SHA-256 `6d490803…dd77277b`，`0.21.0-system` / `versionCode 21` / `userId=1000`；新增 15 项关键权限与 30 项相关关键权限全部 `granted=true`。
- MuMu 5560：媒体授权一键自动开启（日志 `已自动开启通知使用权（系统接口）`、`remaining=0`、Live listeners 含本桌面服务、关于页已授权）；应用管理 65 应用列表/搜索/强制停止/启动/清缓存/提取 APK/禁用（User 0 enabled=3）/启用/清数据/卸载（STATUS_SUCCESS）/保护阻断；自启动管理 8 个个人接收器、禁止/允许组件状态校验、含系统应用 21 个与核心保护；Dock 收起首页小胶囊、常驻悬浮窗收缩切片、重启持久化 `collapsed=true`。证据：`docs/evidence/v0.21.0/00-verify-v0210.txt` + 11 张截图。

## [0.20.0] - 2026-12-17

默认设置 →「权限自检」重排为「用户可授权清单 + 系统签名权限只读清单」，并新增顺序引导的「一键申请」。

### 新增/变更

- **权限自检清单（`SettingsCenter.drawNative`）**：
  - 上方 6 项用户可授权：默认桌面、媒体会话读取（通知使用权）、定位（天气）、电池优化、悬浮窗（常驻 Dock）、存储（壁纸/文件）；未授权项显示状态说明与「去申请」胶囊，已授权显示绿色状态；各行状态按真实系统接口判定（`HomeGuard.isDefault`、`MEDIA_CONTENT_CONTROL || notificationAccessGranted`、`checkSelfPermission`、`isIgnoringBatteryOptimizations`、`canDrawOverlays || INTERNAL_SYSTEM_WINDOW`、按 SDK 版本判定存储权限）。
  - 下方 7 项 system 签名权限只读清单：分屏/触摸注入（INTERNAL_SYSTEM_WINDOW、INJECT_EVENTS）、可信虚拟屏（ADD_TRUSTED_DISPLAY）、最近任务（REMOVE_TASKS、REAL_GET_TASKS）、状态栏/系统写入（WRITE_SECURE_SETTINGS，保留「立即应用」）、媒体会话控制（MEDIA_CONTENT_CONTROL）、重启/热点/ADB（REBOOT、TETHER_PRIVILEGED、NETWORK_SETTINGS、MANAGE_USB、READ_LOGS）、系统身份（平台签名/系统 UID）。
  - 右上角「一键申请（N）」/「申请中 i/n」/「全部已授权」胶囊（1636..1856×342..390），下方说明文案；用户卡 402..672、签名卡 748..1046，全部在面板高度内。
- **一键申请顺序引导（`SettingsCenter` 状态机 + `MainActivity`/`LauncherView`/`HomeGuard`/`MediaBridge` 回调）**：
  - 步骤顺序：`RUNTIME`（定位/存储缺失时合并一次 `requestPermissions`）→ `HOME` → `NOTIFY` → `BATTERY` → `OVERLAY`；日志 `一键申请权限开始/步骤/结束`。
  - `MainActivity.requestRuntimePermissionsForGuide()`（REQ_PERMISSION_GUIDE=1002）合并请求缺失运行时权限，`onRequestPermissionsResult` 回调 `LauncherView.onPermissionGuideResult()` → `SettingsCenter.onRuntimePermissionResult()`；`MainActivity.onPause()` → `LauncherView.onLauncherPaused()` → `SettingsCenter.onHostPaused()`，返回时 `LauncherView.onResume()` → `SettingsCenter.onHostResume()`，通过 `permHostLeft` 守卫避免回调与 onResume 顺序差异误跳过下一步；`RUNTIME` 另设 600ms 兜底。
  - `HomeGuard.request(context): Boolean` 与 `MediaBridge.openNotificationAccess(context): Boolean` 返回是否已生效/已打开，无法打开/已满足时自动跳过并继续下一项；结束 toast「权限申请已完成」或「权限申请流程结束，仍有 N 项未授权」并记录 remaining。
- 版本：`0.19.0`（19）→ `0.20.0`（20）。

### 验证

- 62 条 JVM 单测（10 类）全部通过；`assembleDebug / assembleRelease / assembleSystem` 成功；system 包 4,066,321 B、SHA-256 `17e7e6c4…bc09a`，`0.20.0-system` / `userId=1000`。
- MuMu 5560：权限页最终布局截图；system 包一键申请电池优化（弹窗「申请中 1/1」→ 允许后白名单生效 remaining=0/按钮「全部已授权」；最终包点击拒绝 → remaining=1 正常结束不卡死）；临时 debug 包验证 `HOME,NOTIFY,BATTERY,OVERLAY` 与 `RUNTIME,HOME,BATTERY` 顺序自动续接（通知使用权/悬浮窗/电池优化状态实时更新）；恢复 system 包、默认桌面与原偏好。证据：`docs/evidence/v0.20.0/00-verify-v0200.txt` + 3 张截图。

## [0.19.0] - 2026-12-16

重新实现第二页右侧「可切换内嵌应用」并改为**隔离设计**（左侧高德零改动、开机/首页绝不启动右侧虚拟屏）；桌面卡片方案 2/3 替换为「右侧竖排」「双卡大组件」；诊断日志页 UI 按规范重排。

### 新增/变更

- **右侧分屏隔离重做（`Prefs.rightPanelPkg` / `MapEmbed` / `NavPage` / `LauncherView` / `SettingsCenter`）**：
  - 交互沿用上次：音乐卡右上「切换应用」→「选择右侧应用」（清空项「音乐卡（默认）」，排除本桌面与左侧分屏应用）；应用模式 72 头栏（图标/名称/「切换」/「音乐」）；设置「分屏与画中画」四行（分屏应用（左）/右侧应用/左侧自动选择/分屏控制）；加载/失败/占用占位与「重试/全屏打开/重启到分屏/重新选择」。
  - `MapEmbed(context, rightPane = false)`：左侧实例保持 v0.18 行为与虚拟屏标志不变；右侧实例 API 31+ 追加 `FLAG_TRUSTED`（`canSplitRight` 需 `ADD_TRUSTED_DISPLAY`），方向判定用 `SplitLaunchPolicy.portraitReady(width,height,rotation)`；新增 `removeTasksOnOwnDisplay()` 在释放前清理本虚拟屏任务、`closeNemuTabsOnRight()` 仅关闭本屏 MuMu 宿主标签，出画面/触摸/体检时额外回收焦点。
  - `LauncherView`：`rightEmbed = MapEmbed(context, rightPane = true)` 仅第二页且右侧已配置时启动；`refreshRightPanelTarget()` 在 `page != PAGE_NAV` 时只同步卡片状态（日志 `deferred=true`）；离开第二页 `deactivateRightPane()` 释放右侧虚拟屏并清理任务；左右同包冲突左侧优先清空右侧；分隔条拖动双 embed 同步 layout/resize；包变化时同步右侧未安装占位。
- **桌面卡片展示（`CardLayout` / `ScenePage` / `SettingsCenter`）**：
  - `RIGHT_STACK("right_stack","右侧竖排")`：快捷/音乐/车控三卡各 400 宽、右缘对齐 1872、竖排（高 144、间距 16，y 484..948）；竖排时歌词最大宽收窄至 980（上下句 880）。
  - `DUAL_FOCUS("dual_focus","双卡大组件")`：音乐与车控各 904 宽左右对半，复用现有宽版渲染/触摸。
  - `music_large`/`climate_large` 旧值解码为 null 并回退 `classic`；设置页预览图与「配置快捷应用卡」入口（`CardLayout.hasQuick`）同步。
- **诊断日志 UI（`SettingsCenter.drawLogs`）**：日志级别卡片 186..424（按钮行 348..396，底部留白 28），标题 454，日志卡 474..1016；内容左 476 / 右 36 内边距，18px、行高 30、条目间距 10；每条最多两行（优先空格断行、末行 `fitText` 省略），从 `LogTools.preview(40)` 按可用高度自最新向旧填充再反转按时间顺序显示；颜色随日夜主题 alpha 0xCC/0xAA。
- 版本：`0.18.0`（18）→ `0.19.0`（19）。

### 验证

- 62 条 JVM 单测（10 类）全部通过（新增 `splitLaunch_portraitReadyForRightPane`，更新卡片 4 方案测试）；`assembleDebug / assembleRelease / assembleSystem` 成功；system 包 4,053,061 B、SHA-256 `02be9df0…829a6`，`0.19.0-system` / `userId=1000`。
- MuMu 5560：开机隔离（右侧不建屏、`启动默认播放器 from=netease ok=true`、displays 仅 0）；高德横屏 `rot=0 1146×733` 247~265ms；右侧 B 站 `363×667 rot=0 portrait=true` 250ms 出画面，触摸在右卡内打开 `VideoPlayActivity`；切回音乐卡清理任务 `removed=true` 且不弹主屏；离开第二页释放；`right_panel_pkg=B站` 冷重启 `deferred=true` 再进第二页双侧启动；分隔条双侧 resize（`1051×733` / `462×667`）；设置四行/选择器/冲突/恢复/持久化；卡片三套新布局与诊断日志页截图归档。
- 证据：`docs/evidence/v0.19.0/00-verify-v0190.txt` + 8 张截图。

## [0.18.0] - 2026-12-16

回退 v0.16.0 第二页右侧「可切换内嵌应用（B 站等）」功能，修复高德启动横屏与网易云音乐车机版开机不自动播放音乐的回归；保留 v0.15.0 应用列表/搜索修复、v0.17.0 卡片加长与高德 6px 细边框，以及 system 清单的 `ADD_TRUSTED_DISPLAY` 权限声明。

### 回退（对应 v0.16.0 / `aafa045`，`git revert` + 人工解决冲突）

- **移除右侧分屏**：删除 `Prefs.rightPanelPkg`、`NavPage` 的右侧应用字段/头栏/切换胶囊/占位/触摸分支、`LauncherView.rightEmbed` 及右侧应用选择器/冲突处理/设置回调、`SettingsCenter` 的「右侧应用」行（恢复三行布局）；`SplitLaunchPolicy.orientationReady` 移除，恢复 `landscapeReady`。
- **MapEmbed 恢复 v0.14/v0.15 行为**：恢复 `waitLandscapeThenLaunch` 与 `landscapeReady` 横屏就绪判定；移除 `FLAG_TRUSTED` 虚拟屏标记、`removeTasksOnOwnDisplay`、MuMu `nemuinit` 标签页关闭、多次延后焦点回收与体检清理；保留 v0.15 的 `canSplit` 权限预检、`launchFailureDetail` 与 system 提示。
- **权限声明保留**：`app/src/system/AndroidManifest.xml` 保留 `ADD_TRUSTED_DISPLAY` 声明（当前代码未使用 trusted 虚拟屏），其余权限不变。
- **保留项**：v0.15.0 应用列表实时刷新/搜索修复；v0.17.0 `CARD_TOP=84`/`CARD_BOTTOM=976`、`MAP_INNER_PAD=6` 与音乐卡新纵向排版。
- 版本：`0.17.0`（17）→ `0.18.0`（18）。

### 验证

- 61 条 JVM 单测（10 类）全部通过；`assembleDebug / assembleRelease / assembleSystem` 成功；system 包 4,025,241 B、SHA-256 `e7c3cab6…2ac75e`，`0.18.0-system` / `userId=1000`。
- MuMu 5560：桌面启动日志 `启动默认播放器 from=netease ok=true`，网易云音乐（CloudMusicRNActivity）被拉起；分屏高德虚拟屏 `id=3 rot=0 1146×733`、`landscape=true`、247ms 出画面、主屏焦点保持桌面；第二页恢复为左高德（6px 细边框）+ 右音乐卡（v0.17 新高度），无「切换应用」入口；设置页恢复三行分屏设置。
- 证据：`docs/evidence/v0.18.0/00-verify-v0180.txt` + 2 张截图。

## [0.17.0] - 2026-12-16

第二页卡片纵向拉高并去掉高德地图过大的黑边；同步重排音乐卡纵向节奏与右侧应用占位。

### 变更

- **第二页卡片高度（`NavPage`）**：`CARD_TOP` 104→84、`CARD_BOTTOM` 948→976（卡片高 844→892）；上贴状态栏下沿、下距 Dock 保留 8 设计像素，红框标出的上下空隙被利用。
- **高德地图去黑边**：新增 `MAP_INNER_PAD=6f`，`mapInnerRect()` 内缩由 20 改为 6；地图区域随卡片变为 `1375×880`（虚拟屏 `1146×733`），黑边收窄为细描边；右侧应用/音乐卡仍保留 20 内缩对齐头栏。
- **UI 纵向重排**：音乐卡歌词 332/410/472→340/420/486、进度条 556→584、时间 588→618、控制键 680→724、底部提示 796→848（底部留白约 44）；右侧应用占位图标 188→204、标题 320→338、主按钮 536→566。
- 版本：`0.16.0`（16）→ `0.17.0`（17）。

### 验证

- 62 条 JVM 单测全部通过；`assembleDebug / assembleRelease / assembleSystem` 成功；system 包 4,048,981 B、SHA-256 `819c1844…90c3`。
- MuMu 5560 system 0.17.0-system：音乐卡/应用模式截图确认卡片拉高、高德细边框、音乐卡排版均衡、B 站内嵌视图 440×800 正常出画面（260ms/247ms）、主屏焦点保持桌面。
- 证据：`docs/evidence/v0.17.0/00-verify-v0170.txt` + 2 张截图。

## [0.16.0] - 2026-12-16（已在 0.18.0 回退）

第二页右侧音乐卡可切换为内嵌应用（如哔哩哔哩），复用左侧高德同一套 `MapEmbed`（VirtualDisplay + TextureView + 触摸注入）技术；补齐右侧头栏/选择器/设置行交互，并修复切换回音乐卡时内嵌任务被搬回主屏、虚拟屏 trusted 后 MuMu 宿主误开标签页的问题。该功能因回归问题已整体回退，详见 [0.18.0]。

### 新增/变更

- **右侧面板双模式（`Prefs.rightPanelPkg` / `NavPage` / `LauncherView` / `SettingsCenter`）**：
  - `Prefs.rightPanelPkg`（key `right_panel_pkg`，空串=默认音乐卡；非空=右侧内嵌该包名）。
  - 音乐卡右上角新增「切换应用」胶囊（图标+文字，来源行自动缩短避让）；点击复用 `DrawerPage` 打开「选择右侧应用」，清空项为「音乐卡（默认）」，列表排除本桌面与左侧分屏应用。
  - 应用模式右侧卡顶部保留 72 设计像素头栏：应用图标+名称 +「切换」+「音乐」；内嵌区 `NavPage.mediaEmbedRect()`（内缩 20）交给 `LauncherView.rightEmbed` 第二个 `MapEmbed`；加载/失败/占用占位由 `NavPage` 绘制，失败按钮按原因切换「全屏打开 / 重启到分屏 / 重试 / 重新选择」。
  - 左右选到同一应用时左侧优先，右侧自动恢复音乐卡并提示；右侧应用卸载后显示未安装占位，点「重新选择」回选择器。
  - 设置中心「分屏与画中画」新增「右侧应用」行（状态+「恢复音乐卡/选择应用」），原行更名「分屏应用（左）」「左侧自动选择」；「分屏控制·重新加载」同时重载左右两侧。
- **MapEmbed 复用与必要通用化**：
  - `SplitLaunchPolicy.orientationReady(width,height,rotation,wantLandscape)`：左卡横屏、右侧竖卡竖屏（`371×627 rot=0`）；`landscapeReady` 保持兼容。
  - API 31+ 虚拟屏使用 `VIRTUAL_DISPLAY_FLAG_TRUSTED`（system 清单声明并授予 `ADD_TRUSTED_DISPLAY`）：Android 12 上否则 `ActivityTaskSupervisor.isCallerAllowedToLaunchOnDisplay` 会拒绝 B 站等应用在虚拟屏内启动下一个 Activity（Splash→Home 实测 Permission Denial）；低版本维持原行为。
  - `MapEmbed` 新增 `removeTasksOnOwnDisplay()`：释放虚拟屏前先清理该虚拟屏上的任务（AMS.removeTask），修复切回音乐卡/换应用时 B 站任务被系统搬回主屏全屏盖住桌面。
  - 焦点回收：出画面后 200/900/1800/2800ms 回收、触摸结束 180/650/1500ms 回收、分屏页体检兜底（B 站首页启动后会短暂抢焦点）；主屏焦点/输入路由保持桌面。
  - MuMu 模拟器兼容：通过其 `nemuinit` 服务的 shell 通道关闭被虚拟屏任务误开的宿主标签页（仅内嵌任务，失败静默，真机无该服务自动跳过）。
- 版本：`0.15.0`（15）→ `0.16.0`（16）。

### 验证

- 62 条 JVM 单测（10 类）全部通过；`assembleDebug / assembleRelease / assembleSystem` 全部成功；system 包 4,048,609 B、SHA-256 `857d0e28…0f5a13`，`userId=1000` / `0.16.0-system`。
- MuMu Android 12 `emulator-5560`：左高德 + 右 B 站双内嵌出画面（258ms / 252ms），右卡点「热门」、上滑、点视频卡在右卡内打开播放页；触摸注入生效；点「音乐」清理任务并恢复音乐卡，不弹主屏；设置选择/恢复音乐卡/冲突处理/持久化/分隔条拖动 resize 通过。
- 证据：`docs/evidence/v0.16.0/00-verify-v0160.txt` + 5 张截图。

## [0.15.0] - 2026-12-16

修复两条用户反馈：应用列表"假"（新下载应用不显示、搜索不可用）；高德分屏启动 `SecurityException ... uid=10043 with launchDisplayId` 失败（确认是 debug 普通签名包缺少系统权限）。

### 修复

- **应用列表动态化（`LauncherView` / `DrawerPage`）**：
  - 删除 `installedApps` 只查一次缓存，`installedApps()` 每次都调用 `InstalledApps.query(context)`；打开全部应用、快捷应用选择器、分屏应用选择器、快捷卡保存均取最新列表。
  - `LauncherView` 动态注册 `IntentFilter`（`PACKAGE_ADDED / PACKAGE_REMOVED / PACKAGE_CHANGED / PACKAGE_REPLACED / PACKAGE_FULLY_REMOVED`，scheme `package`）广播；`onPackagesChanged()` 查询最新列表，`DrawerPage.updateApps()` 原地刷新已打开的抽屉（保留搜索词），`refreshSceneQuickApps(all)` 同步首页快捷卡；`onDetachedFromWindow` 反注册。
  - 实测：抽屉打开期间 `adb install` 测试应用，日志 `E03/App 应用包变化 action=PACKAGE_ADDED pkg=...`，界面 16→17 个应用立即出现；卸载后立即消失，无需重启桌面。
- **搜索修复/优化（`DrawerPage`）**：搜索输入框 `setSingleLine(true)` + `IME_ACTION_SEARCH` + `IME_FLAG_NO_EXTRACT_UI`（避免横屏输入法抽取界面/回车换行），`requestFocusFromTouch()` 后 `post { showKeyboard() }`，IME 搜索/完成/回车隐藏键盘；有查询时搜索栏右侧显示 × 清除按钮并可点击清空；按应用名/包名忽略大小写过滤。
- **高德分屏启动权限判定与降级（`MapEmbed` / `LauncherView` / `NavPage`）**：
  - 新增 `MapEmbed.canSplit(context)`：检查 `INTERNAL_SYSTEM_WINDOW` 与 `INJECT_EVENTS` 是否已授予（`src/system/AndroidManifest.xml` 声明 + platform 签名才授予）。
  - `setTarget()` 在创建虚拟屏前判定：非系统包直接 `fail("分屏需安装 system 版（平台签名），当前为普通签名包")`，不再抛 `SecurityException`；`startOnDisplay` 仍兜底把 `SecurityException / Permission Denial / launchDisplayId` 映射为同一原因。
  - `LauncherView.openInSplit()` 在 `!canSplit` 时返回 false：抽屉/快捷卡/最近任务点击高德改为普通全屏启动；分屏页占位提示「可在应用列表全屏打开，或安装 system 签名版」，按钮显示「全屏打开」，点击用 `getLaunchIntentForPackage` 全屏打开。
  - 根因：MuMu `ActivityTaskSupervisor.isCallerAllowedToLaunchOnDisplay` 对非默认显示要求 `INTERNAL_SYSTEM_WINDOW`、`ACTIVITY_EMBEDDING` + `allowEmbedded` 标志 + 目标应用，或 trusted display（`ADD_TRUSTED_DISPLAY`）；这些均为 signature / signature|privileged，debug 包 `uid=10043` 无法获得。安装平台签名 `app-system.apk` 后（uid=1000）实测高德分屏恢复：228–249ms 出画面、拖动地图画面变化、主屏焦点保持桌面。
  - 未采用 `FLAG_TRUSTED` 虚拟屏绕过：`createVirtualDisplay` 会要求 `ADD_TRUSTED_DISPLAY`，普通包同样被拒。
- 版本：`0.14.0`（14）→ `0.15.0`（15）。

### 验证

- 61 条 JVM 单测（10 类）全部通过；`assembleDebug / assembleRelease / assembleSystem` 全部成功；三包 `versionCode 15`；system 包 4,024,833 B、SHA-256 `f8d72062…89382ef`，`userId=1000` / `0.15.0-system`。
- MuMu Android 12 `emulator-5560`：
  - debug 包（uid 10043）：分屏页提示 system 签名版、按钮「全屏打开」成功拉起 `com.autonavi.amapauto/.MainMapActivity`；无 `Permission Denial`。
  - system 包（uid 1000）：高德分屏内嵌 `display=31 1118×670`、旋转锁定 0°、出画面 249ms/228ms，地图触摸拖动生效，`topDisplayFocusedRootTask` 保持本桌面。
  - 应用列表：system 包抽屉打开时安装测试包 com.e03.testnewapp（ZTest新应用）实时 16→17；搜索 `ZTest` 仅显示该应用，点 × 恢复完整列表；卸载后实时移除。
- 证据：`docs/evidence/v0.15.0/00-verify-v0150.txt` + 7 张截图（01–07）。

## [0.14.0] - 2026-12-16

### 修复

- 高德按需进入桌面分屏，统一应用抽屉、最近任务、快捷卡和自动任务入口。主屏已有导航时保留原任务，仅「重启到分屏」允许回收唯一且确认在主屏的任务。
- 启动前确认虚拟屏横屏且旋转为 0°，保留窗口系统对尺寸和旋转的更新。切页重接后等待新帧，按物理像素转发多指触摸，Android 12 起保留主屏焦点。
- 分屏设置操作与状态同行，隐藏无效操作。经典音乐卡右侧竖排收藏和播放键，歌名与歌手分行按实际字宽截断。

### 调整

- 复用卡片几何、字体度量、触点数组和最近一次歌词解析结果，减少后台无效重绘。
- 同索引替换全部 9 张旧预设，使用原创风景 WebP，共 940,016 B。自定义媒体与偏好键保持不变。
- 增加分屏入口、旋转、任务回收与触摸标志测试。[验证范围和测试记录](docs/验收对照.md)。

## [0.13.0] - 2026-12-16

落实 5 条需求：高德分屏任务隔离 + 10 秒后台预热；桌面卡片 4 套固定布局；用户壁纸替换压缩打包；精简重构文档；补全诊断日志。

### 新增

- **分屏任务隔离 + 后台预热（`MapEmbed` / `LauncherView` / `core/SplitLaunchPolicy`）**：
  - 删除 `MapEmbed` 全部自动任务迁移逻辑（`migrateIfNeeded`/`moveTaskToDisplay`/`migrateRunnable`/`PipApi.migrate`）；新增纯 Kotlin `SplitLaunchPolicy.decide(...)`：`REUSE_OWN`（虚拟屏已有任务复用）、`START_NEW`（无任务或支持多实例应用：`NEW_TASK|RESET_TASK_IF_NEEDED|MULTIPLE_TASK` 在虚拟屏开独立实例）、`OCCUPIED`（其它屏已有 singleTask 任务：不迁移不重拉，回调占位「正在主屏运行」）、`RECLAIM_AND_START`（仅用户显式「重试」`restart=true`：`removeTask` 回收其它屏任务并确认后在虚拟屏新开）、`ABORT_PREWARM`（预热命中其它屏任务静默释放）。
  - 桌面抽屉 / 快捷应用卡 / 最近任务点击当前分屏应用且 `MapEmbed.isEmbeddedRunning(pkg)` 为真 → `openInEmbeddedSplitIfRunning` 关闭浮层并切到分屏页，不在主屏重复拉起。
  - 固定 10 秒后台预热：`LauncherView.PREWARM_DELAY_MS=10000`（无设置项），首次 `onResume` 排程；`runPrewarm()` 仅在 `hostForeground && page==PAGE_SCENE` 触发，非前台时延后到下次回桌面重新排程；离屏 `ImageReader` Surface 建虚拟屏并启动分屏应用，`ImageReader` 监听消费帧并只在 `launched` 后统计首帧；`prewarm` 失败静默（`quietPrewarmFail`：不改 `failed`/不回调宿主/仅日志）；切分屏页时 `ensureDisplay` 把 TextureView Surface 重绑到既有虚拟屏并 `resize` 触发重绘，不重启应用；预热点亮后 `attachMs=24ms`、冷启首帧 92ms。
  - `MapEmbed.isEmbeddedRunning/debugState/diagnosticSummary`；`occupiedElsewhere`、`reclaimOtherTasks`、`removeTaskById`、`isSingleTaskApp`（按 `ActivityInfo.launchMode` 判定，缓存）。
- **桌面卡片 4 套固定布局（`CardLayout` / `ScenePage` / `SettingsCenter`）**：
  - `CardLayout` 重写为 `Preset` 枚举：`CLASSIC`（默认经典五卡，宽度保持 374/392/364/328/302 + 4×16=1824）、`MUSIC_LARGE`（音乐卡宽 1824，大卡版式：104 封面/30 号标题/进度条/大按钮）、`CLIMATE_LARGE`（座舱舒适卡宽 1824，三键半径 32/大图标标签档位条）、`HIDDEN`（不绘制卡片行，仅壁纸+时钟歌词+天气+Dock）；持久化键 `scene_card_layout_v2` 存方案 id，旧值/非法值回退 `classic`；`PrefsStore.load()/save(Preset)`。
  - `SettingsCenter.drawCards` 重写：4 张带迷你场景与排布示意的缩略图方案卡（选中强调色描边+勾选徽标+名称/描述）；保留卡片透明度/圆角/颜色滑杆与胶囊、恢复默认、快捷应用配置按钮（仅经典五卡显示，其它布局提示切回）；`drawPresetPreview` 绘制预览。
  - `ScenePage` 大卡响应式：音乐卡宽度 >700 切换大卡版式并同步来源/播放/心形命中区；车控卡宽度 >600 三列增大并同步触摸分列（pad 40）。
- **9 张用户壁纸压缩打包与 Bitmap 渲染（`Wallpapers` / `WallpaperRenderer`）**：
  - 资源 `res/drawable-nodpi/preset_wallpaper_0..8.jpg`（源图用户 1,2,5,6,7,8,9,11,12 号，居中裁切 1920×1080 RGB，JPEG q83 optimize+progressive，合计 1,977,714 B）。
  - `Wallpapers` 精简为 `WallpaperSpec(index,name,desc,resName)` 元数据，9 张命名：绯刃余晖/暮蓝海线/碧海红帽/雪夜列车/窗畔果香/夕照单车/雾原星尘/白墙笑颜/流星之夜。
  - `WallpaperRenderer` 重写：`draw(canvas,spec,w,h,night,resources)` 按目标尺寸计算 2 的幂 `inSampleSize` 解码、居中裁切铺满、`(resName,w x h)` LRU 缓存（10 条/40MB）、夜间 40% 黑+顶部渐深罩层；`drawCustom` 共用罩层；`clearCache`。
- **诊断日志补全（`MapEmbed` / `LauncherView` / `MainActivity`）**：
  - 主屏配置变化（`MainActivity.onConfigurationChanged`：orientation/screenDp/smallestWidthDp/densityDpi/rotation/real/density）；主屏显示变化（`MapEmbed` 默认屏 DisplayListener）；分屏视图配置变化（`MapEmbed.onConfigurationChanged`）；虚拟屏/主屏快照 `vd=id,rot,real,density,orient,cfg` / `main=...`。
  - 任务快照 `taskSnapshot`（`id,d,s,WxH`）；启动决策日志；预热全链路（排程/延后/跳过/触发/开始/虚拟屏就绪/首帧 `sinceLaunchMs`/就绪 `prewarmFrames+elapsedMs`/切入前台 Surface/静默失败）；页面切换与浮层开合；焦点回收 `trigger/method/taskId/rootId/display/targetDisplay`；触摸失败 WARN 全字段；宿主/可见性/Texture/虚拟屏生命周期/旋转异常日志。
- **文档与测试**：
  - 精简重构根 `README.md` 与 `docs/{README,配置,接口文档,调研案例,验收对照}.md`，统一索引与阅读路径；新增 `docs/evidence/v0.13.0/`（10 张截图 + `00-verify-v0130.txt`）。
  - JVM 单测新增 4 条（CardLayout 4 方案/编码回退、Wallpapers 9 资源、SplitLaunchPolicy 任务隔离分支），共 10 类 56 条。

### 变更

- `version.properties`：`0.12.0`（12）→ `0.13.0`（13）。
- `LauncherView`：`cardPreset` 取代 `cardLayout: List<Slot>`；`onResume` 记录桌面回前台并 `schedulePrewarm()`；`onLauncherStopped/onDetachedFromWindow/showPage/showOverlay/closeOverlay` 补日志；`openQuickApp/openDrawer/openRecents` 接入任务隔离重定向；`openSettings.onCardLayoutChanged` 读取 `Preset`。
- `ScenePage`：`setCardLayout(Preset)`；`layoutRects` 用 `CardLayout.widths(preset)`；音乐/车控大卡响应式绘制与触摸坐标同步。
- `SettingsCenter.drawWallpaper` 移除未用局部变量；预设缩略图调用 `WallpaperRenderer.draw(..., resources)`。
- `MapEmbed`：`ensureDisplay` 支持预热 Surface 重绑与 `resize` 重绘；`onSurfaceTextureUpdated` 首帧日志增加 `attachMs/vd/mainDisplay/tasks`；`launch` 决策重写；`releaseDisplay` 释放 `ImageReader/Surface` 与 `prewarmMode`。
- `MainActivity.onConfigurationChanged` 增加主屏配置日志。

### 修复

- **打开高德后回桌面卡死/触摸无响应**：高德 `MainMapActivity` 为 `singleTask`，v0.12 回桌面时自动 `moveTaskToDisplay` 把主屏任务搬回虚拟屏导致跨屏配置重建/焦点错乱；v0.13 绝不自动迁移：主屏占用时占位提示，显式重试回收后新开；抽屉/快捷卡/最近任务点击内嵌任务直接切分屏页。
- **预热首帧误判**：虚拟屏刚建好时的空白帧不再计入预热首帧，只在 `launched` 后统计。
- **预热在前台抖动时丢失**：桌面不在前台时预热改为延后重排（不标记完成），回到桌面 10 秒后仍可预热。
- **预设壁纸体积与夜间可读性**：新图 q83 压缩后仅 +1.89 MiB；夜间统一暗部罩层保证浅色字可读。
- **诊断信息不足**：补齐主屏旋转/config、任务快照、焦点、页面切换、预热、触摸失败等明细字段。

## [0.12.0] - 2026-12-16

落实 3 条使用需求：排查并修复分屏/画中画「停在最后一帧无反应」「启动时偶发卡死/整个桌面无响应」并优化启动性能；壁纸「预设风景」由文字胶囊改为图片缩略图（参考嘟嘟壁纸库，无文字标签）；系统设置左侧菜单按 iOS/macOS 设置侧栏加大字号与行距并支持滚动。

### 新增

- **分屏卡周期自愈与防冻结（`MapEmbed`）**：
  - `healthTick()`：宿主在分屏页可见且前台时由 1s ticker 驱动（内部 2s 节流），检测 VirtualDisplay 输出面身份（`VirtualDisplay.getSurface()` 与当前 `TextureSurface` 不一致/失效则重绑，不重启应用）；RunningTaskInfo 连续 2 次确认任务不在本虚拟屏则自动重新拉起/迁移。
  - `onLoading` 回调：承载应用被回收/任务消失后重新拉起前，宿主切回「正在加载」占位并隐藏旧帧，不再长期停在最后一帧；重新拉起同时清零 `framesSeen`/`readyNotified`，看门狗与迁移兜底重新生效。
  - 重新拉起冷却（4s）与次数上限（3 次），达到上限回退失败占位（带重试/更换应用），避免无限重启。
  - `onHostStopped()/onHostResumed()`：桌面 onStop/onResume 时同步分屏体检（输出面重绑 + 任务归属复查）。
  - 看门狗不再在 4s 硬失败：删除 `migrateIfNeeded` 第 5 轮（约 4s）`fail()`；`watchdog` 在虚拟屏已有任务或尚未看到任务时每 5s 逐次延长（最多 3 次，约 21s）再判失败，避免冷启动高德较慢时提前 `releaseDisplay()` 把启动中任务踢回主屏导致系统窗口状态错乱。
- **Android 9/10（API 28/29）分屏兼容**：
  - `AppTask(taskId, stackId, displayId, widthDp, heightDp)`：RunningTaskInfo 读取改为缓存隐藏字段；API 28 无 `displayId` 字段时用任务 `configuration.screenWidthDp/HeightDp` 与虚拟屏/主屏 dp 尺寸对比得出三态（确认在/确认不在/判不准），判不准不误动。
  - `moveStackToDisplay` 使用 `RunningTaskInfo.stackId` 作为第一参（Android 9 无 moveTaskToDisplay/moveRootTaskToDisplay 时可用）。
  - `restoreLauncherFocus()` 仅 Android 10+ 执行（多屏多 resume）；Android 9 单 resumed 下改为 `wakeEmbeddedTaskIfNeeded()`：`ActivityManager.getService().getAllStackInfos()` 严格筛选 `displayId == 本虚拟屏` 的栈，调用 `setFocusedStack(stackId)`（兜底 `setFocusedTask(taskId)`）补一次 onResume，不碰主屏任务、不重发 Intent。
- **启动性能优化（`MapEmbed` + `PipApi` 反射缓存）**：
  - 底部新增私有 `PipApi`：ActivityTaskManager/ActivityManager/WindowManager 服务句柄、反射方法表、RunningTaskInfo/StackInfo 字段、InputManager/窗口 Session 等只解析一次并缓存；桌面前台初始化时在后台线程 `MapEmbed.warmup()` 预热，避免首次点分屏在主线程生成 Binder 代理方法表（实测主线程 ~120ms 阻塞）。
  - `ensureDisplay` 建虚拟屏改为直接调用公开 API `DisplayManager.createVirtualDisplay`；`lockDisplayOrientation/lockDisplayRotation/dontOverrideDisplayInfo` 移到后台线程 `e03-pip-lock`，与 180ms 横屏配置等待并行；`pollLaunch` 等待后台锁定完成才启动。实测建屏准备主线程耗时 124ms → 4~7ms，冷启出画面端到端 412ms → 273~308ms。
  - 首帧后取消后续迁移轮询；新增日志字段 `createMs/setupMs/elapsedMs`（出画面总耗时）。
- **壁纸预设图片缩略图（`SettingsCenter.presetThumbnails`）**：
  - 「预设风景（9 张）」文字胶囊行替换为 9 张 146×82（16:9）圆角实景缩略图一排（用 `WallpaperRenderer.draw` 按当前日/夜配色真实渲染并复用其缓存），不显示文字标签；选中项用主题强调色描边环（3px）+ 右上角圆形勾选徽标，未选中细描边（iOS 壁纸库/照片选择器风格）。
  - 移除「点选切换」文本行；壁纸页下方自定义静态/动态视频/GIF/轮播分组整体顺延 +36，修复预存「使用自定义壁纸」按钮压到预设区的问题（移到自定义分组标题行右侧胶囊）。
- **系统设置左侧菜单加大与可滚动侧栏（`SettingsCenter`）**：
  - 字号 19→22（分组标题 16→17）、行高 28→40、行距 29→44、图标底 24→28、图标 14→16、行圆角 15→16，文字超宽自动 `fitText` 省略。
  - 左侧面板支持上下拖动滚动 + 惯性 fling（`OverScroller` + `navFlingRunnable`）、右侧细滚动条（滚动时加深）、裁剪在面板圆角内；打开设置时按 `initialKey` 自动将选中项滚到面板中部可见位置；滚动后点击项命中区随当前绘制位置更新；`onTouchEvent` 区分拖动与点按（位移阈值 10px）。
- **研究补充**：`docs/调研案例.md` 新增 §15（iOS HIG 44pt 触控目标 / macOS System Settings 侧栏 / Apple Photos 与 macOS 壁纸库缩略图 / W3C WCAG 2.5.5 / Material 48dp / AOSP VirtualDisplay 与 Runtime 资源 / cardesk 画中画黑屏自愈与 Android 9 单 resumed 唤醒 / API 28 RunningTaskInfo 字段调研），累计 60 个 GitHub 开源项目 + 历轮平台文档/本地参考案例 90+ 项。

### 变更

- `version.properties`：`0.11.0`（11）→ `0.12.0`（12）。
- `LauncherView`：新增 `hostForeground`；1s ticker 在分屏页且前台时调用 `mapEmbed.healthTick()`；初始化时后台线程 `MapEmbed.warmup()`；`onResume` 末尾 `mapEmbed.onHostResumed()`、`onLauncherStopped` 调用 `mapEmbed.onHostStopped()`；`mapEmbed.onLoading` 切回加载占位。
- `MapEmbed`：新增 `healthTick/onHostStopped/onHostResumed/onLoading`；`relaunchForMissing/healSurfaceIfNeeded/wakeEmbeddedTaskIfNeeded`；`runningAppTasks` 返回结构扩展并缓存字段；`isOnOurDisplay` 三态判据；`moveTaskToDisplay(AppTask)`；`PipApi` 反射缓存与 `warmup()`；删除未使用的 `wmService()` 与局部 `focusMethods`。
- `SettingsCenter`：`drawWallpaper` 预设分区改为 `presetThumbnails` 并顺延下方 y 坐标；`drawNav` 重写为可滚动大行高布局；新增 `navScroll/navMaxScroll/navAutoScroll/navTouchActive/navDragging/navVelocity/navScroller/navFlingRunnable` 与 `computeScroll()`；`onTouchEvent` 增加侧栏拖动/fling/点按区分；删除预存的按钮错位（「使用自定义壁纸」改为标题行胶囊）。

### 修复

- **画中画/分屏卡停在最后一帧、点按无反应**：周期体检 + 重拉前切回加载占位 + 重置帧标志；实测分屏页强杀承载应用后自动重新拉起并恢复出画面（v0.11 会永久冻结且 InputDispatcher 报 Dropping event）。
- **启动高德时偶发卡死 / 整个桌面或系统无响应**：移除 4s/6s 硬失败释放虚拟屏逻辑（冷启慢时会把启动中任务踢回主屏），改为看门狗逐次延长；输出面丢失重绑；Android 9 单 resumed 不再把焦点抢回主屏导致承载应用暂停。
- **首次点分屏主线程卡顿**：反射缓存后台预热 + 显示锁定异步并行，主线程建屏准备 124ms → 4~7ms，冷启总出画面 412ms → 273~308ms。
- **壁纸预设行文字胶囊与筛选**：改为真实图片缩略图、无文字、选中描边环 + 勾选；修复「使用自定义壁纸」按钮位置错乱。
- **设置左栏文字偏小、行距过密易误触**：按 iOS/macOS 侧栏规范加大字号/行高/点击区并支持滚动与惯性，滚动条提示。

## [0.11.0] - 2026-12-16

落实 6 条使用需求：彻底修复高德分屏冷启 90° 与「已正常打开后再进分屏无反应/丢状态」；底部 Dock 常驻悬浮窗覆盖所有应用并隐藏原车底栏（参考嘟嘟会员底座）；动态壁纸时禁用横滑切静态且壁纸切换去文字提示；修复壁纸设置页分区标题与卡片、快捷应用编辑胶囊与图标的重叠；首页底部五卡按 iOS 小组件 + macOS 玻璃风格重排；新增日间/夜间/自动主题记忆与强调色预设/自定义选色（参考溯璃后台主题色）。

### 新增

- **主题模式与强调色（`core/ThemeColors.kt` 新建）**：`Themes` 纯逻辑对象——模式 `auto/day/night`（自动按本地时间 06:00–18:00 日间、其余夜间，`minuteNow/resolveNight/normalizeMode/modeLabel`）；`PRESETS` 6 个强调色（青碧默认 0、溯璃紫 `#7C3AED`、品牌蓝 `#2563EB`、松绿 `#16A34A`、琥珀 `#F59E0B`、珊瑚 `#EF4444`，参考 `suzuriel-admin-ui` / `suzuriel-admin-mp` 主题色）；`withAccent(base, accentColor)` 派生 accent/accentSoft/accentLight/accentInk/glow（日间强调色压暗 12%、夜间 accentLight 提亮 20%，按亮度自动选择 accentInk 对比色）；`parseHex/toHex/hsvColor/hueOf/mix/withAlpha`。
- **`Prefs` 新增**：`themeMode`（key `theme_mode`，未存时兼容旧 `night_mode` 默认 night）、`nightMode` 改为按模式解析的 getter、`accentColor`（key `theme_accent_color` 默认 0）、`persistentDock`（key `dock_persistent_overlay` 默认 true）；`LauncherView` 1 秒 ticker 新增 `checkAutoTheme()`（自动模式运行中每分钟生效，应用主题/壁纸并刷新设置页）。
- **设置中心「日夜模式」重做**：主题模式 3 段胶囊（日间/夜间/自动）+ 说明；主题色分组 6 个预设色圆（选中外环 + 勾选 + 名称）+ 自定义色相条（彩虹渐变 + 旋钮 + 预览圆 + hex）；「关于」页日夜胶囊改为三态并复用 `onThemeModeChange`。
- **底部 Dock 常驻悬浮窗（需求 2，参考嘟嘟会员底座）**：`MainActivity` 新增 `onStop → launcher.onLauncherStopped()`、`onDestroy → launcher.onLauncherDestroyed()`；`LauncherView` 复用第二个 `DockBarView` 以 `WindowManager.addView` 挂为系统悬浮窗（`onStop` 显示、`onResume` 隐藏，回桌面继续用桌面内 Dock 避免重复），`SYSTEM_ALERT_WINDOW` 权限优先 `TYPE_APPLICATION_OVERLAY(2038)`，system 包回退 `TYPE_SYSTEM_ERROR(2010)`/`TYPE_SYSTEM_OVERLAY(2006)`；`DockBarView` 新增 `designScale`（悬浮窗 0.8333 缩放 + 触摸坐标换算）；悬浮窗与桌面共享 `LauncherView.state`，动作含分屏/返回（`InputManager.injectInputEvent` 注入 `KEYCODE_BACK`，失败回退 `input keyevent 4`）/主页/抽屉/最近任务/360/媒体上一首播放暂停下一首/空调电源与主副驾温度/前除霜；`applySystemPolicy` 在 `hideDock || persistentDock` 时隐藏原车底部导航栏（`immersive.navigation=*`），设置「Dock 与导航栏」页新增常驻开关（默认开）与说明。
- **设置中心「Dock 与导航栏」页**：三开关（隐藏原车状态栏 / 隐藏原车导航栏 / 底部 Dock 常驻），显示当前 `policy_control`，说明常驻悬浮窗与 system 包要求。
- **`MapEmbed` 分屏高德稳定性（需求 1）**：新增 WMS 反射 `freezeDisplayRotation(displayId, ROTATION_0)` / `thawDisplayRotation(displayId)` 冻结/解冻虚拟屏旋转（`ensureDisplay` 顺序：建屏 → `setIgnoreOrientationRequest` → 冻结旋转 → `dontOverrideDisplayInfo` → 触摸通道 → `DisplayManager.DisplayListener` 旋转监听兜底 → 等待横屏配置后启动）；`pollLaunch` 增加 rotation 判断（`ROTATION_0` 才算横屏）与 waits 重锁；`moveTaskToDisplay` 支持 2 参 `moveRootTaskToDisplay/moveStackToDisplay/moveTaskToDisplay`（实测命中 `moveRootTaskToDisplay(int,int)`），已打开应用先尝试把原任务移入虚拟屏保留状态，失败再 `FLAG_ACTIVITY_MULTIPLE_TASK` 兜底；`ensureAlive` 只认「本虚拟屏上的任务」（`runningAppTasks().any { it.displayId == displayId }`），任务被正常全屏打开挪回主屏后重新拉起并迁回；首次出画面/启动/迁移后延迟调用 `restoreLauncherFocus()` 把输入焦点拉回主屏桌面（避免硬件按键被虚拟屏抢走，且避免随后新增悬浮窗被挂到虚拟屏）。
- **首页五卡 iOS 小组件 + macOS 玻璃重构（需求 5，`ScenePage.kt`）**：快捷应用头部独立行（标题 + 编辑胶囊，4 个 38px 图标 + 15 号标签）；音乐卡顶部来源胶囊（红音符徽标 + 粗体来源 + chevron，点击切源）、84×84 封面圆角 18、心形圆底描边、实心 accent 播放圆；座舱舒适 pad16 + 圆形激活底/描边 + ON 标签 + 档位短条；胎压未连接胶囊 badge + CarTop + 四轮 28 号数值；续航 50 号大数值 + 带端点白点的 accent 进度条 + footer。
- **单测**：新增 `ThemeColorsTest` 5 条（自动时段边界 06:00/18:00、模式规范化、颜色/HSV 往返、withAccent 日/夜对比度、预设包含 `#7C3AED`/`#2563EB`）；JVM 单测 47 → 52 条。

### 变更

- `version.properties`：`0.10.0`（10）→ `0.11.0`（11）。
- `app/src/main/AndroidManifest.xml`：新增 `SYSTEM_ALERT_WINDOW` 权限（底部 Dock 常驻悬浮窗）。
- `SettingsCenter`：构造参数 `onNightChange` 改为 `onThemeModeChange: (String) -> Unit`，新增 `onAccentChange: (Int) -> Unit`；壁纸页重排 6 个分区纵坐标（161..1004），修复「GIF 动图壁纸 / 壁纸轮播」标题压住上组卡片底边；「Dock 与导航栏」页重写为三开关 + `policy_control` 显示；`drawAbout` 日夜胶囊三态。
- `LauncherView.switchWallpaperBySwipe`：动态壁纸（视频/GIF 生效）时直接跳过并记日志，不清除视频/GIF标记；移除「壁纸 · 名称」Toast；静态预设仍可横滑切换。
- `LauncherView.applyCardStyle` 经 `Themes.withAccent` 注入强调色；`openSettings` 回调改为 `onThemeModeChange`（写 `themeMode`、应用主题/壁纸并刷新设置页）与 `onAccentChange`（写 `accentColor`、应用主题并刷新）；`onUiPrefsChanged` 追加 `applySystemPolicy()`。
- `ScenePage`：快捷应用卡改为头部行 + 图标区（编辑态/拖拽 ghost 同步调整）；音乐卡新增 `musicSourceText/musicSourceRect` 与圆形按钮命中区；座舱舒适改圆形控制盘；胎压/续航重排。

### 修复

- **高德冷启/重启进入分屏仍旋转 90°**：除 `setIgnoreOrientationRequest` 外额外反射 `freezeDisplayRotation(displayId,0)` 冻结虚拟屏旋转并监听显示旋转变化重新锁定；启动前等待虚拟屏横屏配置且 `rotation==0` 才启动；日志记录 rotation/real 尺寸。
- **正常打开高德后进分屏页无反应**：启动前扫描 `getRunningTasks`，在其它屏的已打开任务通过 `moveRootTaskToDisplay` 直接迁入虚拟屏（保留同一任务/页面状态），MuMu 上实测 `taskId=351/354` 从主屏迁入并首帧呈现；旧版只认 3 参以上迁移方法导致不命中，现兼容 2 参签名。
- **离开分屏后正常打开高德再回分屏页画面停住/无触摸**：`ensureAlive` 改为只认本虚拟屏任务（原实现只要任意屏有该应用任务就认为存活，实际虚拟屏已空、只剩最后一帧且触摸无窗口可收），检测到任务不在虚拟屏即重新拉起并迁回；`onVisibilityChanged`/浮层收起触发校验。
- **悬浮 Dock 偶发挂到虚拟屏（主屏看不到）**：根因是嵌入/迁移任务后系统输入焦点切到虚拟屏，后续新加的 Type 2038 悬浮窗随焦点显示被加到虚拟屏；迁移后 300ms 与首帧后 200ms 调用 `restoreLauncherFocus()` 把焦点恢复主屏桌面（验证 `FocusedDisplayId=0` 且悬浮窗 `mDisplayId=0`）。
- **壁纸切换文字提示与动态被横滑覆盖**：去掉切换 Toast；动态壁纸生效时横滑直接跳过，预设索引/动态标记保持不变。
- **UI 文字/胶囊重叠**：壁纸设置页分区标题与卡片底边重叠已重排；首页快捷应用「编辑」胶囊不再压住第 4 个图标。
- **Dock 常驻后回桌面重复**：`onResume` 隐藏悬浮窗、使用桌面内 Dock，仅在其他应用前台时显示悬浮窗。

## [0.10.0] - 2026-12-16

落实 4 条使用需求（参考嘟嘟桌面与 iOS/macOS 设置风格）：视频壁纸与 GIF 动图壁纸共用应用内导入模块；第二页分屏卡可配置任意已安装应用（默认高德），修复启动黑屏并增加失败/超时回退占位与系统画中画设置入口；设置中心整体重构为 iOS/macOS 分组卡片风格；首页/分屏页音乐卡来源行可直接点击切换音乐来源/播放器。

### 新增

- **GIF 动图壁纸（参考嘟嘟桌面规格：动画文件不大于 5MB、GIF 格式）**：新增 `core/GifWallpaper.kt`（日/夜双槽落盘 `filesDir/gif_wallpaper/`，`MAX_BYTES=5MB`，纯函数 `isGifHeader/validate` 与 `importFromFile` 校验文件头、大小、首帧可解码并原子写入，失败写 `lastError`）；`Prefs` 新增 `gifWallpaper` / `gifWallpaperEnabled`；`LauncherView` 新增 `gifView`（`ImageDecoder.createSource` + `AnimatedImageDrawable` 循环播放，优先级 GIF > 视频 > 自定义静态 > 预设，轮播/横滑切预设时自动关闭 GIF）。
- **壁纸导入模块统一**：`WallpaperPickerPage` 新增 `Kind = IMAGE / VIDEO / GIF`；三种类型共用规格提示 → 应用内目录浏览 → 缩略图/文件大小 → 返回上一级流程，视频缩略图用 `MediaMetadataRetriever` 抽帧（前 48 个）、GIF 用首帧；`LauncherView.openWallpaperFilePicker(kind, night)` / `importFromLibrary(file, kind, night)` 统一校验、导入、启用与互斥切换；`MainActivity.startVideoWallpaperImport/startGifWallpaperImport` 直接打开应用内选择器（不再依赖系统 DocumentsUI 视频选择器）。
- **视频壁纸规格对齐嘟嘟桌面**：`VideoSpec` 硬上限改为 `2560×1440 / 60fps / <500MB`（新增 `MAX_BYTES=500MB` 并在 `check` 中拒绝超限），`VideoWallpaper.MAX_BYTES = VideoSpec.MAX_BYTES`；软上限保持 1080p30，超出仅提示可能卡顿。
- **分屏应用可选任意已安装应用（参考嘟嘟桌面画中画）**：新增 `core/SplitScreen.kt`（`AUTO=""` 自动优先高德诊断包→正式包→其它 `com.autonavi.*`；`OFF="__none__"` 关闭分屏；显式包名校验已安装；`isAuto/isOff/isAmap/resolvePackage/label`）；`Prefs.splitAppPkg`（key `split_app_pkg`）。
- **设置中心「分屏与画中画」页**（原「双画中画」占位改为实页）：当前分屏应用/状态；「选择应用」复用 `DrawerPage` 全部应用选择器（排除自身，清空=自动（高德）、可搜索/滚动）；「恢复自动（高德）」「关闭分屏」「重新加载」；「打开系统画中画设置」优先 `android.settings.PICTURE_IN_PICTURE_SETTINGS`，无入口时回退所选应用详情 / 系统设置；说明内嵌、回退与系统包要求。
- **`MapEmbed` 通用化与防黑屏**：`setTarget(pkg, restart)` 支持任意应用（高德优先显式 `MainMapActivity`，其它用启动 Intent）；新增 `onReady`（首帧后 `alpha 1` 露出内嵌画面）、`onFailed(reason)`、`failReason`、`BLACK_TIMEOUT_MS=6000` 看门狗、迁移失败判定、`runningAppTaskIds()/removeStrayTask()`（应用拒绝虚拟屏、任务误落主屏且迁移失败时仅清理本次新建任务，不抢占桌面）；`moveTaskToDisplay` 兼容 3/4+ 参签名并记录迁移结果；`ensureDisplay` 仅在配置有效且未失败时建屏。
- **`NavPage` 分屏占位与音乐来源点击**：新增 `splitConfigured/splitFailed/splitFailReason/splitAppLabel`、`onPickSplitApp/onRetrySplit/onPickSource`；未启用/加载中/失败三态占位（失败显示原因与「重试 / 选择分屏应用」），彻底替代旧「未在导航」静态地图占位；`pickSplitRect()/retrySplitRect()` 可点；音乐卡「来源 ⌄」命中区触发 `onPickSource`。
- **音乐卡直接选择音乐来源/播放器**：新增 `ui/pages/MusicSourcePickerPage.kt`（居中面板 560..1360 × 116..964，列出固定 9 个来源：色块音乐图标、名称、已安装/兜底来源/当前、勾选当前）；`ScenePage.onPickSource`、`NavPage.onPickSource` 与 `LauncherView.showMusicSourcePicker()`：选中即写 `musicSource/defaultMusicSource` 并调用 `MediaBridge.selectSource(launch=true)` 拉起已安装播放器，Toast 区分已拉起/未安装/兜底来源。
- **设置中心 iOS / macOS 风格重构**：左侧玻璃导航栏改为分组标题 + 彩色圆角图标（新增 `Icons.Kind`：KEY/TIMER/IMAGE/LYRICS/DOCK/LAYERS/CLOUD/UPDATE/LIGHT/CAMERA/CAR/WRENCH/ACTIVITY/FILE/INFO）+ 选中强调条；右侧每页改为圆角 26 内嵌分组卡片（`group()`，暗色半透明底 + 1px 描边）+ 内缩分隔线（`line()`）；新增 iOS 拨动开关（`iosSwitch()` 66×34 白色滑块）、分段式胶囊、胶囊按钮/操作按钮统一圆角与层级；全部 27 个设置页（启动/按键/方控/任务/媒体/日夜/壁纸/卡片/歌词/分屏/导航栏/浮层/局域网/云端/更新/氛围灯/360/启停/车辆信息/热点/ADB/原厂设置/默认设置/系统诊断/重启/日志/关于）重新排版分组与相对坐标，保留全部原功能与命中区。
- **WallpaperPickerPage 文案与列表适配**：按类型显示标题「请选择一张壁纸文件 / 一段视频文件 / 一段动图文件」、规格行（图片 ≤5000×4000；视频 ≤2560×1440@60帧、MP4、<500MB；GIF ≤5MB、GIF 格式）、目录计数单位（张图片/个视频/个动图），视频仅列出 `.mp4`、GIF 仅列出 `.gif`。
- **单测**：新增 `WallpaperAndSplitTest` 5 条（GIF 头/规格校验、视频 2560×1440/60fps/500MB 硬上限、分屏偏好语义），JVM 单测 42 → 47 条。

### 变更

- `version.properties`：`0.9.0`（9）→ `0.10.0`（10）。
- `LauncherView` 新增 `refreshSplitTarget/syncMapEmbedVisibility/reloadSplitApp/openSplitAppPicker/showMusicSourcePicker`；移除旧 `openMap/onVideoWallpaperPicked/copyUriToCache/openLibraryPicker`；`openSettings` 传入 `onPickGif/onPickSplitApp/onSplitAppChanged/onReloadSplit`；`showPage` 用 `syncMapEmbedVisibility()`（加载中透明露出占位，出帧后 alpha 1）。
- `SettingsCenter` 构造新增 `onPickGif/onPickSplitApp/onSplitAppChanged/onReloadSplit`，`dualpip` 导航标题改为「分屏与画中画」并接入 `drawSplit`；壁纸页新增「GIF 动图壁纸」开关/日间动图/夜间动图（导入/删除/大小）并整体压缩行距；`usePresetWallpaper` 同步关闭 GIF。
- `DrawerPage` 选择器模式副标题/底部文案改为通用「点击选择 / 点击应用即可选择」，新增 `clearLabel` 参数（分屏选择器清空为「自动（高德）」）。
- `MainActivity` 移除旧系统视频选择器策略链与 `REQ_VIDEO_WALLPAPER*` 结果分支，视频/GIF 壁纸统一走应用内选择器。
- `LauncherView.importFromLibrary` 静态/视频/GIF 三类互斥启用（选中 GIF 关闭视频/静态/默认日夜，反之亦然）。

### 修复

- **分屏卡启动黑屏**：加载期间不再直接显示黑屏 `TextureView`，而是占位文案 + 首帧后 `onReady` 淡出；建屏失败/应用拒绝多屏/迁移失败/6 秒无画面统一 `onFailed` 回退占位并给出原因，提供「重试」「选择分屏应用」按钮；未配置或关闭分屏时显示「未启用分屏应用」引导，不再黑屏。
- **视频壁纸导入失败/依赖系统选择器**：改为应用内选目录 + 规格提示 + 缩略图，车机没有 DocumentsUI 视频选择器也能导入；超 500MB / 超 2560×1440 / 超 60fps 在导入前拒绝并提示原因。
- **误落主屏抢占**：`MapEmbed` 记录启动前任务集合，若目标应用拒绝虚拟屏并在主屏新建任务且迁移失败，仅移除本次新建任务后回退占位，避免把桌面顶掉。
- 音乐卡「网易云音乐 ⌄」等来源行可点击切换，不再只能进设置页或点空卡。

## [0.9.0] - 2026-12-16

修 6 条使用需求：首次进入分屏页打开内嵌高德不再被 MuMu 标签页管理器抢走窗口/旋转 90°；Dock 按 macOS 风格重排并把分屏键移到最左前；取消横滑进分屏页改为首页横滑切换 9 张预设壁纸；参考嘟嘟桌面重做静态壁纸导入并移除在线壁纸区域；设置中心放大字号并补齐自动任务/桌面卡片/弹窗与浮层/氛围灯/启停控制；全部应用抽屉改为 iOS App Library 风格（磨砂 + 大图标 + 隐藏包名）。

### 新增

- `MapEmbed` 启动方式：`launch()` 改用 `context.applicationContext.startActivity(intent, bundle)`（无 resultTo/来源 Activity），避免 MuMu `RecentTaskMonitor` 在 `ActivityStarter` 新任务路径给虚拟屏高德任务发送 `VAddressShellNotifier#notifyOpenTab`（`newTask=true`）导致宿主新建「高德地图」标签并切走窗口。
- `DockBarView` mac 风格重排：悬浮圆角底板 `PLATE=(32,10,1888,86)`、三分隔线；`SPLIT_RECT=(78,26,206,70)` 移到最左前（命中 70..214 × 20..76），后续导航/媒体/车控坐标同步重排并居中对称留白（图标与命中区同步迁移）。
- `LauncherView.switchWallpaperBySwipe(step)`：仅首页横滑调用 `Wallpapers.prev/next` 切换 9 张预设（关闭自定义/视频/默认日夜，持久化 `design_wallpaper_index`，Toast `壁纸 · 名称`，日志 `E03/Scene 横滑切换壁纸`）；`blocksPageSwipe` 改为仅拦截首页快捷卡编辑区/第二页全部横滑。
- 静态壁纸导入（参考嘟嘟桌面）：新增 `WallpaperPickerPage`（规格提示「图片尺寸不大于 5000×4000 / 支持 PNG、JPG、JPEG、WEBP、BMP / 建议 16:9」→ 应用内目录浏览：文件夹图片数、图片缩略图懒加载 + 文件大小、上一级/滚动/fling、返回设置壁纸页）；`MainActivity.startWallpaperImport` 改为直接打开该选择器；`CustomWallpaper` 新增 `MAX_SRC_W=5000/MAX_SRC_H=4000`、`lastError` 精确失败原因（尺寸超限/格式损坏/解码失败等）；`LauncherView.openWallpaperFilePicker`；`Manifest` 增加 `READ_EXTERNAL_STORAGE (maxSdk 32)`、`requestLegacyExternalStorage=true`、`MainActivity` 按版本申请存储读取权限。
- `ScheduledTasks`（`scheduled_tasks_json`）、`TaskScheduler`、`TaskAlarmReceiver`：开机后/进入桌面后 → 打开应用/开启热点/关闭热点，0–30 秒延迟；BOOT 走 `AlarmManager.setAndAllowWhileIdle` + 显式 PendingIntent，LAUNCH 走进程内 Handler（每进程仅注册一次）；`BootReceiver` 注册开机任务；`LauncherView.onResume` 注册进桌面任务。
- 设置中心补齐页面：自动任务（导入示例/新建任务编辑器/启停开关/删除）、桌面卡片（卡片透明度/圆角滑杆、6 色胶囊、5 卡尺寸档位/显示、恢复默认、配置快捷应用卡）、弹窗与浮层（空调/应用抽屉/最近任务/设置四档透明度 + 恢复默认）、氛围灯（启用/仅夜间/颜色模式/固定色/亮度/颜色预览，如实说明未接入车控）、启停控制（`issKeepEnabled`、状态读取、关闭/开启/刷新按钮）。
- `Ui.withOverlayOpacity`：临时按 `CardStyle.applySurfaceOpacity` 缩放 `Skin.pal` surface 三层面后绘制并恢复；`DrawerPage` / `RecentsPage` / `ClimatePage` / `SettingsCenter` 分别使用 `drawerOpacity / floatOpacity / climateOpacity / dialogOpacity`。
- `Prefs` 新增：`climateOpacity/drawerOpacity/floatOpacity/dialogOpacity`、`issKeepEnabled`、`ambientEnabled/ambientNightOnly/ambientMode/ambientFixedColor/ambientBrightness`。
- `VehicleBridge` 新增 `readIssState()` / `setIssEnabled(on, onResult)`（`FUNC_ISS=0x20020100`，两参 `setFunctionValue`）；`LauncherView.onResume` 在 `issKeepEnabled` 时进程启动尝试关闭启停。
- `Ui.Icons.Kind.SEARCH` 放大镜图标。

### 变更

- 设置中心字号整体加大：标题 44、分区标题 21、左导航分组 17/项 20、`switchRow` 25、`valueRow` 24/22、`chipRow` 23/19、`button` 22、`actionRow` 23/19/20、提示 19–20；`drawWallpaper` 移除底部「在线壁纸」入口与相关字段/方法/弹层（置灰在线壁纸代码从设置中心清理）。
- `DrawerPage` iOS 风格重写：面板 `48..1872 × 84..952` 圆角 44、44 号标题、居中搜索栏（放大镜 + 搜索）、关闭/清空胶囊；6 列网格 `cell 276×220 / gap 18×14 / start (87,226)`、图标 124 squircle 圆角裁切 + 柔和底座、仅应用名 24 bold（不再绘制包名）、footer/滚动条同步；13 个应用 3 行完整显示。
- `LauncherView.openSettings(initialKey)` 支持回到指定设置页；壁纸选择器导入完成/取消后返回「壁纸」页；新增 `onCardLayoutChanged/onCardStyleChanged/onOpenQuickEdit` 回调；`TaskScheduler` 增加进程级防重入。
- `version.properties`：`0.8.0`（8）→ `0.9.0`（9）。

### 修复

- **首次进入高德时屏幕比例变化/像旋转 90°/卡在高德地图**：根因是 MuMu `RecentTaskMonitor` 把虚拟屏上的新高德任务（`displayId>0, newTask=true`）通知宿主标签页管理器，宿主新开并切到「高德地图」标签、窗口切竖屏旋转；改用 `applicationContext` 启动后不再触发来源任务通知，日志无高德 `notifyOpenTab`，MuMu 窗口保持 E03 桌面标签正常比例。
- **桌面静态壁纸导入**：改走应用内目录选择器（不依赖系统相册/DocumentsUI），补尺寸/格式校验与原因提示，支持缩略图与文件大小展示；修复超限图片无提示的问题。
- 自动任务示例的进桌面任务因 Activity 重建重复触发：增加每进程只注册一次保护。
- 设置中心字号偏小：统一放大并核对无溢出（见 `04` 截图）。

### 验证

- 42 条单测全部通过（新增 `ScheduledTasksTest` 2 条）；三变体构建成功；`versionCode 9` / `0.9.0` / `0.9.0-system`；`app-system.apk` `sharedUserId=android.uid.system`、`requestLegacyExternalStorage=true`。
- Android 12 MuMu `emulator-5560`（system 包 uid 1000）：首页横滑两次 `横滑切换壁纸 to=1/2` 且停留首页；第二页首启高德无 `notifyOpenTab`，`03/03b` 证据正常；第二页横滑不切壁纸；Dock 分屏键/新布局截图；设置页字号放大；壁纸选择器规格/目录浏览/超限拒绝/1920×1080 导入成功；浮层透明度 51% 实时生效；自动任务示例导入/停用/删除与示例触发高德一次；全部应用 iOS 风格 3 行完整显示；`logcat -b crash` 无本应用记录。
- Android 9 / 10 AOSP AVD（system 包 0.9.0-system）：首页与 Dock 正常、无崩溃。
- 重启模拟器回归：Android 9 / Android 10 AVD 与 MuMu 5560 均 `adb reboot` 重启（uptime 归零、`boot_completed=1`），重启后自动拉起本桌面且为默认 HOME、crash 0 条；MuMu 重启后自定义壁纸/快捷应用持久化正常，重启后首次进入第二页高德正常横屏且无标签页通知，横滑切壁纸 `to=3 name=日照金山`、设置各页与全部应用抽屉冒烟通过。
- 证据：`docs/evidence/v0.9.0/`（`00-verify-v090.txt`、`00-verify-reboot-v090.txt` + `01`–`21b` 共 23 张截图）。
- 参考资料：`docs/reference/dudu-e03-1.015017/` 打包嘟嘟桌面（领克专享 1.015017，E03 实测；cardesk 的 car 适配为 820A 改）反编译资料，供后续对照（未参与构建、不复制其代码/资源）。

## [0.8.0] - 2026-12-16

修 9 条使用问题：解决打开内嵌高德时窗口旋转 90°（虚拟屏锁方向 + 横屏后就绪再启动 + 焦点回收改用 `setFocusedTask`）；内嵌高德按物理像素 1:1 建屏并缓存反射/任务信息降开销；第二页外边距缩小、新增可拖动分隔条并记忆比例、音乐卡响应式缩窄；进度条支持拖动 seek；开机自动拉起并播放默认播放器；Dock 去掉两个「+」槽换「分屏」胶囊、最近任务图标重绘；首页快捷应用卡支持编辑/点选/清空/拖拽交换并持久化；全部应用抽屉支持滚动显示全部应用。

### 新增

- `MapEmbed` 方向锁定与启动时序：
  - 建屏后先调用 `setIgnoreOrientationRequest(displayId, true)`（反射，兼容 2 参/1 参）再 `dontOverrideDisplayInfo(displayId)`，延迟 180ms 并确认虚拟屏 DisplayMetrics 为横屏后才 `launch(displayId)`（`waitLandscapeThenLaunch` / `pollLaunch`），避免 WMS 建屏初始竖屏配置期间启动高德导致 MuMu `VAddressShellNotifier#notifyOpenTab` 带竖屏方向建标签页；
  - `ensureAlive()` 在 `launchPendingId > 0` 或距上次 launch <2500ms 时不再抢跑，避免绕过等待；
  - 焦点回收缓存 ATMS 的 `setFocusedTask`/`setFocusedRootTask` 方法与桌面 taskId/rootTaskId，DOWN/UP 后 40/180ms 各回收一次，优先 `setFocusedTask`（leaf taskId），其次 `setFocusedRootTask`（rootId）。
- `MapEmbed` 性能优化：
  - 虚拟屏按实际屏幕物理像素建屏：`physicalSize = 视图设计像素 × Design.scaleFor(屏幕)`，密度同比缩放（MuMu 默认比例下 1123x670@200dpi），`TextureView.setTransform(Matrix.scale(viewW/vdW, viewH/vdH))` 1:1 铺满；`TextureView.isOpaque = true`；
  - 缓存 `injectInputEvent` / `MotionEvent.setDisplayId` 反射方法；触摸事件经 `scaledCopy(event)` 按虚拟屏/视图比例缩放（支持多指，供地图缩放）；
  - `onLayout` 在拖动预览期间不刷新排除区；`beginPreviewResize()` / `endPreviewResize()` 让分隔条拖动期间不逐帧 `VirtualDisplay.resize()`，松手只 resize 一次。
- `NavPage` 可拖动分屏：`splitRatio`（最小地图 1000 / 最小音乐 420 设计像素约束）、`mapCardRect()/mapInnerRect()/mediaCardRect()/dividerCenterX()/isDividerHit()/isMediaControlArea()`、`onSplitChange?: (Float, Boolean) -> Unit`；`onSeek?: (Long) -> Unit`；`mapEmbedded` 时跳过静态地图/导航浮层重绘；音乐卡按宽度响应式排版（<520 进入紧凑档：封面 132、字号缩小、控制键间距收窄）。
- 进度条 seek：`NavPage` 进度条命中带（高 36，可点按/拖动），拖动时放大高亮滑块并预览目标时间，松手回调 `onSeek(ms)`；`MediaBridge.seekTo(ms)` 调 `TransportControls.seekTo` 并写 `E03/Media 媒体控制 action=seek`；`LauncherView.seekMedia(ms)` 乐观更新 `state.media` 位置与歌词索引。
- `LauncherView.onNavSplitChanged`：实时更新 `mapEmbed` LayoutParams（与 `nav.mapInnerRect()` 同步），松手保存 `Prefs.navSplitRatio` 并调用 `mapEmbed.endPreviewResize()`。
- `Prefs`：`navSplitRatio`（`nav_split_ratio`，默认 0.74）；`sceneQuickApps`（`scene_quick_apps`，4 项包名）、`sceneQuickAppsConfigured`、`setSceneQuickSlot(index, pkg)`（若 pkg 已在其它格则两格交换，空串清空）、`swapSceneQuickSlots(a, b)`；`autoLaunchMediaApp` 默认 `false` → `true`；移除 `dockQuickApps` / `setDockQuickSlot`。
- `ScenePage` 快捷应用编辑：`quickApps: List<InstalledApp?>`、`quickEditing`、`quickCardRect()`、`onQuickToggleEdit / onQuickPick / onQuickSwap`，右上「编辑/完成」胶囊（76×28），编辑态点格子打开选择器、拖动格子交换（跟随浮标 + 目标高亮），空槽显示「+ 添加」，非编辑态点空槽直接选应用；真实图标经 `Drawable.constantState.newDrawable()` 绘制。
- `DrawerPage` 滚动与选择模式：6 列网格纵向滚动（`scrollY / maxScroll`、拖动 + 惯性 fling、右侧滚动条、`canvas.clipRect` 裁剪）、去除 12 项硬截断，footer 超出一屏时提示「上下滑动查看更多」；新增可选参数 `pickTitle / showClear / onPick` 复用为快捷应用选择器，`清空该格` 点击回传 `null`。
- `DockBarView`：「分屏」胶囊（`SPLIT_RECT` 1748..1852 × 30..66，命中 1740..1860 × 24..72，`splitActive` 高亮，回调 `onSplitToggle`）；去掉两个快捷槽及其相关字段/绘制/命中。
- `Ui.Icons.Kind` 新增 `SPLIT`（圆角方框 + 竖分隔线）；`RECENTS` 重绘为前后叠放任务卡（后卡右上露出 + 前卡完整圆角矩形）。

### 变更

- `LauncherView`：移除 dock 快捷槽逻辑与 `applyDockQuickApps/onQuickSlot/pendingQuickSlot`；`refreshSceneQuickApps()/ensureQuickAppsSaved()/openQuickPicker(slot)` 管理首页快捷应用；`blocksPageSwipe()` 统一判断第二页内嵌地图区 / 分隔条 / 音乐控制区与首页快捷卡编辑态，横滑不再抢进度条、分隔条、地图和快捷卡编辑手势；`showPage` 同步 `dock.splitActive` 并在离开首页时退出快捷卡编辑；ticker 只刷新当前可见页；`openDrawer` 复用作普通抽屉；`seekMedia()` 支持乐观更新。
- `NavPage` 布局：外边距 48→20、卡间 16→12；地图内嵌区 `mapInnerRect()` 随分屏比例变化；静态占位面板/打开高德按钮/导航浮层/车道提示/信息胶囊全部改为相对 `mapInnerRect()` 计算。
- `MediaBridge.launchDefaultIfNeeded`：默认媒体源为通用兜底时回退 `musicSource` 源或 `last_media_pkg` 播放器包；拉起成功后 1.8s 执行 `invalidate()` + `transport("play")`，并写 `E03/Media 启动默认播放器 from=… ok=…`。
- `MapEmbed.updateTapExcludeRegion`：仅保留 6 参旧签名（Android 9/10）路径；Android 12 的 2 参 `(IWindow, Region)` 实测会使主屏该矩形触摸被 InputDispatcher 丢弃，已不再调用。
- 设置中心媒体页开关文案「启动后自动播放」→「启动后自动启动并播放」。
- `version.properties`：`0.7.0`（7）→ `0.8.0`（8）。

### 修复

- 打开内嵌高德时屏幕/窗口比例变化像旋转 90°（尤其重启后首次打开）：虚拟屏创建初竖屏配置窗口期启动高德触发 MuMu 标签页监听拿到竖屏方向；改为锁方向 + 等横屏配置生效再启动。
- 触摸内嵌地图后焦点停在虚拟屏（`FocusedDisplayId` ≠ 0）导致 HOME/翻页/按键失效：改用 `setFocusedTask(leafTaskId)` 优先 + 定时回收。
- 极少数情况下 `ensureAlive()` 在首次建屏时抢先启动高德，绕过横屏等待：增加 pending / 冷却判断。
- 拖动音乐进度条时被桌面横滑拦截滑回首页：音乐控制区/进度条/分隔条/地图区/快捷卡编辑区不再参与横滑。
- 拖动进度条原先不可交互：新增点按/拖动 seek 与乐观更新。
- 重启后不能自动打开默认音乐播放器并播放：`auto_launch_media_app` 默认开启 + 兜底上次播放器 + 播放重试。
- 首页快捷应用卡无法选择/重启不保留：新增编辑态、选择器、清空与拖拽交换、持久化。
- Dock 后台管理图标像分屏图标：重绘为叠放任务卡。
- 全部应用抽屉只显示 12 个（无高德地图）：去掉硬截断并支持滚动。

### 验证

- 40 条单测全部通过；三变体构建成功；`versionCode 8` / `0.8.0` / `0.8.0-system`；`app-system.apk` 平台签名 SHA-256 `c8a2e9bc…192ab8`。
- Android 12 MuMu `emulator-5560`（system 包 uid 1000）：冷启动进入第二页，日志显示横屏配置生效（03:17:29.717）后 180ms 才启动高德（03:17:29.895）；触摸地图后 `FocusedDisplayId: 0`；分隔条拖动 ratio 0.7435→0.7697→拖回→重启保留；进度条拖动中预览 2:55/4:11，松手 `action=seek 位置=175664`，`media_session` 位置同步；自动启动播放器日志 `启动默认播放器 from=com.netease.cloudmusic.iot ok=true` + `action=play`；快捷应用编辑/交换/清空/选择高德/重启保留；全部应用滚动可见高德地图；`logcat -b crash` 无本应用记录。
- Android 9 / 10 AOSP AVD（system 包 0.8.0-system）：首页、新 Dock/编辑按钮、第二页静态占位（新边距/分屏比例）回归通过，`logcat -b crash` 本应用 0 条。
- 证据：`docs/evidence/v0.8.0/`（`00-verify-v080.txt` + 13 张截图/放大图）。

## [0.7.0] - 2026-12-16

修 7 条使用问题 + 权限补齐：底部 Dock 降高到 96 并缩小图标/文字；第二页左卡自建 `VirtualDisplay + TextureView` 镜像内嵌真实高德车机版、右卡同步真实音乐（高德任务被关闭/清空后自动重新拉起）；启动强制默认桌面 + 强制隐藏状态栏；Android 12 最近任务补 `ActivityTaskManager.getTaskSnapshot` 真实缩略图并验证锁定/关闭/清空；空态音乐卡优先重开上次播放器；设置中心「默认设置」页改为默认桌面 + 权限自检；补齐普通与 system Manifest 权限。

### 新增

- `core/HomeGuard.kt`：`component / isDefault / enforce / request`；`enforce` 先 `ActivityThread.getPackageManager()` 再 `ServiceManager.getService("package")` 反射 `IPackageManager.setHomeActivity(ComponentName, userId)`，失败兜底 `PackageManager.replacePreferredActivity`；`request` 走 `RoleManager.ROLE_HOME`（API 29+）/ 默认应用设置 / 系统设置；关键结果写 `E03/Sys` 日志。
- `ui/widget/MapEmbed.kt`：第二页地图卡内嵌高德（镜像路线）。
  - `DisplayManager.createVirtualDisplay(..., FLAG_PUBLIC or FLAG_OWN_CONTENT_ONLY)` 建虚拟屏，输出到 `TextureView`；显式 `ComponentName(amapPkg, "com.autonavi.amapauto.MainMapActivity")` + `ActivityOptions.setLaunchDisplayId` 启动；`WindowManagerGlobal.getWindowManagerService().dontOverrideDisplayInfo(id)`；`moveTaskToDisplay` 350/800/1500/2500/4000ms 迁移兜底。
  - 触摸转发：API 28/29 优先 `InputManager.createInputForwarder(displayId)`；Android 10+ 复制 `MotionEvent` → 反射 `setDisplayId` → `injectInputEvent(copy, 0)`；每次转发后 `restoreLauncherFocus` 用 `ActivityTaskManager.getService().setFocusedTask/setFocusedRootTask` 把焦点抢回主屏桌面。
  - `ensureAlive()`：检测高德任务不存在时重新拉起并重新调度迁移（收起最近任务/切回导航页时调用）；`failed/onFailed` 建屏失败时通知宿主隐藏嵌入、露出 `NavPage` 静态占位；`updateTapExcludeRegion` 沿用 6 参旧路径 / API 32 2 参路径。
- `SystemPolicy.applyStatusBarDisable(context, hide)`：反射 `StatusBarManager.disable(0xC)` 强制隐藏 / 恢复系统状态栏，`lastStatusDisable` 去重，成功写 `E03/Sys`「系统状态栏策略已应用」。
- 设置中心「默认设置」页（`native`）：默认桌面（系统默认桌面状态 / 设为默认桌面 / 系统设置 / 启动时强制开关 `force_default_home`）+ 权限自检（媒体会话读取 + 通知使用权按钮、最近任务控制 + 应用详情、状态栏 / 系统设置写入 + 立即应用、定位 + 去授权、电池优化 + 申请忽略、存储、系统身份：平台签名 / 系统 UID）。
- `Prefs.forceHome`（key `force_default_home`，默认 true）；`MediaBridge.canEnumerate(context)`、`lastPkg`（key `last_media_pkg`，启动读取）；`LauncherView.onResume` 普通包缺 `MEDIA_CONTENT_CONTROL` 时一次性 Toast 引导开启通知使用权（`asked_notification_access`）。
- Manifest：main 新增 `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`；system 新增 `CHANGE_NETWORK_STATE`、`INJECT_EVENTS`、`INTERNAL_SYSTEM_WINDOW`、`STATUS_BAR_SERVICE`、`STATUS_BAR`、`EXPAND_STATUS_BAR`、`SET_APPOP`、`READ_LOGS`、`MANAGE_USB`。

### 变更

- `DockBarView`：高度 108 → 96（`HEIGHT=96f`，`CY=48f`），全部图标 / 文字 / 进度条 / 快捷位坐标与尺寸按比例缩小，命中半径同步收窄；`LauncherView` Dock 位置改为 `addChild(dock, 0, 984, 1920, 96)`，页面滑动带改为 `84..984`。
- `Prefs.hideStatus` 默认值 `false` → `true`（默认隐藏状态栏）；`SystemPolicy.apply` 在 `policy_control` 已一致时也调用 `applyStatusBarDisable`。
- `LauncherView`：`onResume` 中 `prefs.forceHome && !HomeGuard.isDefault(context)` 时 `HomeGuard.enforce(context)`；新增 `mapEmbed` 子视图（68,124,1180,804）由 `showPage` 切可见性；`onInterceptTouchEvent` 对第二页内嵌地图区域不拦截横滑；`closeOverlay` 在导航页收起后调用 `mapEmbed.ensureAlive()`；`openMap()` 按 `com.autonavi.amapautp.yh` → `com.autonavi.amapauto` 顺序。
- `MediaBridge.openPlayer`：候选顺序改为「正在播放的会话 → `lastPkg` → 当前绑定会话 → 当前源 / 默认源 / 全部音乐源」，成功拉起写 `E03/Media`「打开播放器 pkg=…」。
- `RecentTasks.thumbnail`：同时遍历 `android.app.ActivityTaskManager.getService()` 与 `ActivityManager.getService()`，按 `getTaskSnapshot` 参数个数（3 参 `(taskId,true,true)` / 2 参 `(taskId,true)`）反射调用，修复 Android 12 `IActivityManager` 无该方法导致缩略图为空。
- `version.properties`：`0.6.0`（6）→ `0.7.0`（7）。

### 修复

- 音乐卡「未连接播放器 / 暂无播放」：根因是设备上装的是 `debug` 包（无 `MEDIA_CONTENT_CONTROL`，通知使用权为空）；`system` 包安装后权限自动授予，配合权限自检页与普通包通知使用权引导。
- 最近任务在 Android 12 上缩略图不显示（`getTaskSnapshot` 不在 `IActivityManager`）。
- 第二页高德启动落到主屏（launcher intent 走 `UsbFillActivity`）：改用 `MainMapActivity` + `setLaunchDisplayId`；MuMu Android 12 无 `android.app.ActivityView`：改自建虚拟屏 + `TextureView` 镜像；注入触摸把系统 `FocusedDisplayId` 切到虚拟屏：加 `restoreLauncherFocus` 抢回主屏焦点。
- 高德任务被最近任务关闭/清空后第二页停在被杀前最后一帧：`MapEmbed.ensureAlive()` 重新拉起。
- 强制隐藏状态栏只写 `policy_control` 在 MuMu 第三方 App 上不生效：补 `StatusBarManager.disable(0xC)`。

### 验证

- 单测 40 条全部通过；`assembleDebug / assembleRelease / assembleSystem` 全部 BUILD SUCCESSFUL；版本 `0.7.0（7）` / `0.7.0-system`，`app-system.apk` 平台签名 SHA-256 `c8a2e9bc…192ab8`、`sharedUserId="android.uid.system"`。
- Android 12 MuMu `emulator-5560`（`system` 包，uid 1000）：网易云音乐播放/暂停 `state 3⇄2`、日志 `E03/Media`；最近任务 3 张真实缩略图 → 锁定 QQ音乐「已锁定」→ 关闭高德「已关闭「高德地图」」→ 清空保留锁定「已清理 2 个任务」；第二页左卡真实高德（虚拟屏 display 22，可触摸）+ 右卡真实音乐；高德被关闭/清空后回到第二页自动重新拉起（`E03/NavUI: 高德嵌入已启动 display=22`）；默认桌面 `isDefault=true`；状态栏 `policy_control=immersive.status=*` 且 `mDisabled1=0xc`；设置页权限自检全部已授权；`logcat -b crash` 无本应用崩溃。
- Android 9（API 28）与 Android 10（API 29）AOSP AVD（`system` 包 0.7.0-system，uid 1000）：首页、第二页无高德静态占位、权限自检页、最近任务空态回归通过；Android 10 全新安装后默认桌面由 `com.android.launcher3` 强制切换为 `com.e03.launcher`。
- 证据：`docs/evidence/v0.7.0/`（`00-verify-v070.txt` + 01–15 共 15 张截图）。

## [0.6.0] - 2026-12-15

把桌面残留的「假功能」全部换成真实能力：媒体 / 歌词 / Dock 迷你媒体走真实 `MediaSession`（无会话显示空态并可直接打开播放器）、最近任务显示真实任务快照并真正移除任务、胎压与续航接 TPMS / AdaptAPI（未连接实车显示「—」）、新增「车辆信息」与「局域网传输」两页，Dock 两个快捷位绑定真实已安装应用，导航页无导航时如实显示「未在导航」并可一键打开高德。

### 新增

- `core/net/LanServer.kt`：极简 HTTP/1.1 文件服务（`GET /` 浏览器列表页、`GET /f/<name>` 下载、`PUT /u/<name>` 上传），监听 8686，文件落 `Android/data/com.e03.launcher/files/LanTransfer`，含路径穿越防护与错误回显。
- 设置中心「车辆信息」页：车控通道（数据来源 / 车辆连接 / 最近错误 / 重新探测）、行驶数据（续航 / 燃料 / 总里程 / 四轮胎压）、空调（当前状态 / 最近写入）、其它（驾驶模式 / 360 环影），未连接实车时数值统一显示「—」。
- 设置中心「局域网传输」页：服务状态、访问地址 `http://<本机 IPv4>:8686/`、传输目录、最近错误、启动 / 停止 / 刷新按钮、目录内容（最近 10 个 + 体积）。
- `RecentTasks`：`thumbnail(taskId)` 真实任务快照（Android 10+ `HardwareBuffer.createFromGraphicBuffer` + `Bitmap.wrapHardwareBuffer`，Android 9 `Bitmap.createHardwareBitmap`），`canRemove()` 权限自检，`clear()` 返回真实移除条数。
- `Prefs.dockQuickApps` / `setDockQuickSlot()`：Dock 两个快捷位持久化绑定真实应用（去重）。
- `MediaState.hasTrack` / `MediaState.IDLE`、`DeskState.navActive / vehicleReal / driveMode / lastVehicleWrite` 等真实态字段。

### 变更

- 场景页 / 导航页 / Dock 迷你媒体：无 `MediaSession` 时不再播放模拟数据，显示「暂无播放 / 未连接播放器」（点击可打开播放器）；歌词块只在有真实曲目时绘制；胎压卡与续航卡未连接实车时数值显示「—」并标注「未连接车辆」。
- 导航页：无高德导航广播时显示「未在导航」面板 + 「打开高德地图」按钮 + 静态底图，导航中才显示真实指令 / 车道 / 剩余里程。
- 场景页快捷应用卡改用真实应用图标。
- `RecentsPage`：卡片显示真实任务缩略图（居中裁切不变形）、清空 / 关闭任务回显真实结果（「已清理 N 个任务」/ 无权限 / 已锁定），任务读取移到后台线程并带加载态。
- `VehicleBridge`：新增 TPMS 通道（`com.ecarx.xui.adaptapi.tpms.TPMS`，位置映射 1/3/2/4 = 左前/右前/左后/右后，kPa），车辆快照在只有胎压时也返回真实值。
- `MediaBridge`：新增 `currentPackage()`；`openPlayer()` 按「当前源 → 默认源 → 全部源」逐个尝试拉起播放器；控制动作写 `E03/Media` 日志（动作 + 包名 + 来源）。
- `version.properties`：`0.5.0`（5）→ `0.6.0`（6）。

### 验证

- 单测 40 条全部通过（新增 `mediaIdle_hasNoTrackAndDoesNotAdvance`，`deskState_delegatesMediaActionsAndTick` 改为显式构造会话并断言默认 IDLE 无曲目）；`assembleDebug / assembleRelease / assembleSystem` 全部 BUILD SUCCESSFUL；`app-system.apk` 平台签名 SHA-256 `c8a2e9bc…192ab8`。
- Android 10（API 29，`e03_api29` AVD，1920×1080，`system` 包 uid 1000）：最近任务 3 张卡片带真实任务快照，点「清空」后 `dumpsys activity recents` 仅剩桌面，界面「0 个 / 已清理 3 个任务」；媒体卡空态「暂无播放 / 点击打开 / 未连接播放器」。
- Android 9（API 28，`e03_api28` AVD，1920×1080，`system` 包 uid 1000）：首页渲染一致、胎压 / 续航「—」、最近任务 2 张卡片带真实快照、清空「已清理 2 个任务」、设置中心 / 车辆信息 / 局域网传输逐页实测；局域网 `GET /` 200（1596 字节）、`PUT /u/put.txt` 200、`GET /f/put.txt` 回读一致、页面「运行中 · 端口 8686」并列出 `put.txt 11 B`；`logcat -b crash` 无本应用崩溃。
- Android 12（API 32，MuMu，1600×900）debug 包：网易云音乐真实会话下媒体卡显示真实来源 / 封面 / 歌名「江南」/ 歌手「林俊杰」/ 三行真实歌词，Dock 迷你媒体同步；点 Dock 播放键 → `E03/Media: 媒体控制 action=pause 包名=com.netease.cloudmusic.iot 来源=netease`，会话 `state=3 → 2`，再点 → `action=play`、`state=2 → 3`。
- 证据截图：`docs/evidence/v0.6.0/`（01–15 共 20 张，覆盖两套 AVD、真实媒体播放 / 暂停、最近任务缩略图与清空、车辆信息、局域网）。


## [0.5.0] - 2026-12-15

砍掉桌面假 360 页，Dock 360 键直接调原车 360；把上一版已移植但没有入口的壁纸 / 系统能力核心层接到设置中心，新增「壁纸」页与 6 个系统页（原厂设置、系统诊断、重启车机、诊断日志、自动热点、ADB 调试）。「桌面卡片」页按本轮范围保持占位。

### 新增

- 设置中心「壁纸」页：当前生效状态、默认日夜壁纸开关、9 张预设点选、自定义静态日/夜导入与删除、视频壁纸启用开关与日/夜导入与删除、预设轮播开关与 15 秒 / 30 秒 / 1 分钟 / 5 分钟间隔、在线壁纸浮层（拉清单 → 下载 → 校验 → 设为日间 / 夜间）。
- 设置中心 6 个系统页：
  - 原厂设置：`SystemSettingsCatalog` 扫描到的入口双列列表 + 重新扫描 + 系统设置兜底。
  - 系统诊断：系统 / 屏幕 / 平台 / 签名 / 车控通道 + 12 项系统能力 + 重新探测。
  - 重启车机：两步确认（立即重启 → 确认重启车机 / 取消），无权限如实提示失败。
  - 诊断日志：落盘级别、当前占用、导出诊断包 / 导出并分享 / 清空、最近 16 行预览。
  - 自动热点：自动开关、热点状态与 SSID、最近自动执行、手动开启 / 关闭。
  - ADB 调试：8 行状态（身份 / 开发者选项 / USB 调试 / ADB 服务 / 无线端口 / 本机 5555 / 本机 IPv4 / 恢复记录 / 前置检查）、两个自动开关、开启 USB 调试 / 开启无线 ADB / 恢复全部设置 / 开发者选项。
- `SettingsCenter` 构造器新增 `onWallpaperChanged / onPickImage / onPickVideo / onReprobe`；新增 `actionRow`（标签 + 状态 + 操作按钮）与 `buttonRow`（并排按钮）两个控件 helper，以及在线壁纸浮层与 `onlineHits` 命中表。

### 变更

- 删除 `ui/pages/PanoPage.kt`（假 360 页），桌面由 3 页改为 2 页（场景 / 导航）；Dock 360 键改为 `toggleCam360()` → `VehicleBridge.set360()` 调原车 360，无车控时只提示。
- `LauncherView`：设置中心去掉本轮未接入的 `onCardsChanged`；`onWallpaperChanged` 先清 `videoFailedFor` 再应用壁纸（在线下载 / 重新导入同路径视频后可重试）。
- `version.properties`：`0.4.0`（4）→ `0.5.0`（5）。

### 验证

- 单测 39 条全部通过；`assembleDebug / assembleRelease / assembleSystem` 全部 BUILD SUCCESSFUL；版本 `0.5.0（5）`。
- Android 12（API 32）模拟器 debug 包（1600×900，设计缩放 0.833）逐页实测，截图存 `docs/evidence/v0.5.0/`（20 张）：
  - 壁纸：预设点选「极光」生效、在线壁纸拉取 15 项 → 下载 2.6MB → 设为日间静态壁纸 → 桌面背景更新 → 删除自定义回退预设、无视频时启用视频壁纸提示「请先导入视频壁纸」。
  - 系统：原厂设置 17 项入口、系统诊断 12 项能力、重启车机两步确认与取消、诊断日志导出 `Download/E03Launcher/e03-logs-*.zip`、自动热点手动开 / 关、ADB「开启 USB 调试」。
  - 无系统权限的项如实失败并显示原因（热点 `startSoftAp` 隐藏方法不存在 + `startTethering` 空回调；ADB 无 `WRITE_SECURE_SETTINGS`），`logcat -b crash` 为空。
- 未验证：视频壁纸经系统文件选择器导入后的播放（模拟器为第三方桌面镜像，选择器自动化不稳定）。该路径为上一版既有代码，本轮只接按钮，日志确认已拉起系统选择器（`视频壁纸：已拉起系统选择器 strategy=android.intent.action.OPEN_DOCUMENT (video/*)`）。

## [0.4.0] - 2026-12-15

对齐 cardesk 桌面功能（独立重写，不复制源码/资源）：Dock 上一首/下一首、三行真实歌词 + 联网兜底、固定 9 媒体源与 QQ 音乐车机版适配、空调吹风/MAX 与车控编码修正、360 环影策略与设置、双栏设置中心、按键增强/Home 双击/方控仪表、隐藏原车状态栏/Dock。

### 新增

- 媒体：`MediaSources`（9 源/包名映射）、`Lyrics`（LRC 解析/时间轴）、`OnlineLyrics`（网易→QQ→酷狗兜底）、`QqBridge`（广播取歌名/歌词、URI action=20 控制、开门）、`MediaBridge` 支持网易云定向按键、QQ 广播/URI 与来源偏好；`DeskState` 增加歌词时间轴/来源字段。
- 界面：场景页三行歌词（当前句按行时间高亮）、导航页三行歌词、Dock 上一首/播放/下一首与真实封面。
- 空调：`ClimateState` 温度上限 31℃、吹风模式/最大风量；`VehicleBridge` 修正风量/循环编码并增加 `BLOWING/TEMP_DUAL/SEAT_*` 写入；`ClimatePage` 增加 7 个吹风胶囊与最大风量按钮。
- 360：`Camera360.kt`（策略/去重/模拟挡位与雷达/CarSignalManager 挡位读取）、`VehicleBridge.set360/select360View/schedule360View`、设置页 360 环影。
- 设置：`SettingsCenter` 双栏 Canvas 设置（启动与开机、按键增强、方控仪表、媒体源、歌词、360 环影、Dock 与导航栏、默认设置、关于；其余入口占位）；`Prefs` 扩展启动/媒体/按键/系统栏/360/驾驶模式等键。
- 按键/系统：`InputHub`、`HomeKeyRuntime`、`RecentsSuppressor`、`KeyRuntime`/`OemKeyReceiver`、`InstrumentBridge`、`SystemPolicy`；Manifest 增加 OEM 按键接收器，`system` Manifest 增加 `WRITE_SECURE_SETTINGS`/`CHANGE_COMPONENT_ENABLED_STATE`。

### 验证

- 单测 39 条全部通过（新增 Lyrics / Camera360Policy / SystemPolicy / MediaSources；原 30 条保持通过）。
- 三变体 `assembleDebug/Release/System` 成功。
- MuMu `system`（Android 12 / API 32，uid 1000）：Dock 下一首切换网易云歌曲；桌面三行歌词（含联网兜底）；模拟 QQ 广播显示 QQ音乐/测试QQ歌曲/三行歌词；媒体源下拉切换；Home 双击自测打开最近任务；按键自测记录最近按键；隐藏状态栏写入 `immersive.status=*` 并恢复 `null`；360/空调/方控仪表/默认设置/关于页正常；无 crash。
- API 29 / API 28 AVD debug 包回归见 `docs/验收对照.md`。

## [0.3.0] - 2026-12-15

接入真实系统能力：已安装应用搜索/启动、标准媒体会话读取与控制、前台服务与开机自启、高德导航广播、定位+网络天气、ECARX AdaptAPI 车控桥；不复制 cardesk 的画中画 / ActivityView / VirtualDisplay 代码。

### 新增

- `core/InstalledApps.kt`：PackageManager 查询已安装应用、按名称排序、名称/包名搜索、ComponentName 启动。
- `core/media/MediaBridge.kt` + `MediaNotificationListener`：枚举 `MediaSession`，映射真实标题/歌手/封面/进度/播放态，下发 play/pause/next/prev；设置面板提供“媒体授权”入口。
- `core/live/AmapNavBridge.kt`：接收高德 `AUTONAVI_STANDARD_BROADCAST_SEND`，解析 10001/10003/12205 引导帧与 10019 日夜帧，15 秒超时回到模拟导航。
- `core/live/WeatherBridge.kt`：定位 + open-meteo 天气/空气质量 + 逆地理编码；无权限/无网络保留模拟天气。
- `core/live/VehicleBridge.kt`：ECARX AdaptAPI 字符串反射，探测成功后读续航/油量/总里程并下发空调写入；探测失败标注“模拟”，不把模拟值伪装成实车值。
- `BootReceiver`：开机拉起前台服务与桌面；`LauncherBackendService` 从空壳升级为前台保活服务。
- `DeskState` 增加真实数据来源与媒体封面字段；设置面板展示媒体/导航/天气/车辆来源。

### 验证

- `./gradlew :app:testDebugUnitTest --offline`：30 条全部通过。
- `./gradlew :app:assembleDebug :app:assembleRelease :app:assembleSystem --offline`：全部 BUILD SUCCESSFUL。
- MuMu Android 12（system，uid 1000）：真实应用搜索（netease）并启动网易云音乐；`MediaSession` 读取“雪化作泪滴 / Cheeze/Tr...”及真实封面，Dock 播放键使 `PlaybackState` 在 3(播放)/2(暂停) 间切换；最近任务 3 条真实任务、前台服务运行；天气返回“广州市 · 多云 · 空气良”；默认桌面仍为 `com.lynkdesk/.launcher.MainActivity`。
- API 29 AVD（debug）：场景页正常渲染，无 crash；API 28 AVD（debug）：见 `docs/验收对照.md`。

## [0.2.0] - 2026-12-15

按参考图一（LynkDesk 车控桌面）对齐 UI 布局与视觉，参考 `cardesk` 补齐三页桌面、底部通栏 Dock、玻璃卡与背景风景；新增后台管理（最近任务）键与真实最近任务管理；在 MuMu 模拟器（Android 12 / API 32）以平台签名 `system` 包（uid 1000）全量实测通过。

### 新增

- **三页桌面（对齐图一）**
  - `ScenePage` 重做：居中日期、大时钟、歌词双行（当前行按进度逐字青色高亮）、右上天气（19° + 圆环 + 广州市·晴·空气良 + 海拔 800m）；底部五卡改为 快捷应用（4 格）· 音乐（来源/封面/歌名/心形/播放）· 快捷车控（主驾加热/通风/最大风量）· 胎压（`CarTop` 俯视车模 + 四角 kPa）· 续航（386 km + 油量条）。
  - `NavPage`：两卡改`strong=true` 玻璃卡；地图卡内嵌标准指令浮层与三车道提示（最右车道高亮）；媒体卡新增双行歌词进度高亮与 670 控制键布局。
  - 新增 `PanoPage`（页 2）：左 2×2 四路模拟全景（前/后/左/右，中央俯视车模），右车辆状态卡（四轮胎压、纵向车模、6 项统计、燃料剩余行）。
  - `PageDotsView` 改为三页胶囊（激活青色长条 + 圆点，可点击切页）；`LauncherView` 由 2 页改为 3 页循环（`PAGE_SCENE/PAGE_NAV/PAGE_PANO`），手势带 `y∈[84,972]`。
  - `ShellStatusBar` 新布局：齿轮玻璃圆（56,42）、驾驶模式胶囊、右侧自右向左 城市 · PIN · 气温+SUN · WIFI · 电量+BATTERY · 时间；去掉旧「平台胶囊」（平台信息仍在设置面板展示）。
  - `DockBarView` 改为 1920×108 通栏（置于 y=972）：返回 / 主页 / 3×3 圆点应用 / 后台管理 / 360 胶囊 · 迷你媒体（封面/曲名/歌手/进度/播放）· 电源 · 主驾温度组 · 风量 · 副驾温度组 · 前除霜 · 两个快捷位；图标统一白色描边（除霜激活橙色、断电置灰）。
  - `BackgroundView` 重做分层风景：天空竖向渐变 + 右上青绿径向光 + 日月 + 远山/紫山/中景山脊/前景暗丘 + 夜间底部压暗；`Palette` 扩展为 24 字段并新增 `bgTop/bgBottom/glow/dock/scrim/carBody/accentInk/accentLight/accentSoft` 等夜/日双值；`Ui.card` 统一玻璃卡（弱/强两档 + 顶部 sheen + 1.2px 描边）。
  - 新增 `AppIcons`（12 个模拟应用图标，前 4 个特制）、`CarTop`（横/纵俯视车模），`Icons` 扩充至 28 个原创线性图标（含 SEAT_HEAT/SEAT_VENT/SWIRL/PIN/SUN/WIFI/BATTERY/HEART）。
  - `ClimatePage` 玻璃化重做（表盘 accent、座椅胶囊、风量 7 柱、6 胶囊开关、底部说明）；`DrawerPage` 改为 6×2 玻璃面板；`SettingsPanel` 新布局（外观/平台/系统信息两列，版本显示 `v0.2.0-system（2）`）。
- **后台管理（最近任务）**
  - 新增 `core/RecentTasks.kt`：读取真实最近任务（`getRecentTasks` + `RECENT_IGNORE_UNAVAILABLE`）、切回前台（`moveTaskToFront` / 启动 Intent 兜底）、关闭（`IActivityManager.removeTask` 反射 + `ActivityManager.removeTask` 兜底）、清空（跳过锁定与自身）、锁定持久化（`Prefs.recent_locked`）；状态 `READY / NO_PERMISSION / UNSUPPORTED`；纯函数 `dedupe` 过滤自身与重复包。
  - 新增 `ui/pages/RecentsPage.kt`：4 列任务卡（真实图标、应用名、包名、「锁定/已锁定」、「关闭任务」）、标题数量徽标、运行内存条（`MemoryInfo`）、「清空」、空态/无权限/不支持文案；点击卡片切回前台。
  - `DockBarView` 新增 RECENTS 后台管理键（364,52）；`LauncherView` 接入最近任务打开、切回、Toast 失败提示。
  - `AndroidManifest.xml` 新增 `GET_TASKS` / `REAL_GET_TASKS` / `REMOVE_TASKS` / `REORDER_TASKS` 权限。
- **状态数据（对齐图一）**
  - `DeskState`：主副驾默认温度 23.5；曲目改为 同花顺/林倛玉/236000ms（含歌词 prev/mainLine）、星河漫游、城市夜行；`MediaState.favorite` 心形本地开关；`WeatherState` 广州市/19/晴/空气良/海拔 800m；`VehicleState` 续航 386 km / 燃料 34.3 L / 62% / 胎压 [240,240,238,235] / 总里程 12846 / 今日 38.4 km / 52 min / 平均电耗 14.2；`MockData.apps` 12 项换为图一同款名称。
- **测试**
  - 新增 `RecentTasksTest` 3 条（`dedupe` 过滤自身与重复、保留最近一条、截断上限）；总单测 30 条。
- **文档与证据**
  - 全部文档同步到 v0.2.0；v0.1.0 证据 40 个文件用 `git mv` 归档至 `docs/evidence/v0.1.0/`；新增 `docs/evidence/v0.2.0/`（19 张截图 + `00-verify-v020.txt`）；`platform-key/platform.jks`（AOSP testkey）本机生成并被 `.gitignore` 忽略。

### 验证

- `./gradlew :app:testDebugUnitTest --offline`：30 条全部通过（DeskStateTest 16 + PlatformRulesTest 11 + RecentTasksTest 3，failures=0、errors=0）。
- `./gradlew :app:assembleDebug :app:assembleRelease :app:assembleSystem --offline`：全部 BUILD SUCCESSFUL（唯一告警：`RecentTasks.kt` 中 `persistentId` 在 compileSdk 29 标记 deprecated，不影响行为）。
- `aapt2 dump badging` / `dump xmltree` / `apksigner verify`：三包 `com.e03.launcher`、versionCode 2、minSdk 28、targetSdk 29、compileSdk 29、label `E03桌面`、4 项任务权限；debug 证书 SHA-256 `af9ee17c…2fb984d`；release 与 system 为 AOSP testkey 平台证书 SHA-256 `c8a2e9bc…192ab8`，仅 system 含 `sharedUserId`。
- **MuMu 模拟器（Android 12 / API 32，x86_64，127.0.0.1:16384，渲染 1600×900 @240dpi，设计缩放 0.833）**：安装 `system` 包后 `userId=1000`、`sharedUser=android.uid.system`、`REAL_GET_TASKS: granted=true`；实测三页切换、场景五卡、抽屉、空调（SYNC/调温/除霜联动 Dock）、设置（日夜主题、平台识别 E03、平台签名 是、系统 UID 是（1000）、默认桌面 否）、断电置灰、Dock 全部控件、最近任务全流程（6 条真实任务列出 → ES 锁定「已锁定」→ 清空后保留锁定 1 条 → 关闭剩余任务后 0 条空态 → 关闭浮层；运行内存 2.0/5.8 GB）并截图留证。
- **降级验证**：MuMu debug 包（uid 10050）最近任务列出 1 条可见任务、无崩溃；API 29 AVD（`e03_api29`，`emulator-5554`）与 API 28 AVD（`e03_api28`，`emulator-5556`，验证后已关闭）debug 包场景页渲染一致、最近任务显示「0 个 / 暂无最近任务」、无崩溃。
- **默认桌面核对**：验证前后 MuMu `resolve-activity` 均为 `com.lynkdesk/.launcher.MainActivity`（`isDefault=true`），未改动用户默认桌面。

### 修复（v0.2.0 开发与自测过程中）

- 编译错误：`RecentTasks.kt` `Boolean?` 类型不匹配（补 `?: false`）、`ClimatePage.kt` 注释未闭合、`BackgroundView.kt` `LinearGradient` 缺少 stop 数组、`0x990B1017` 整型字面量越界。
- `PageDotsView` 相邻圆点命中区重叠导致点第 3 点误进第 2 页：圆点热区由 ±8 改为 ±6。
- `PanoPage` 右下「右视」标签被中央车模圆遮挡：改为右对齐到 `r.right - 22f`。
- 导航页 / 360 页玻璃卡透出背景月亮形成灰斑：两页主卡改 `strong = true`（`surfaceStrong`）。
- Dock 图标与图一不一致：HOME 改为白色描边、GRID 改为 3×3 圆点。

### 已知限制

- 车辆 / 媒体 / 导航 / 360 画面全部为本地模拟；应用抽屉与快捷应用仅 Toast。
- 最近任务在 Android 10+ 依赖 `REAL_GET_TASKS`（系统签名 / uid 1000）；普通签名优雅降级；Android 12+ 系统对任务可见范围更严格，列表可能少于系统总任务数；MuMu debug 包行为与 AVD 不同（列出 1 条可见任务而非空列表）。
- 后台服务仍为空壳；平台网关优先级仅策略展示。
- 真机系统身份与最近任务完整权限需用 OEM 平台密钥构建 `system` 包后验收（见 `docs/验收对照.md` §6）。

## [0.1.0] - 2026-12-15

领克 03（E03）纯 Kotlin 车机桌面第一版：可安装、可启动、可切换页面、可显示并交互模拟数据；同时兼容 Android 9（API 28）与 Android 10（API 29）。

### 新增

- **工程与构建**
  - 独立 Gradle 工程 `e03-launcher`：Gradle 8.3 wrapper、AGP 8.1.0、Kotlin 1.8.22、JDK 17（`org.gradle.java.home`）。
  - `compileSdk 29` / `minSdk 28` / `targetSdk 29` / Java 8 / `jvmTarget 1.8`，`applicationId = com.e03.launcher`。
  - `debug` / `release` / `system` 三构建：`system` 为 `initWith(release)` + `versionNameSuffix="-system"` + `app/src/system/AndroidManifest.xml`（`sharedUserId="android.uid.system"`）。
  - 平台签名密钥配置：`-PplatformKeyDir` > 环境变量 `PLATFORM_KEY_DIR` > `platform-key/platform.jks`；alias/password 默认 `platform`；缺失时 `release/system` 回落 debug 签名并输出 `[e03]` 告警。密钥路径已加入 `.gitignore`。
  - 版本号单一来源 `version.properties`（`versionCode=1`、`versionName=0.1.0`）。
  - `tools/install_device.sh`：安装 APK、打印版本/sharedUserId、解析默认桌面，`--set-home` 可选设为默认桌面。
- **核心层（`core/`，纯 Kotlin）**
  - `Design`：1920×1080 设计坐标，`scaleFor(w,h)` 等比缩放（下限 0.15）。
  - `Palette` / `Palettes.night` / `Palettes.day` / `Skin`：夜/日双调色板。
  - `DeskState`：`MediaState`（播放/暂停/上一首/下一首/进度推进/播完循环）、`ClimateState`（16–30 步进 0.5、风量 1–7、SYNC 对齐主副驾、断电屏蔽全部操作、主驾加热/通风互斥 0→1→2→3→0、副驾加热独立）、`NavState` / `WeatherState` / `VehicleState`、`MockData`（12 应用、3 曲目）。
  - `PlatformProfile`：`PlatformRules`（dpi + 长边分类、override 0/1/2、网关优先级 E03 `AdaptAPI→ECarX→CarLib→Mock` / 820A `AdaptAPI→CarLib→ECarX→Mock`、`androidName`）+ `Platforms.probe`（真实屏幕参数、平台签名、系统 UID、默认桌面）。
  - `Prefs`：`launcher_prefs`（`night_mode`、`platform_override`）。
- **UI 层（`ui/`，纯 Kotlin 自定义 View / Canvas，零第三方依赖）**
  - `Ui` 绘制辅助 + `Icons` 原创线性图标（HOME/NAV/GRID/FAN/GEAR/PLAY/PAUSE/PREV/NEXT/PLUS/MINUS/CLOSE/MUSIC/TURN_RIGHT/CHECK）。
  - `LauncherView`：背景 + 固定 1920×1080 内容层缩放居中；页面切换（左右滑循环翻页 / 圆点 / Dock）、浮层开合、返回键分层、HOME 回场景、1 秒 ticker、主题与平台刷新。
  - `BackgroundView`、`ShellStatusBar`（时间/日期/天气胶囊/平台胶囊）、`PageDotsView`、`DockBarView`（5 页签 + 媒体三键 + 曲名进度 + 空调温度胶囊）。
  - `ScenePage`：导航摘要卡（含模拟地图/路线/车标/终点）、天气卡、媒体卡、车辆状态卡、快捷应用 4 格、空调卡、今日行程卡。
  - `NavPage` + `MockMap`：大地图 + 转向指令浮层 + 三车道提示、媒体大卡、行程概览 2×2。
  - `DrawerPage`：12 个模拟应用 6×2 宫格，点击仅 Toast。
  - `ClimatePage`：主副驾温度表盘、± 按钮、风量 7 档柱、A/C/AUTO/内循环/SYNC/前除霜/后除霜、座椅加热/通风、断电置灰。
  - `SettingsPanel`：日间/夜间主题、平台覆盖（自动/E03/820A）、系统信息（系统/ABI/屏幕/设计缩放/平台签名/系统 UID/默认桌面/版本/后台服务）。
- **入口与后台**
  - `MainActivity`：沉浸全屏（`IMMERSIVE_STICKY` 等）、`FLAG_KEEP_SCREEN_ON`、`singleTask` 横屏、`configChanges` + `onConfigurationChanged` 动态重采平台、`onNewIntent` 处理 HOME、返回键拦截、首次 `onResume` 启动后台服务。
  - `LauncherBackendService`：空壳 `Service`（`onBind = null`，`START_STICKY`，`exported=false`，`stopWithTask=false`）。
- **测试**
  - JVM 单测 27 条：`DeskStateTest` 16 条 + `PlatformRulesTest` 11 条（JUnit 4.13.2 仅 `testImplementation`）。
- **文档**
  - `README.md`、`CHANGELOG.md`、`docs/README.md`、`docs/配置.md`、`docs/接口文档.md`、`docs/调研案例.md`（60 个项目）、`docs/验收对照.md`、`docs/evidence/`（33 张截图 + 自动化校验/签名/服务/默认桌面 dump）。

### 验证

- `./gradlew :app:testDebugUnitTest --offline`：27 条全部通过（`tests="16"`、`tests="11"`，failures=0、errors=0）。
- `./gradlew :app:assembleDebug :app:assembleRelease :app:assembleSystem --offline`：全部 BUILD SUCCESSFUL，零编译告警。
- `aapt2 dump badging` / `dump xmltree` / `apksigner verify`：三包包名 `com.e03.launcher`、versionCode 1、minSdk 28、targetSdk 29、compileSdk 29；仅 `system` 含 `sharedUserId="android.uid.system"`；无密钥时三包均为 Android Debug 证书；临时平台 JKS（`-PplatformKeyDir`）替换证书验证通过后已删除。
- API 28（Android 9，`e03_api28`，`emulator-5558`）：安装、启动、场景/导航/抽屉/空调/设置 6 块 UI、滑动翻页、媒体切歌暂停、空调全部交互（含 SYNC 修复与断电忽略）、日夜主题、平台覆盖 820A/自动、`wm density 160` 自动识别 820A、默认桌面 + 抽屉/设置/导航三处 HOME、返回键分层、`LauncherBackendService` 运行，全部通过并截图留证。
- API 29（Android 10，`e03_api29`，`emulator-5560`）：同上核心流程实测通过，状态栏显示 `E03 · Android 10` / `820A · Android 10`，设置页显示 `Android 10（API 29）` 与 `默认桌面 是`。

### 修复（第一版开发与自测过程中）

- 空调 SYNC 开启后调温，副驾未对齐主驾（按自身旧值增减）：`toggleSync()` 开启时副驾立即对齐主驾，`adjustTemp()` 在 `sync=true` 时双侧同取主驾基准；补充单测 `climate_syncAlignsPassengerToDriverWhenEnabled`。
- 场景页空调卡「点击打开空调 ›」与「AUTO 关」胶囊重叠：提示移到卡片左下 (1000,916)。
- 场景页天气卡云图标描边杂乱：改为纯填充云 + 半透明太阳叠加。
- `wm density` 变化后平台信息不刷新：`MainActivity` 增加 `onConfigurationChanged` 重新采集平台信息。
- 构建告警 `String.toLowerCase()` 弃用：改用 `lowercase()`；`LauncherView` 属性初始化顺序整理。

### 已知限制

- 全部数据为本地模拟，不发送车辆指令；应用点击仅 Toast，不拉起真实应用。
- `LauncherBackendService` 为空壳，不承载真实后台业务；平台网关优先级仅为策略展示。
- 无平台密钥时 `release/system` 回落 debug 签名（仅限模拟器验证）；真机系统身份、默认桌面与沉浸全屏需用平台密钥构建 `system` 包后按 `docs/验收对照.md` §5 验收。
