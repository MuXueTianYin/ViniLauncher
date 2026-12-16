# e03-launcher · 文档索引

领克 03（E03 车机）纯 Kotlin 车机桌面：**自定义 View / Canvas、零第三方运行时依赖、兼容 Android 9（API 28）与 Android 10（API 29）**。

- 工程：`e03-launcher`（`com.e03.launcher`）
- 版本：`0.12.0`（`versionCode 12`）
- 目标平台：E03（Android 9 / API 28 起，兼容 API 29；`compileSdk 29`、`minSdk 28`、`targetSdk 29`，平台签名）；v0.12.0 在 MuMu Android 12（API 32）以 `system` 包（uid 1000）实测（含 `adb reboot`）；Android 9/10 沿用 v0.9.0 AVD 回归记录，本轮新增接口均 ≤ API 28
- 更新：2026-12-16

## 文档清单

| 文档 | 内容 |
|------|------|
| [../README.md](../README.md) | 项目概览、当前状态、功能一览、快速开始（MuMu / AVD）、目录结构、关键配置速查、独立实现与许可声明 |
| [配置.md](./配置.md) | 每一项配置分开写：应用标识/SDK、Gradle/JDK/工具链、平台签名密钥（含 AOSP testkey）、构建类型与命令、平台识别与覆盖、模拟器（MuMu 与 AVD）、Manifest 与权限、依赖策略、版本与发版步骤 |
| [接口文档.md](./接口文档.md) | 分层结构、设计坐标与缩放、调色板、2 页 + Dock + 浮层 + 最近任务 + 设置中心（壁纸 / 系统页 / 车辆信息 / 局域网传输 / 默认设置）的坐标与命中区、手势/按键/HOME 语义、状态模型、HomeGuard / SystemPolicy / MapEmbed / NavPage 可拖动分屏与 seek / DrawerPage 滚动 / RecentTasks（含任务快照转换）接口、平台接口、壁纸与系统能力接口、局域网服务、Prefs、权限与后台服务 |
| [调研案例.md](./调研案例.md) | 先回答「E03 打包配置在哪里」，再列 60 个调研项目（车机 29 + 其他桌面/Flutter 对照 21 + AOSP/原生 Launcher 对照 10）、历轮补充参考（图一 / cardesk / 最近任务 / 平台签名 / v0.5.0 壁纸·热点·ADB / v0.6.0 媒体·任务快照·LAN / v0.7.0 Dock·默认桌面·内嵌高德·状态栏 / v0.8.0 车机 Dock 好评·进度 seek·分屏·快捷卡交互 / v0.9.0 MuMu 标签页通知源码·嘟嘟壁纸导入·macOS Dock·iOS App Library / v0.10.0 iOS·macOS 设置分组·嘟嘟画中画与壁纸规格·GIF·PIP 系统入口）与横向结论、许可声明 |
| [验收对照.md](./验收对照.md) | 需求逐条对照（v0.10.0 四条 + v0.9.0 六条 + 历轮）、自动化检查（47 条单测/三变体/元数据/签名）、v0.10.0 实测（视频/GIF 导入与超限拒绝、分屏任意应用内嵌与占位回退、系统画中画入口、设置 iOS/macOS 风格、音乐来源直接切换）、历轮实测轨迹、API 29 / API 28 AVD 兼容轨迹、车机真机验收清单、已修复问题、已知限制 |
| [../CHANGELOG.md](../CHANGELOG.md) | 版本变更记录（0.10.0 / 0.9.0 / 0.8.0 / 0.7.0 / 0.6.0 / 0.5.0 / 0.4.0 / 0.3.0 / 0.2.0 / 0.1.0） |
| [reference/dudu-e03-1.015017/README.md](./reference/dudu-e03-1.015017/README.md) | 嘟嘟桌面（领克专享 1.015017）APK 反编译参考资料归档：jadx 全量输出 zip、APK 元信息、关键类与壁纸导入规格索引；**仅作本地研究对照，不参与构建**（用户口径：嘟嘟 E03 配置已实测；cardesk 的 car 适配来自 820A 改） |

## 证据目录（`docs/evidence/`）

### v0.10.0（`docs/evidence/v0.10.0/`，本轮，`00-verify-v0100.txt` + 19 张截图）

MuMu Android 12 `emulator-5562`（`system` 包 0.10.0-system，uid 1000，1600×900，设计缩放 0.8333）：

| 文件 | 内容 |
|------|------|
| `00-verify-v0100.txt` | 47 条单测、三变体构建与 SHA-256、包元数据/签名、关键日志与崩溃检查 |
| `01-home.png` | 首页：音乐卡来源行显示「网易云音乐 ⌄」 |
| `02-music-source-picker.png` / `02b-music-source-switched.png` | 音乐卡来源行点击弹出 9 来源选择器；选网易云音乐后切换并拉起播放器（toast） |
| `03-settings-ios-boot.png` | 设置中心 iOS/macOS 分组卡片风格（启动与开机） |
| `04-settings-wallpaper.png` | 壁纸页：自定义静态 / 动态视频 / GIF 动图三大导入模块 |
| `05-gif-import-notice.png` / `06-gif-picker-download.png` / `07-gif-wallpaper-applied.png` | GIF 规格提示（≤5MB/GIF）→ 应用内下载目录（5.1MB 超限与 52.9KB 正常）→ 导入成功并启用动图 |
| `08-video-import-notice.png` / `09-video-wallpaper-applied.png` | 视频壁纸规格提示（≤2560×1440@60 帧 / MP4 / <500MB）→ 导入成功并启用，GIF 自动互斥关闭 |
| `10-split-settings.png` / `11-split-app-picker.png` | 分屏与画中画设置页；选择任意已安装应用选择器 |
| `12-split-amap-embed.png` | 第二页内嵌高德地图实际出画面 |
| `13-split-disabled-settings.png` / `14-split-disabled-placeholder.png` | 关闭分屏设置与「未启用分屏应用」占位 + 选择分屏应用按钮 |
| `15-settings-cards.png` / `16-settings-ambient.png` | 其他设置页（桌面卡片 / 氛围灯）iOS/macOS 风格核对 |
| `17-system-pip-settings.png` | 「打开系统画中画设置」打开系统画中画设置页 |
| `18-split-failed-fallback.png` | debug 包无权限/启动失败时的占位回退（重试 / 选择分屏应用，不黑屏） |

### v0.9.0（`docs/evidence/v0.9.0/`，`00-verify-v090.txt` + `00-verify-reboot-v090.txt` + 23 张截图）

Android 12 MuMu `emulator-5560`（`system` 包 0.9.0-system，uid 1000，1600×900，设计缩放 0.8333）与 Android 9 / 10 AOSP AVD（`system` 包 0.9.0-system，1920×1080）：

| 文件 | 内容 |
|------|------|
| `00-verify-v090.txt` | 42 条单测、三变体构建与 SHA-256、`app-system.apk` 清单（sharedUserId/versionCode 9/requestLegacyExternalStorage）、MuMu 日志与崩溃检查 |
| `01-home-mac-dock.png` | 首页：macOS 风格悬浮圆角 Dock、最左前「分屏」胶囊、放大后的设置/导航图标 |
| `02-home-swipe-wallpaper.png` | 首页左滑两次后切换到「蓝调湖畔」（`横滑切换壁纸 to=1/2`），仍停留首页 |
| `03-nav-first-amap.png` | 首次进入第二页启动内嵌高德（无 MuMu 标签页通知，画面正常横屏） |
| `03b-mumu-window-normal.png` | MuMu 宿主窗口截图：保持 E03 桌面标签与正常比例，不再出现「高德地图」标签 |
| `04-settings-fonts.png` | 设置中心「启动与开机」：字号整体放大后的布局 |
| `05-wallpaper-page.png` | 壁纸设置页：字体放大、底部在线壁纸区域已移除 |
| `06-picker-notice.png` | 静态壁纸选择器规格提示（≤5000×4000、PNG/JPG/JPEG/WEBP/BMP、16:9 建议） |
| `07-picker-files.png` | 应用内目录浏览：文件夹图片数、图片缩略图与文件大小、上一级/滚动 |
| `08-oversize-reject.png` | 选择 6000×4200 图片被拒绝并提示原因 |
| `09-wallpaper-imported.png` | 1920×1080 图片导入成功，返回壁纸页显示「已导入 / 当前生效 自定义静态壁纸」 |
| `10-drawer-ios.png` | 全部应用抽屉 iOS 风格：磨砂面板、大 squircle 图标、隐藏包名、搜索栏、13 个应用 3 行完整显示 |
| `11-tasks.png` | 设置·自动任务：导入示例后的任务行（开关/删除/条件说明） |
| `12-cards.png` | 设置·桌面卡片：透明度/圆角滑杆、颜色胶囊、5 卡尺寸与显示开关 |
| `13-overlays-opacity.png` | 设置·弹窗与浮层：设置与通用弹窗透明度拖到 51% 实时生效 |
| `14-ambient.png` | 设置·氛围灯：开关/模式/固定色/亮度滑杆/彩色预览条与如实降级说明 |
| `15-autostop.png` | 设置·启停控制：开关、状态读取、操作按钮与模拟器不可用提示 |
| `16-api29-home.png` | Android 10 首页回归（0.9.0-system） |
| `17-api28-home.png` | Android 9 首页回归（0.9.0-system） |
| `00-verify-reboot-v090.txt` | 三台模拟器 `adb reboot` 全流程记录：uptime 归零、启动后桌面自启/默认桌面/无崩溃；MuMu 重启后自定义壁纸持久化与首次进入高德无标签页通知 |
| `18-reboot-api29-home.png` | Android 10 重启后自动进入 E03 桌面首页 |
| `19-reboot-api28-home.png` | Android 9 重启后自动进入 E03 桌面首页 |
| `20-reboot-mumu-home.png` | MuMu 重启后首页：自定义壁纸与快捷应用持久化正常 |
| `21-reboot-mumu-first-amap.png` | MuMu 重启后首次进入第二页：内嵌高德正常横屏，无旋转/黑屏 |
| `21b-reboot-mumu-window.png` | 重启后 MuMu 宿主窗口：仅显示 E03桌面 / 网易云音乐等标签，无「高德地图」标签、比例正常 |

### v0.8.0（`docs/evidence/v0.8.0/`，上一轮，`00-verify-v080.txt` + 13 张截图/放大图）

Android 12 MuMu `emulator-5560`（`system` 包 0.8.0-system，uid 1000，1600×900，设计缩放 0.8333）与 Android 9 / 10 AOSP AVD（`system` 包 0.8.0-system，1920×1080）：

| 文件 | 内容 |
|------|------|
| `00-verify-v080.txt` | 构建与 40 条单测、版本/签名、9 条需求逐项实测命令与日志摘录（含旋转修复时间线、seek、自动播放、持久化）、AVD 回归、证据清单 |
| `01-home-quick-apps.png` | 首页：快捷应用卡（高德地图 / 嘟嘟桌面 / QQ音乐 / Lawnchair，已持久化）+ 右上「编辑」+ 新 Dock（叠放任务卡图标、分屏胶囊） |
| `02-quick-edit.png` | 快捷应用编辑态：「完成」高亮 + 提示「拖动图标可交换位置，点格子可更换应用」 |
| `03-quick-picker.png` | 快捷应用选择器（第 1 格）：清空该格 / 关闭 / 13 个应用 / 滚动条 |
| `03b-quick-picker-amap.png` | 选择器滚动到底部显示「高德地图」可选 |
| `04-nav-split-default.png` | 第二页默认分屏（ratio≈0.74）：内嵌高德铺满左卡 + 真实网易云音乐/歌词/进度条 + Dock 分屏高亮 |
| `05-nav-split-dragged.png` | 拖动分隔条后（ratio≈0.773）：地图加宽、音乐卡变窄，虚拟屏同步 resize |
| `06-nav-seek-drag.png` | 进度条拖动中：高亮滑块 + 预览 2:55/4:11（松手 seek 175664ms） |
| `07-drawer-all-apps.png` | 全部应用滚动到底部：高德地图可见（共 13 个） |
| `08-dock-recents-split.png` | Dock 局部放大：新最近任务图标（叠放任务卡）与「分屏」胶囊 |
| `09-api28-home.png` | Android 9 首页（新编辑胶囊 / Dock） |
| `10-api28-nav.png` | Android 9 第二页静态占位（新边距/分屏比例） |
| `11-api29-home.png` | Android 10 首页 |
| `12-api29-nav.png` | Android 10 第二页静态占位 |

### v0.7.0（`docs/evidence/v0.7.0/`，上一轮，`00-verify-v070.txt` + 15 张截图）

Android 12 MuMu `emulator-5560`（`system` 包 0.7.0-system，uid 1000，1600×900，设计缩放 0.8333）与 Android 9 / 10 AOSP AVD（`system` 包 0.7.0-system，1920×1080）：

| 文件 | 内容 |
|------|------|
| `00-verify-v070.txt` | 构建与 40 条单测、版本/签名校验、7 条需求逐项实测命令与日志摘录、AVD 回归记录、截图清单 |
| `01-home-dock.png` | 首页：底部 Dock 高度 96、图标/文字同比缩小后的整体观感 |
| `02-home-media-playing.png` | 首页真实媒体播放：网易云音乐「曾经是情侣 (Live)」/ 梁博 / 三行真实歌词（当前句高亮）/ 真实封面，Dock 迷你媒体同步暂停键 |
| `03-home-media-paused.png` | 点 Dock 暂停后媒体卡与 Dock 同步为播放键（`E03/Media action=pause`，会话 `state 3→2`） |
| `04-recents.png` | 最近任务：网易云 / QQ音乐 / 高德地图 3 张卡片 + 真实任务快照缩略图 + 运行内存条 |
| `05-recents-lock-close.png` | QQ音乐「已锁定」+ 已关闭高德地图（底部回显「已关闭「高德地图」」，剩 2 个） |
| `06-recents-cleared.png` | 点「清空」后锁定项保留：仅剩 QQ音乐「已锁定」，回显「已清理 2 个任务」 |
| `07-nav-embedded-amap.png` | 第二页：左卡内嵌真实高德车机版画面（可触摸），右卡真实网易云音乐/歌词/播放控制 |
| `08-settings-permissions.png` | 设置·默认设置：系统默认桌面「当前是 E03桌面」+ 启动强制开关开 + 权限自检 7 项全已授权 + 系统身份（平台签名 是 · 系统 UID 是 1000） |
| `09-api28-home.png` | Android 9 首页（Dock 96 版） |
| `10-api28-nav.png` | Android 9 第二页：未装高德时保留「未在导航 / 打开高德地图 / 静态底图」占位，不被嵌入层遮挡 |
| `11-api28-perms.png` | Android 9 默认设置 / 权限自检（含存储已授权） |
| `12-api29-home.png` | Android 10 首页 |
| `13-api29-nav.png` | Android 10 第二页静态占位 |
| `14-api29-perms.png` | Android 10 默认设置 / 权限自检（全部已授权） |
| `15-api29-recents.png` | Android 10 最近任务空态「0 个 / 暂无最近任务」 |

### v0.6.0（`docs/evidence/v0.6.0/`，上一轮，12 张截图）

Android 9 / Android 10 AOSP AVD（`system` 包，uid 1000，1920×1080，设计缩放 1.0）与 Android 12 MuMu（`debug` 包，1600×900，设计缩放 0.833）：

| 文件 | 内容 |
|------|------|
| `01-api29-home.png` | Android 10 场景页：媒体卡空态「暂无播放 / 点击打开 / 未连接播放器」、胎压与续航「—」、Dock 迷你媒体同步空态 |
| `02-api29-recents.png` | Android 10 最近任务：Settings / Contacts / Gallery 三张卡片，右上角为真实任务快照缩略图 |
| `03-api29-recents-cleared.png` | 点「清空」后「0 个 / 暂无最近任务 / 已清理 3 个任务」 |
| `04-mumu-home-playing.png` | Android 12 真实媒体：来源「网易云音乐」、真实封面、歌名「江南」、歌手「林俊杰」、三行真实歌词（当前句高亮）、Dock 显示暂停键 |
| `05-mumu-paused.png` | 点 Dock 暂停后媒体卡与 Dock 均变为播放键（会话 `state=3 → 2`） |
| `06-api28-home.png` | Android 9 场景页：真实天气（定位 + 网络）、快捷应用真实图标、胎压 / 续航「—」 |
| `07-api28-open-player.png` | 点击音乐卡空态后拉起 `com.android.music`（真实播放器，不伪造播放状态） |
| `08-api28-recents.png` | Android 9 最近任务：2 张卡片带真实任务快照（走 `Bitmap.createHardwareBitmap` 路径） |
| `09-api28-recents-cleared.png` | Android 9 清空后「已清理 2 个任务」 |
| `10-api28-settings.png` | Android 9 设置中心首页（左栏 5 组导航，含车辆信息 / 局域网传输） |
| `11-api28-carinfo.png` | 车辆信息页：数据来源「模拟」、未连接车辆、最近错误 `ClassNotFoundException`、行驶数据与空调全部「—」 |
| `12-api28-lan.png` | 局域网传输页：服务「运行中 · 端口 8686」、访问地址、传输目录、目录内容 `put.txt 11 B` |

### v0.5.0（`docs/evidence/v0.5.0/`，上一轮，20 张截图）

Android 12（API 32）模拟器 `emulator-5560`（1600×900，设计缩放 0.833）`debug` 包逐页实测：

| 文件 | 内容 |
|------|------|
| `01-scene.png` | 场景页（预设壁纸背景 + 五卡） |
| `02-settings-boot.png` | 设置中心打开（启动与开机页 + 左栏 5 组导航） |
| `03-settings-wallpaper.png` | 壁纸页：当前生效 / 默认日夜壁纸 / 9 张预设 / 自定义静态 / 视频壁纸 / 轮播 / 在线壁纸 |
| `04-settings-wallpaper-aurora.png` | 点选预设「极光」后当前生效文案与选中态变化 |
| `05-settings-wallpaper-online.png` | 在线壁纸浮层：拉到 15 项清单（日间 / 夜间按钮） |
| `06-settings-online-apply.png` | 在线壁纸下载并应用后的提示「已设为日间静态壁纸」 |
| `07-settings-wallpaper-custom.png` | 应用后壁纸页：当前生效「自定义静态壁纸（日间图）」+ 删除按钮 |
| `08-scene-custom-wallpaper.png` | 桌面背景换成在线下载的自定义壁纸 |
| `09-settings-wallpaper-deleted.png` | 删除自定义壁纸后回退预设「极光」 |
| `10-settings-oem.png` | 原厂设置页：17 项入口双列 + 重新扫描 / 系统设置 |
| `11-settings-diagnostics.png` | 系统诊断页：设备与平台 + 12 项系统能力 |
| `12-settings-restart.png` | 重启车机页（未确认态） |
| `13-settings-restart-armed.png` | 重启车机二次确认态（确认重启车机 / 取消） |
| `14-settings-logs.png` | 诊断日志页：级别 / 占用 / 导出按钮 / 最近日志预览 |
| `15-settings-logs-export.png` | 导出诊断包后（`Download/E03Launcher/e03-logs-*.zip`） |
| `16-settings-hotspot.png` | 自动热点页：自动开关 / 状态 / 手动控制 |
| `17-settings-adb.png` | ADB 调试页：8 行状态 + 自动开关 + 操作按钮 |
| `18-settings-adb-action.png` | 「开启 USB 调试」无权限如实失败并显示结果行 |
| `19-settings-hotspot-before.png` | 自动热点页（手动操作前状态） |
| `20-settings-video-switch-empty.png` | 无视频时点「启用视频壁纸」提示「请先导入视频壁纸」 |

### v0.4.0（`docs/evidence/v0.4.0/`，上一轮）

| 文件 | 内容 |
|------|------|
| `00-verify-v040.txt` | 39 条单测 / 三变体构建、MuMu 歌词/下一首/QQ 广播/媒体源/按键/Home/隐藏状态栏/360/空调验证、API 29/28 回归 |
| `01-mumu-scene-lyrics.png` | 桌面三行真实歌词 + Dock 三键（上一首/播放/下一首） |
| `02-mumu-qq-broadcast.png` | 模拟 QQ 音乐广播后的来源/歌名/歌手/歌词 |
| `03-mumu-media-sources.png` | 媒体源设置页（默认源、自动播放、9 个来源状态） |
| `04-mumu-keys.png` | 按键增强页面（启用后单击/双击/长按 + Home 键） |
| `05-mumu-home-recents.png` | Home 双击自测打开最近任务 |
| `06-mumu-p360.png` | 360 环影设置页（模拟挡位 R） |
| `07-mumu-climate.png` | 空调页（吹风模式/最大风量/温环） |
| `08-mumu-cluster.png` | 方控仪表设置页 |
| `09-mumu-about.png` | 关于页（v0.4.0 / 平台 / 数据来源） |
| `10-mumu-native.png` | 默认设置页（默认桌面入口） |
| `11-api29-scene.png` | Android 10（API 29）AVD 场景页 |

### v0.3.0（`docs/evidence/v0.3.0/`，上一轮）

| 文件 | 内容 |
|------|------|
| `00-verify-v030.txt` | 30 条单测 / 三变体构建、MuMu 真实应用启动与媒体会话控制、服务与权限、API 29/28 回归、默认桌面核对 |
| `01-mumu-system-media.png` | MuMu 场景页：真实网易云音乐标题/歌手/封面与天气 |
| `02-mumu-app-search.png` | 真实应用抽屉搜索 `netease` 的过滤结果 |
| `03-mumu-settings-sources.png` | 设置面板：媒体授权、服务状态、媒体/导航/天气/车辆来源 |
| `04-mumu-recents.png` | 后台管理：3 条真实最近任务与运行内存 |
| `05-api29-scene.png` | Android 10（API 29）AVD debug 包场景页 |
| `06-api28-scene.png` | Android 9（API 28）AVD debug 包场景页 |

### v0.2.0（`docs/evidence/v0.2.0/`，上一轮）

| 文件 | 内容 |
|------|------|
| `00-verify-v020.txt` | 单测结果（3 个 testsuite）、三 APK 大小、每包 badging（包名/versionCode/minSdk/targetSdk/版本名/权限）、`sharedUserId`、证书 DN 与 SHA-256、MuMu 平台/分辨率/uid/权限/默认桌面核对、API 29/API 28 AVD 包摘要 |
| `01-mumu-android12-scene.png` | 场景页（图一对齐：日期/大时钟/歌词/天气/五卡/新 Dock） |
| `02-mumu-android12-nav.png` | 导航页（玻璃卡 + 指令浮层 + 三车道 + 媒体大卡） |
| `03-mumu-android12-pano360.png` | 360 页（四路画面 + 中央车模 + 车辆状态卡，「右视」标签已右对齐） |
| `04-mumu-android12-drawer.png` | 应用抽屉（6×2 玻璃面板，12 个模拟应用） |
| `05-mumu-android12-climate.png` | 空调页（玻璃化表盘/风量柱/6 开关/座椅胶囊） |
| `06-mumu-android12-climate-sync.png` | 空调页开启 SYNC，主副驾温度联动为 24.5 |
| `07-mumu-android12-settings.png` | 设置面板（Android 32/API 32、x86_64、1600×900·240dpi、设计缩放 0.833、平台 E03（自动识别）、平台签名 是、系统 UID 是（1000）、默认桌面 否、版本 v0.2.0-system（2）、LauncherBackendService（空壳）） |
| `08-mumu-android12-scene-day.png` | 日间主题场景页 |
| `09-mumu-android12-power-off.png` | 空调断电置灰态 |
| `10-mumu-android12-dock-climate-changes.png` | Dock 调温/除霜/媒体暂停后场景页同步（主驾 24.0 / 副驾 23.0 / 除霜橙 / 暂停） |
| `11-mumu-android12-recents-6tasks.png` | 后台管理：6 条真实最近任务（ES文件浏览器/设置/车机助手/LynkDesk 车控桌面/高德地图/图库），运行内存 2.0/5.8 GB |
| `12-mumu-android12-recents-locked.png` | ES文件浏览器 锁定为「已锁定」 |
| `13-mumu-android12-recents-cleared.png` | 清空后仅保留已锁定的 ES文件浏览器（1 个） |
| `14-mumu-android12-recents-empty.png` | 关闭剩余任务后 0 个「暂无最近任务」空态 |
| `15-mumu-android12-debug-recents-fallback.png` | MuMu 上 debug 包（uid 10050）最近任务列出 1 条可见任务，无异常无崩溃 |
| `16-api29-android10-scene-debug.png` | Android 10（API 29）AVD debug 包场景页 |
| `17-api29-android10-recents-fallback.png` | Android 10 AVD debug 包最近任务「0 个 / 暂无最近任务」 |
| `18-api28-android9-scene-debug.png` | Android 9（API 28）AVD debug 包场景页 |
| `19-api28-android9-recents-fallback.png` | Android 9 AVD debug 包最近任务「0 个 / 暂无最近任务」 |

### v0.1.0（`docs/evidence/v0.1.0/`，上一版归档，40 个文件）

第一版（6 块 UI 最小版）全部证据，文件名与内容保持不变，仅目录归档：

| 文件 | 内容 |
|------|------|
| `00-build-and-signature-check.txt` | 单测结果（DeskStateTest 16 + PlatformRulesTest 11）、三 APK 大小、`aapt2 dump badging`、`sharedUserId`、`apksigner` 证书 DN 与 SHA-256、无密钥回落告警 |
| `01-api28-scene.png` … `22-api28-home-from-nav.png`、`api28-*.txt` | API 28（Android 9，`e03_api28`）第一版 6 块 UI、媒体/空调全交互、主题、平台覆盖、density 160、默认桌面 + HOME、后台服务运行 |
| `23-api29-scene.png` … `33-api29-home-from-settings.png`、`api29-*.txt` | API 29（Android 10，`e03_api29`）第一版核心流程实测 |

## 当前范围（已交付 / 未交付）

已交付：

- **core**（纯 Kotlin 状态与平台规则，可 JVM 单测）：`Design`、`Palette`/`Skin`、`DeskState`/`MediaState`/`ClimateState`/`NavState`/`WeatherState`/`VehicleState`/`MockData`、`Lyrics`/`LrcParser`、`PlatformProfile`、`Prefs`、`RecentTasks`（真实任务快照 + 真实移除）、`HomeGuard`（v0.7.0 强制默认桌面）、`SystemPolicy`（`policy_control` + v0.7.0 `StatusBarManager.disable`）、`Wallpapers`/`CustomWallpaper`/`VideoWallpaper`/`VideoSpec`/`WallpaperCarousel`；Android 侧 `InstalledApps`、`SystemOps`、`SystemSettingsCatalog`、`HotspotController`、`AdbBridge`/`AdbDebug`/`AdbAutoStart`、`core/wallpaperstore/{WallpaperIndex,WallpaperStore}`、`core/log/*`、`core/net/{LanServer,...}`、`core/media/{MediaSources,MediaBridge,QqBridge,OnlineLyrics,InstrumentBridge}`、`core/live/{AmapNavBridge,WeatherBridge,VehicleBridge,Camera360}`、`core/key/{InputHub,HomeKey,KeyRuntime}`
- **ui**（纯 Kotlin 自定义 View / Canvas）：`Ui`、`Icons`（v0.8.0：`RECENTS` 叠放任务卡、`SPLIT` 分屏键）、`AppIcons`、`CarTop`、`BackgroundView`、`MapEmbed`（v0.7.0 第二页内嵌高德镜像，v0.8.0 锁方向/物理像素/横屏后启动/反射缓存）、`WallpaperRenderer`、`VideoFrameLuma`、`ShellStatusBar`、`PageDotsView`、`DockBarView`（v0.7.0 高 96，v0.8.0 去掉两个快捷位、加分屏胶囊）、`ScenePage`（三行真实歌词 / 空态；v0.8.0 快捷应用卡可编辑/拖拽交换）、`NavPage`（未在导航态；v0.8.0 可拖动分屏/响应式音乐卡/进度条 seek）、`MockMap`、`DrawerPage`（v0.8.0 纵向滚动显示全部 + 选择器模式）、`RecentsPage`（真实缩略图）、`ClimatePage`（吹风/MAX）、`LibraryPickerPage`、`SettingsCenter`（双栏多页：壁纸 / 系统页 / 车辆信息 / 局域网传输 / 默认设置+权限自检）、`LauncherView`
- **入口与后台**：`MainActivity`（定位权限、KeyEvent/Home 处理、壁纸/视频导入入口）、`LauncherBackendService`（前台保活 + 方控/360/媒体桥）、`BootReceiver`（可开关开机启动）、`MediaNotificationListener`、`OemKeyReceiver`
- **构建**：`debug` / `release` / `system`（`sharedUserId=android.uid.system`，可配置平台密钥，本机 `platform-key/platform.jks` 为 AOSP testkey）
- **测试**：JVM 单测 40 条（DeskState 17 + PlatformRules 11 + Camera360Policy 4 + RecentTasks 3 + Lyrics 2 + SystemPolicy 2 + MediaSources 1），全部通过
- **模拟器实测**：v0.8.0 在 Android 12 MuMu `emulator-5560`（`system` 包 uid 1000）实测冷启旋转修复 / 内嵌高德性能优化 / 可拖动分屏记忆 / 进度条 seek / 自动播放默认播放器 / 快捷应用编辑·交换·持久化 / Dock 分屏键与新最近任务图标 / 全部应用滚动；Android 10（`e03_api29`）、Android 9（`e03_api28`）AOSP AVD 用 `system` 包 0.8.0-system 回归首页与第二页静态占位；历轮结论见 `v0.7.0` 及更早目录
- **文档与工具**：本目录全部文档 + `tools/install_device.sh`

未交付（v0.8.0 范围外，详见 `验收对照.md` §8）：

- 「桌面卡片」页仍为占位（`CardLayout`/`CardStyle` 核心已移植，UI 未接入）；自动任务、氛围灯、启停控制、云端应用、在线更新、双画中画、弹窗与浮层入口同为占位
- 360 四路画面由原车 AVM/PAC 显示，桌面不再有模拟全景页；车控读取 AdaptAPI 续航/油量/里程与 TPMS 胎压，未连接实车时显示「—」而非模拟值
- 视频壁纸经系统文件选择器导入后的播放未在本轮模拟器验证（选择器自动化不稳定）
- 真实媒体控制需通知使用权或 `MEDIA_CONTENT_CONTROL`；无会话时显示空态并可打开播放器（不再回落模拟媒体）
- 跨进程 IPC、媒体后台播控、车控网关完整属性集；`LauncherBackendService` 只负责前台保活与开机启动
- 真实 OEM 平台密钥；仓库不含密钥，真机安装与系统身份需用户按 `验收对照.md` §6 用平台密钥构建 `system` 包后验收
- 第二页内嵌高德依赖实车已装高德车机版与 `system` 包（虚拟屏 + 触摸注入），真车上的触摸焦点回收、虚拟屏锁方向与高德版本适配需实车验证；MuMu 上虚拟屏拖动出帧实测约 23fps 上限，真车流畅度以实车为准；QQ 车机版进度 seek 取决于其 MediaSession 是否支持 SEEK_TO
