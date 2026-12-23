# e03-launcher · 领克 03（E03）纯 Kotlin 车机桌面 v0.26.19

面向 22 款领克 03（E03 车机）的车机 Launcher：**纯 Kotlin 自定义 View / Canvas 渲染**，运行时**零第三方依赖**（仅 Android SDK + Kotlin stdlib），兼容 **Android 9（API 28）** 与 **Android 10（API 29）**。

- 包名 / 应用名：`com.e03.launcher` / `E03桌面`
- 版本：`0.26.19`（`versionCode 49`，单一来源 `version.properties`）
- 更新：2026-12-23
- 工具链：`compileSdk 29` / `minSdk 28` / `targetSdk 29` / `jvmTarget 1.8` / JDK 17 / Gradle 8.3 / AGP 8.1.0 / Kotlin 1.8.22
- 文档索引：[docs/README.md](docs/README.md) · 变更记录：[CHANGELOG.md](CHANGELOG.md)

## v0.26.19 要点

- 氛围灯设置入口下线（E03 无实车通道）；新增设置→U盘文件（浏览/安装 APK/删除）；系统诊断能力异步探测。

## v0.26.18 要点

- 自定义开机场景：温度 0.5°C、风量 1–7 档 −/＋ 步进。

## v0.26.17 要点

- 修复设置→360 环影底部「实车信号」滚不到/裁切；信号说明对齐车速事件·LTools 同源 CarSignalManager。
- 设置→空调联动新增开机空调场景（含自定义预设）；与车辆状态「场景」同源。

## v0.26.16 要点

- 车况「加满估算」剩余油量标签与百分比胶囊不再重叠溢出；行程账本「估算油费 / 本月时长」副文案与大数字拉开间距。
- 仪表盘投屏（DIM）仍在 **设置 → 方控仪表**；对照权限区 APK 后无需另做一套。

## v0.26.15 要点

- **保养记录**：车辆状态新增「保养」Tab；预设项目多选 + 手填；里程默认带入车机总里程；本地保存。
- **车况去重**：浮层去掉胎压小卡（留给首页胎压监测卡）；最近保养 + 座舱空调并排；整面板上移 24 设计像素。
- **续航卡**：脚注改为「车况 · 加油 · 保养 ›」。

[构建记录](docs/evidence/v0.26.15/00-verify-v02615.txt)

## v0.26.14 要点

- **续航卡本段一眼看**：实车活动行程时脚注 `本段 X.X km · 约 ¥N ›`（TripLedger 估算，油价优先最近加油记录）。
- **实车信号**：行程入账附带仪表车速；去掉车辆演示默认值。

## v0.26.13 要点

- **空调 Dock toggle**：吹风键二次点击收回空调浮层。
- **360 实车信号**：仅读 CarSignal（车速/转向/车门/雷达），去掉模拟与 GPS；设置页「实车信号」状态行。
- **局域网**：设置→局域网（传输+调试合并）；`:8686/debug*` 只读（prefs / logs / status）。

[构建与 MuMu 验证记录](docs/evidence/v0.26.13/00-verify-v02613.txt)

## v0.26.12 要点

- **首页去胶囊**：去掉「回家 / 公司」桌面快捷；状态栏下一机动瞥视与语音键动作保留。
- **DIM 媒体封面**：媒体投屏推送专辑封面 Uri（落盘 `probe_cover.jpg` 或复用会话 Uri）。

## v0.26.11 要点

- **状态栏下一机动瞥视**：导航中顶部状态栏显示箭头 + 距离 + 路名（高德 `KEY_TYPE=10001` 引导帧）；无导航时不占位，15 秒无新帧自动收回；点击瞥视进入分屏导航页。
- **一键回家 / 公司**：语音键动作触发高德已保存的家/公司（`10040/10042` + 小部件/ecarx 广播），桌面不另存坐标。
- **按键增强 chips**：方控仪表启用后，单击/双击/长按动作可选「回家」「公司」。

[构建与 MuMu 验证记录](docs/evidence/v0.26.11/00-verify-v02611.txt) · [设计取舍与参考案例](docs/调研案例.md)

## v0.26.10 要点

- **壁纸可视化图库**：自定义壁纸改为与 9 张预设一致的 4 列缩略图网格，支持「＋ 照片 / ＋ 视频 / ＋ 动图」应用内导入、选中描边、类型角标与一键删除；张数不设硬上限，缩略图 480×270 落盘 + 内存 LRU 48 张，全屏大图单槽缓存。
- **壁纸逻辑归一**：`WallpaperLibrary` 作为唯一数据源，`wallpaperLibraryId` 为空时使用预设；旧 6 个自定义/视频/GIF 开关启动时一次性迁移后清空，消除旧优先级矩阵与日夜槽冲突，适配 Android 9/10 私有目录存储。
- **日夜模式 4 种自动同步**：跟随时间（06:00/18:00）/ 跟随高德（导航日夜广播）/ 跟随光感（环境光传感器 + 12/40 lux 回差）/ 跟随车灯（原车 AdaptAPI 日夜信号）；信号暂缺自动降级跟随时间并在状态卡提示。
- **iOS/macOS 风格设置页**：分组卡片、2×2 同步方式选择卡、主题色分组可滚动；修复文件选择器路径与「↑ 上一级」重叠。

[构建与 MuMu 验证记录](docs/evidence/v0.26.10/00-verify-v02610.txt) · [设计取舍与参考案例](docs/调研案例.md)

## v0.26.9 要点

- 主动进入双侧分屏或在分屏卡上选应用时，先复用已内嵌任务。确认是所选应用的独立后台进程或唯一外部任务后，停止应用再在对应虚拟屏启动。可能打断导航、播放或未保存的操作。
- 修复 MuMu 右侧多余标签。保留视频详情页所需的受信显示，按任务通知宿主关闭对应标签。车机不依赖 MuMu 接口。

[构建与 MuMu 验证记录](docs/evidence/v0.26.9/00-verify-v0269.txt)

## v0.26.8 要点

- **分屏音乐卡歌词自动换行**：第二页右侧音乐卡歌词由单行 `Ui.fitText`（末尾省略号截断）改为最多两行自动折行；中文逐字折行，英文优先在空格处按单词断行，不再把长句截成「…」。
- **跨行连续高亮**：歌词逐字蓝色擦除按各行实际宽度之和连续分配，第一行填满后剩余进度继续擦除第二行；主歌词以中心上下展开，上/下句各最多两行并动态避让进度条与控制键。
- 实测网易云音乐《Hong Kong (feat. ...)》：原「And in the morning we turne...」现完整显示两行 `And in the morning we` / `turned to strangers`，无省略号、无重叠；中文歌词单行布局正常。

[本地检查记录](docs/evidence/v0.26.8/00-verify-v0268.txt)

## v0.26.7 要点

- **歌词高亮/进度跟手优化**：歌词刷新由 1 秒轮询提升为播放中 **50ms（约 20fps）本地锚点推进**，只重绘当前页与 Dock、不重复拉取封面元数据；首页与第二页音乐卡歌词逐字高亮连续推进、切行及时。
- **修复时间基准与倍速**：`PlaybackState.lastPositionUpdateTime` 是 `SystemClock.elapsedRealtime()` 时基，旧代码误用 `uptimeMillis()` 会在休眠后导致进度/歌词冻结或滞后；改统一走 `extrapolatePositionMs()` 并乘 `playbackSpeed`。QQ 通道新增广播时间戳补间。
- **会话事件即时响应**：注册 `MediaController.Callback`（播放状态/元数据）与 QQ 广播回调，暂停/播放/切歌/seek 立即刷新歌词进度，不再等 1 秒轮询。
- 实测网易云音乐《演员》《谢谢一辈子》：逐字蓝色高亮连续推进、正确切行；暂停/播放即时切换；CPU 约 3.7%、无崩溃。

[本地检查记录](docs/evidence/v0.26.7/00-verify-v0267.txt)

## v0.26.6 要点

- **底部常驻 Dock 悬浮窗改为最高可交互层级**：修复 `overlayWindowTypes()` 先判断 `Settings.canDrawOverlays` 导致 system 包一直用 `TYPE_APPLICATION_OVERLAY(2038)`(layer 12) 的问题；`INTERNAL_SYSTEM_WINDOW` 授权时优先 `TYPE_SYSTEM_ERROR(2010)`(Android 12 layer 27)，高于所有应用、导航栏(24/25)、状态栏(17)、通知栏(19)、输入法(15)；失败自动回退 2038。
- 实测 MuMu 网易云音乐全屏时 Dock 窗口 `ty=SYSTEM_ERROR`、`mBaseLayer=271000` 位于最上层，点击主页键正常回桌面；普通 debug/release 包仍为 `APPLICATION_OVERLAY`（高于普通应用、低于系统栏）。
- 注意：因高于输入法，软键盘弹出时 Dock 会覆盖键盘底部区域；仅系统内部层（放大/指针/无障碍 28–35）仍在之上。

[本地检查记录](docs/evidence/v0.26.6/00-verify-v0266.txt) · [层级对照与接口](docs/接口文档.md)

## v0.26.5 要点

- **状态栏进一步精简为 48 设计像素**（原 84 → v0.26.4 64 → 48，约 -43%）：齿轮半径 18/图标 22、驾驶模式胶囊高 32/字号 17、页面胶囊 126×28、右侧时间字号 20/图标 22-18，整体明显更紧凑。
- **全量适配**：导航页卡片顶部 48（卡高 928）；抽屉/最近任务/设置中心/应用管理/自启动管理/开机启动应用面板顶 48 并同步上移标题与按钮；首页日期/时钟/歌词/天气整体上移 16 保持留白节奏；设置页顶部高度终于与导航页一致变窄。
- 上一版 64 设计像素只在导航页移动 20px、设置中心面板原本就锚定 64，所以视觉上变化不明显；本次控件尺寸 + 面板位置同步收紧，实测首页/设置/导航/抽屉/最近任务/应用管理均无重叠截断。

[本地检查记录](docs/evidence/v0.26.5/00-verify-v0265.txt) · [任务处理规则](docs/接口文档.md)

## v0.26.4 要点

- 顶部状态栏高度由 84 缩小到 64 设计像素（约 -24%），齿轮、驾驶模式胶囊、页面指示胶囊、右侧天气/时间重新居中；导航页卡片顶部 84→64（卡片高度 892→912，底边不变）、抽屉/最近任务面板上移 20 并对齐状态栏、首页壁纸横滑区顶部 64；设置中心等原 64 起始浮层保持对齐。
- 修复「同一个桌面出现两个 E03桌面标签」：根因是 Android 12 下 HOME+LAUNCHER+singleTask 桌面先以非 HOME 意图（LAUNCHER/显式启动/安装后自动打开）启动时先建标准任务，再按 HOME 又建 home 任务，两个任务各有一个 Activity 实例并在 MuMu 宿主各开一个标签。现将内部拉起统一为 `ACTION_MAIN + CATEGORY_HOME` 的 `homeIntent`，非 HOME 启动自动转入 HOME 任务并移除当前标准任务，HOME 启动/回桌面时清理同包遗留任务（按 `packageName` 过滤，避免共享 uid 1000 误伤）。

[本地检查记录](docs/evidence/v0.26.4/00-verify-v0264.txt) · [任务处理规则](docs/接口文档.md#0-v0264-状态栏高度与桌面单任务归一化)

## v0.26.3 要点

- 切回分屏不再闪「正在加载 / 选择分屏应用」：左右内嵌实例已有首帧时先保留画面，500ms 内新首帧到达就直接显示画面；超过 500ms 才回退加载占位。失败仍立即显示原因。
- 应用名为 viniLauncher。执行 `:app:assembleRelease` 后默认安装 `release/viniLauncher.apk`，与 `system/viniLauncher.apk` 字节相同。普通版为 `release/viniLauncher-普通版.apk`。
- 后续云端更新默认发布 `system` 变体（版本名带 `-system`），不再上传 debug/release。
- 调研依据：Android `ContentLoadingProgressBar` 延迟显示、Apple HIG「Loading / Progress Indicators」、Material 3 与 NN/g 的 200ms/1s 反馈门槛；未复制外部代码或依赖。

[本地检查记录](docs/evidence/v0.26.3/00-verify-v0263.txt) · [分屏处理规则](docs/接口文档.md#32-任务归属与恢复)

## v0.26.2 要点

- 新装使用日间和云蓝 `#3569EC`，琉璃反光和日间选中底色取自 `#D0DCFA`。覆盖安装保留已存的模式与色值。设置 → 日夜模式 → 编辑可输入六位色号，预览后点「应用」。
- 手动进入分屏时，左右优先复用内嵌任务。若所选应用仅有一个归属明确的主屏任务，先移除该任务再在对应虚拟屏启动。**可能打断导航或播放**。请停车后操作。

[本地检查记录](docs/evidence/v0.26.2/00-verify-v0262.txt) · [分屏处理规则](docs/接口文档.md#32-任务归属与恢复)

## v0.26.1 要点

- `assembleRelease` 同时交付普通包与 `release/viniLauncher.apk`。车机副本来自 system，校验 APK 签名、指定证书、共享身份和分屏权限声明。缺平台密钥时 release / system 构建失败。实车仍需匹配固件的 OEM 证书和系统授权。
- 首页点续航进入车况、行程账本和场景，胎压卡只展示数据。首屏可选剩余油量，直接看需加升数和费用。油价、标号沿用最近输入，可带入记录并核对后保存。

[构建与回归记录](docs/evidence/v0.26.1/00-verify-v0261.txt) · 基于 v0.26.0 行程账本和玻璃主题。实车验收待完成。

## v0.25.0 要点

- 常驻 Dock 跟随显示区域调整，保留手动收起。MuMu 独立应用标签按物理屏挂载，系统限制悬浮窗的页面仍遵守系统策略。
- 已选右侧应用可从快捷应用、抽屉和播放器入口打开。回首页断开输出，返回复用任务。网易云车机版避免双开，已有外部单任务时保留占用提示。
- 点击续航卡可估算加满升数和费用。保存油箱容量和油价，油量缺失时可手填升数或百分比。移除示例续航和油量。

[构建与回归记录](docs/evidence/v0.25.0/00-verify-v0250.txt) · OEM 实车验收待完成。

## v0.24.3 要点

1. **修复卸载「已成功却提示失败」**：根因是 Android 12+ 下安装/卸载结果回调 `PendingIntent` 带 `FLAG_IMMUTABLE`，系统无法把 `EXTRA_STATUS` 等结果 extras 写入回调 Intent，读取默认值 `STATUS_FAILURE=1` 误判失败。`AppManager.PendingIntentFlags.resultUpdate()` 在 API 31+ 显式 `FLAG_MUTABLE`（`uninstall` 与 `installApk` 共用），并用 `uninstallSucceeded(status, stillInstalled)` 按「成功或包已不存在」复核；抽屉/应用管理去掉「正在卸载…」中间 Toast，结果 Toast 立即出现。实测 0.24.2 复现 `status=1`，修复后 `status=0 stillInstalled=false ok=true`。
2. **ADB 调试页面向真机联调增强**：
   - 顶部新增「联调连接」卡片：大号显示 `adb connect <车机IP>:5555` + 「复制命令」按钮（剪贴板 + Toast + 日志），状态行提示可连接/未就绪；本机 IPv4 优先取 wlan/eth/热点局域网接口，避免误取蜂窝地址；操作行新增「刷新状态」；
   - `enableWirelessSession()` 写完端口后真正等待 5555 监听，未监听且具备 `MANAGE_USB` 时借 USB 功能位点火再切端口重试，最终未监听如实返回失败（不再假成功）；两个自动开关打开时立即执行完整链路（USB→`enableUsbSession`、无线→`enableWirelessSession`）；「开发者选项」在 AOSP 组件不存在时回落系统标准 Intent；
   - 新增 `AdbDebugTest` 3 条纯逻辑单测（连接命令、USB 点火成功、无权限失败并回滚快照）。
3. **调研文档**：[docs/调研案例.md](docs/调研案例.md) §15 记录 72 例「真机联调 / ADB 增强 / 非 ADB 方案」（ADB 与本地特权桥、镜像与设备农场、日志/崩溃/性能、DevTools/协议抓包、Android 平台能力）+ 按可行性排序的推荐路线（ADB 主路径；后续优先复用 `LanServer` 做局域网 Web 调试台）。
4. **线上发布 0.24.3（28）**：已上传 `e03-launcher-0.24.3-system.apk` 并更新 `muxuetianyin.cn` 版本记录，`/update/check?versionCode=27` 返回 `hasUpdate=true 0.24.3`；实测见 [v0.24.3 记录](docs/evidence/v0.24.3/00-verify-v0243.txt)。

## v0.24.2 要点

1. **全部应用抽屉长按管理菜单（参考 iOS HIG Context Menus / macOS HIG / Nova·Lawnchair 等）**：在「全部应用」长按应用图标 450ms（移动 >12 像素取消；选择器模式不启用）弹出毛玻璃上下文菜单，面板加深蒙层、菜单锚定图标左右侧并按位置上下夹紧：
   - 头部：应用图标 + 应用名 + 版本/包名；操作顺序：应用详情 → 强制停止 → 清除缓存 →（分隔）禁用（冻结）→ 清除数据 →（分隔）**卸载**（红色粗体，放最后符合 HIG）；
   - 核心/当前桌面等受保护应用自动**隐藏**不可用操作（只留 应用详情/清除缓存），不置灰；
   - 禁用（冻结）/ 清除数据 / 卸载 均走 iOS Alert 风格二次确认（取消返回菜单）；卸载前自动备份 APK 到 `Download/E03Backup`；禁用后应用立即从抽屉隐藏并提示「设置 → 应用管理 → 已禁用」恢复；操作后原地刷新抽屉并同步首页快捷卡/右侧分屏；新增 `Icons.Kind.LOCK/TRASH` 图标。
2. **线上发布 0.24.2（27）**：已上传 `e03-launcher-0.24.2-system.apk` 到 `muxuetianyin.cn` 并更新版本表，`/update/check?versionCode=26` 返回 `hasUpdate=true 0.24.2`。
3. **调研文档**：[docs/调研案例.md](docs/调研案例.md) §14 记录 18 项 iOS/macOS/Android 桌面与应用管理参考与取舍；实测见 [v0.24.2 记录](docs/evidence/v0.24.2/00-verify-v0242.txt)。

## v0.24.1 要点（在 v0.24.0 基础上的调整）

0. **云端应用列表替换 + 去来源网站 + 关于页作者/免责声明**：服务端云端应用由 2 个示例替换为 **高德地图 9.5.0.600013**（147.8MB，导航）与 **ES文件浏览器 4.4.3.6**（61.3MB，工具），已更新 `launcher_cloud_seed.sql` 与线上 `muxuetianyin.cn`；云端应用/在线更新页面去掉所有来源网址显示（顶部改为「已上架 N 款应用」、加载/底部说明改为通用文案）；设置→关于页改为可滚动并新增「关于作者」分组：作者 **Suzuriel** + 免责声明（个人爱好开发、功能仅供测试交流使用、免费、风险自负、欢迎反馈与转载请注明）。在线更新版本升至 `0.24.1-system`（26）并已发布为最新。
1. **云端应用 + 在线更新（车机端，v0.24.0）**：新增 `core/cloud/CloudApi` 与 `CloudCenter`，对接后端 `https://muxuetianyin.cn/app-api/launcher` 匿名只读接口（`/app/list`、`/update/check`）；设置→网络与升级的「云端应用」「在线更新」占位页替换为真实页面：
   - **云端应用**：iOS 分组风格货架卡片（应用名/包名/版本/大小/分类/描述），自动识别已安装/可更新/未安装状态；点击安装后 `FileDownload` 下载（弹出进度条 + 已下载/总大小 + 实时速度）→ 校验长度与 SHA-256 → 复用 `AppManager.installApk` 静默安装，失败提示自动删除残包；列表 >6 项时支持上下滚动与惯性滚动。
   - **在线更新**：当前版本卡片 + 检查更新按钮 + 新版本卡片（版本号、标题、大小、发布时间、换行更新日志、强制更新徽标/按钮）+ 下载进度/速度 + 静默安装；进入页面自动检查一次并支持重试；`E03/Update`、`E03/ApkStore` 独立日志域。
2. **按键增强页 UI 优化（图一红框）**：方控多媒体键接管与 Home 键分组的两处「自测」行由灰色 chip 改为与其它设置一致的右侧操作按钮行（单击/长按、单击/双击 + 功能说明文字），修正原按钮溢出分组底部边框/贴边问题，分组高度与行距重新排布。
3. **后端与部署（配套 `suzuriel-base`）**：新增 `biz_launcher_app` / `biz_launcher_version` 表、车机端 `/app-api/launcher/**` 匿名接口与 `/admin-api/launcher/**` 管理端 CRUD（`launcher:app:*` / `launcher:version:*` 权限），已部署到 `42.194.135.81` 并在 `muxuetianyin.cn` 下由 Nginx 反代 `/app-api/`、`/admin-api/`；APK 放站点目录 `https://muxuetianyin.cn/launcher/apk/`。后端模块与部署文档见 `suzuriel-base/backend/muxuetianyin-backend/doc/车机云端服务-模块说明.md`。
4. **验证**：70 条单测（13 类，新增 `CloudApiTest` 5 条）通过、三变体构建通过；MuMu Android 12 `system` 包实测云端应用列表/下载（4.5MB、1.1MB/s、SHA-256 校验）/静默安装成功、在线更新检查最新/发现新版本（强制更新徽标）/下载/静默自更新重启、按键增强页 UI 优化；后端在 `muxuetianyin.cn` 实测车机接口与登录后管理端 CRUD 均通过。v0.24.1 实测云端应用替换为高德地图/ES文件浏览器且无来源网站、关于页作者与免责声明滚动显示正常（[v0.24.1 记录](docs/evidence/v0.24.1/00-verify-v0241.txt)）。详见 [验收对照](docs/验收对照.md)。

## 当前状态

| 项目 | 结果 |
|------|------|
| JVM 单测 | v0.26.11 debug 共 132 条，全部通过 |
| 三变体构建 | system `viniLauncher.apk` 4,572,229 B（0.26.13-system，SHA-256 `1E803C4F…419802`）；debug/release 本轮未重编 |
| 签名 | release 与 system 使用本机 AOSP testkey（与公签同证书），只有 system 声明 `android.uid.system`。实车需匹配的 OEM 平台签名；**分屏内嵌、应用管理、自启动管理、媒体自动授权、环境优化、开机应用列表、静默安装/在线更新/抽屉长按管理/ADB 调试操作必须安装 system 包** |
| MuMu | v0.26.13 `127.0.0.1:16512`（Android 12，1600×900）安装 `0.26.13-system`（versionCode 43）：空调 Dock toggle、局域网调试 `/debug*`、360 实车信号页；详见 [v0.26.13 记录](docs/evidence/v0.26.13/00-verify-v02613.txt)。历史：v0.26.11 导航瞥视；v0.26.10 壁纸图库等 |
| 后端（muxuetianyin.cn） | `e03-backend`（suzuriel-server-app 56789）、`e03-redis`（6380，独立实例）、PostgreSQL 15（库 `muxue_tianyin`）、RabbitMQ 3.12 均为 active；Nginx `/app-api/`、`/admin-api/` 反代已生效，WordPress 站点不受影响；线上最新版本 0.24.3（28），云端应用为高德地图/ES文件浏览器 |
| Android 9/10 | API 28/29 AVD 使用 debug 包验证启动、布局、无高德占位与媒体长文本。实车特权分屏/车控信号/DIM 投屏待验证 |
| 证据 | [验收对照](docs/验收对照.md) 与 [v0.26.13 记录](docs/evidence/v0.26.13/00-verify-v02613.txt)、[v0.26.11 记录](docs/evidence/v0.26.11/00-verify-v02611.txt)、[v0.26.10 记录](docs/evidence/v0.26.10/00-verify-v02610.txt) 等 |

## 功能一览

| 模块 | 说明 |
|------|------|
| 场景页（页 0） | 居中日期/大时钟/三行真实歌词、右上天气；底部卡片支持 4 套固定布局：经典五卡（快捷应用/音乐/座舱舒适/胎压/续航）、右侧竖排（快捷/音乐/车控 400 宽靠右垂直堆叠，歌词区收窄）、双卡大组件（音乐 + 车控各 904 宽左右对半大卡）、隐藏卡片（仅留壁纸+时钟歌词+天气，Dock 保留）。快捷应用支持编辑/拖动交换/清空，持久化 `scene_quick_apps`。首页左右滑切换预设壁纸（动态壁纸生效时禁用），不弹提示 |
| 导航页（页 1） | 左分屏大卡内嵌选定应用（默认自动优先高德），自建 `VirtualDisplay + TextureView`、平台签名触摸注入/焦点回收；支持任务隔离、占位回退、显式重试、输出面重绑、周期体检、高德按需启动和其他应用 10 秒预热。**v0.19.0 右侧恢复可切换内嵌应用（如 B 站）**：默认音乐卡（来源切换、封面、歌词、进度 seek、播放控制；**v0.26.8 歌词最多两行自动换行、英文按词断行、跨行连续高亮**）；音乐卡右上「切换应用」选择右侧应用（排除本桌面/左侧应用，可恢复音乐卡），应用模式保留 72 头栏（图标/名称/「切换」/「音乐」）与加载/失败/占用占位；右侧独立 `MapEmbed(rightPane=true)`，仅第二页启动、离开/切回音乐卡释放并清理自身任务，开机/首页不建屏；左右同包冲突左侧优先；卡片高度 48..976（v0.26.5 紧凑状态栏 48 设计像素）、高德地图 6px 细边框（v0.17.0）；分隔条拖动同步调整左右内嵌视图并持久化 `nav_split_ratio` |
| 顶部状态栏与页面胶囊 | 高度 48 设计像素（v0.26.5 紧凑版，较 84 降 43%）：齿轮（半径 18/图标 22）、驾驶模式胶囊（高 32/字号 17）、**导航中下一机动瞥视**（v0.26.11）、页面胶囊（126×28，可点击切页）、时间/电量/WiFi/气温/城市/定位（字号 17-20、图标 18-22） |
| 底部 Dock | macOS 风格悬浮圆角玻璃底板：三段分组（v0.22.0）：左功能组（分屏胶囊、返回、主页、应用、后台管理、360）、中迷你媒体、右车控组（电源、主/副驾温度、风量、前除霜），分隔线 712/1162；底板右侧外独立圆形收起钮（中心 1880，半径 22）；收起后缩为右下角小胶囊「展开」把手（`HANDLE_RECT 1748..1872×28..84`），桌面内与常驻悬浮窗同步并持久化 `dock_collapsed`；常驻模式在其它应用前台时以悬浮窗显示并隐藏原车底栏；v0.23.0 增加多实例残留悬浮窗清理；v0.26.6 常驻悬浮窗在 system 包优先 `TYPE_SYSTEM_ERROR(2010)`（最高可交互层，覆盖所有应用与系统栏），普通包回退 `TYPE_APPLICATION_OVERLAY` |
| 方控与按键 | 语音键单击/双击/长按 9 种动作（含 360 环影、驾驶模式、忽略 360 5 分钟、启停开关、打开指定应用、**回家/公司**）；v0.23.0 方控多媒体键接管（静态最高优先级 ecarx 媒体广播 + MEDIA_BUTTON、500ms 去重、直连 MediaBridge、保留语音键分流） |
| 最近任务 | 真实任务列表/应用图标/任务快照缩略图、内存条、切回、单条关闭、锁定/清空，无权限时降级 |
| 应用抽屉 | iOS App Library 风格 6 列滚动 + 搜索（单行/不抽取/搜索动作/清除按钮）+ 惯性滚动；**v0.15.0 动态刷新：打开时实时查询 PackageManager，监听包变化广播原地更新已打开的抽屉，无需重启**；复用作快捷应用/分屏应用选择器；高德作为分屏目标时（system 包）点击图标直接进入分屏页，普通包自动全屏打开；**v0.24.2 长按应用图标弹出 iOS/macOS 风格毛玻璃上下文菜单：应用详情 / 强制停止 / 清除缓存 / 禁用（冻结）/ 清除数据 / 卸载（红色末项，卸载前自动备份 APK，危险操作二次确认，受保护应用自动隐藏不可用项）；v0.24.3 卸载结果回调修复（Android 12+ 可变 PendingIntent + 包状态复核，不再误报失败）** |
| 媒体与车控 | `MediaSession` + 网易云/QQ 车机版桥、9 个媒体源、歌词时间轴/联网歌词（**v0.26.7 歌词 50ms 本地推进 + elapsedRealtime/倍速修正 + 会话回调即时同步**）；**v0.22.0 开机自启动状态机**（多触发点 + 10s 轮询重试 + 自动补齐通知使用权）；高德车机广播；定位+网络天气；ECARX AdaptAPI 与 TPMS 真实读取/写入，未连接实车显示「—」并标注来源 |
| 壁纸 | 9 张 `drawable-nodpi` 原创风景（WebP 1672×941，质量 86）+ 夜间罩层；v0.26.10 起自定义壁纸统一为可视化图库（照片/视频/动图，4 列缩略图网格、不限张数、类型角标、删除、选中描边），旧自定义/视频/GIF 开关一次性迁移；预设轮播（15s/30s/1min/5min）；当前生效项单一来源 `wallpaperLibraryId`（空则预设） |
| 设置中心 | 双栏可滚动 Canvas 设置：启动与开机（v0.23.0 开机启动应用开关/延时/选择页）、按键增强（v0.23.0 7 动作 + 方控多媒体键接管；v0.24.0 自测操作按钮行 UI 优化）、方控仪表（v0.23.0 MediaCenter 桥 + DIM 导航/媒体投屏）、自动任务、媒体源、日夜模式（日/夜/自动 + 4 种自动同步：时间/高德/光感/车灯，信号缺失降级时间并提示 + 强调色）、壁纸、桌面卡片（4 布局新缩略图 + 透明度/圆角/颜色）、歌词、分屏与画中画（四行：分屏应用（左）/右侧应用/左侧自动选择/分屏控制）、Dock 与导航栏、弹窗与浮层、应用（应用管理 + 自启动管理，含统计概览；v0.23.0 应用管理安装/恢复备份/卸载前备份）、局域网传输、**云端应用（v0.24.0 货架列表/下载进度/静默安装；v0.24.1 高德地图/ES文件浏览器、去掉来源网址）、在线更新（v0.24.0 检查/更新日志/下载/静默安装；v0.24.1 去掉来源网址）**、氛围灯、360 环影（独立开关 + 模拟输入；v0.23.1 移除挡位联动、合并左右转向灯、去掉界面参考来源标注）、启停控制（v0.23.0 持续守护）、空调联动（v0.23.0 自动内外循环）、车辆信息、自动热点、**ADB 调试（v0.24.3 联调连接卡片 `adb connect IP:5555` 一键复制 / 刷新状态 / 局域网 IP 优先 / 无线 USB 点火兜底与失败提示 / 自动开关完整链路）**、原厂设置、默认设置（权限自检清单 + 一键申请；媒体授权自动开启）、环境优化（权限检测 + 360 车机卫士/官方 OTA 禁用恢复）、系统诊断、重启车机（重启/关机多路径 + 尝试记录）、诊断日志（v0.19.0 排版优化）、关于（v0.24.1 可滚动，新增作者 Suzuriel 与免责声明） |
| 默认桌面与后台 | `HomeGuard` 启动强制默认 HOME（可关）；`SystemPolicy` 隐藏状态栏/导航栏；`LauncherBackendService` 前台保活；`BootReceiver` 开机自启；诊断日志落盘与导出；**v0.26.4 桌面单任务归一化：内部拉起统一使用 `homeIntent`（MAIN+HOME），非 HOME 启动自动转入 HOME 任务并结束标准任务，清理同包重复任务与 MuMu 重复标签** |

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
- 执行 `:app:assembleRelease` 后，车机请选 `app/build/outputs/apk/release/viniLauncher.apk`。缺少平台密钥时仅可构建 debug。
- **debug 与 system 权限差异（v0.15.0 重点）**：Android Studio/IDE 直接运行的是 `debug/viniLauncher.apk`（debug 证书、普通应用 uid，例如 10043），没有 `INTERNAL_SYSTEM_WINDOW` / `INJECT_EVENTS` 等平台签名级权限，分屏内嵌、悬浮 Dock、系统策略等会受限；分屏页会提示「缺少分屏权限，请检查 system 版与车机平台证书」并支持全屏打开高德。MuMu 请安装 `system/viniLauncher.apk`（uid 1000；本机 `platform-key/platform.jks` 匹配 MuMu 平台证书）；真车 E03 用 OEM 平台密钥 `-PplatformKeyDir` / `PLATFORM_KEY_DIR` 构建 `:app:assembleSystem`，安装后用 `dumpsys package com.e03.launcher | grep userId` 确认是 1000。
- 本机 MuMu Android 12（按 `adb devices` 结果选择序列号） `adb -s 127.0.0.1:16512 install -r app/build/outputs/apk/system/viniLauncher.apk`，启动 `am start -W -n com.e03.launcher/.MainActivity`。MuMu 平台证书为 AOSP testkey；Android 9/10 兼容用 `e03_api28`/`e03_api29` Google Play x86 镜像 AVD（见 [docs/配置.md](docs/配置.md)）。
- **覆盖升级（勿卸载）**：模拟器/车机已装 `system` 包时，日常更新只打 `.\gradlew.bat :app:assembleSystem --offline`，再 `adb -s <序列号> install -r app\build\outputs\apk\system\viniLauncher.apk` 即可直接覆盖（同平台签名、同 `sharedUserId=android.uid.system`，桌面正在运行也不影响，设置与壁纸数据保留）。`debug/viniLauncher.apk`（debug 证书、无 sharedUserId）和 `release/viniLauncher-普通版.apk`（无 sharedUserId）与已装 `system/viniLauncher.apk` 签名/共享用户不一致，覆盖会失败并提示卸载重装——不要混装（请按文件名和目录区分）。确实需要换签名/变体时才卸载：`adb -s <序列号> uninstall com.e03.launcher`（系统自动回到模拟器自带桌面）→ 再安装新包 → `adb -s <序列号> shell am start -W -n com.e03.launcher/.MainActivity`（默认桌面丢失时执行 `adb shell cmd package set-home-activity com.e03.launcher/.MainActivity`）。
- 安装辅助：`tools/install_device.sh [--serial <adb序列号>] [--set-home] [apk路径]`（默认安装 `viniLauncher.apk`，`--set-home` 顺带设为默认桌面）。

## 目录结构

```
e03-launcher/
├─ app/src/main/kotlin/com/e03/launcher/
│  ├─ MainActivity.kt / LauncherApp.kt / BootReceiver.kt / service/LauncherBackendService.kt
│  ├─ core/  Design, Palette/Skin, DeskState, Prefs, CardLayout, CardStyle, Wallpapers,
│  │         CustomWallpaper/VideoWallpaper/GifWallpaper/VideoSpec/VideoProbe/WallpaperCarousel,
│  │         SplitScreen(+SplitLaunchPolicy), PlatformRules/PlatformProfile, RecentTasks,
│  │         HomeGuard, SystemPolicy, SystemOps, HotspotController, AdbBridge/AdbAutoStart,
│  │         AppManager（应用管理/自启动管理/安装备份恢复）, BootApps（开机启动应用列表）,
│  │         cloud/（CloudApi：云端应用/在线更新接口解析；CloudCenter：状态/下载/静默安装）,
│  │         log/（Logx/LogTags/...）, media/, live/（含 VehicleAuto/InstrumentCast/Camera360）,
│  │         key/, net/（FileDownload/Digest/LanServer）
│  ├─ ui/    Ui, Icons, AppIcons, CarTop, LauncherView
│  │  ├─ widget/  BackgroundView, MapEmbed, WallpaperRenderer, VideoFrameLuma
│  │  ├─ shell/   ShellStatusBar, PageDotsView, DockBarView
│  │  └─ pages/   ScenePage, NavPage, SettingsCenter, DrawerPage, RecentsPage, ClimatePage,
│  │               MusicSourcePickerPage, WallpaperPickerPage, AppManagerPage, AutoStartPage, BootAppsPage
│  └─ res/  values（strings/colors/styles）, drawable（ic_launcher）, drawable-nodpi（9 张 preset_wallpaper_*.webp）
├─ app/src/system/AndroidManifest.xml（sharedUserId=android.uid.system + 平台权限）
├─ app/src/test/java/com/e03/launcher/core/（17 个测试类 93 条）
├─ docs/（索引、配置、接口、调研、验收、evidence/v0.1.0..v0.26.8、reference 解析资料与 jadx-output.zip）
└─ version.properties / CHANGELOG.md / tools/install_device.sh
```

## 关键配置速查

| 配置 | 值 |
|------|----|
| applicationId / namespace | `com.e03.launcher` |
| compileSdk / minSdk / targetSdk | 29 / 28 / 29 |
| Java / Kotlin | Java 8 / `jvmTarget 1.8` |
| 版本 | `version.properties`：`versionCode=41`、`versionName=0.26.11` |
| 云端服务 | `CloudApi.BASE_URL = https://muxuetianyin.cn`；`GET /app-api/launcher/app/list`、`GET /app-api/launcher/update/check?versionCode=&platform=e03&channel=stable`；APK 站点目录 `/launcher/apk/` |
| Dock 状态 | `dock_collapsed`（默认 false，展开；true=缩为右下角小胶囊把手，桌面内与常驻悬浮窗共用） |
| 360 独立开关键 | `camera360_radar_open`（默认 false）/ `radar_auto_close` / `radar_close_sec(3)`、`camera360_speed_trigger` / `speed_kmh(15)` / `speed_auto_close` / `speed_close_sec(5)`、`camera360_turn_trigger`（转向灯左/右合并）/ `hazard` / `turn_auto_close` / `turn_close_sec(3)`、`camera360_door_trigger`、`camera360_over_speed_kmh(0)` / `over_speed_repeat_min(5)`、`camera360_sim_*`（雷达/车速/转向灯/车门）；旧 `camera360_enabled_v2`、`camera360_turn_left/right`、`camera360_turnlamp_trigger` 仅用于迁移；挡位联动键已移除 |
| v0.23 模块键 | `media_key_takeover`(true)、`voice_open_app_pkg`、`boot_apps_enabled` / `boot_apps_delay_sec(10)` / `boot_apps_list` / `boot_apps_last_boot_at`、`dim_nav_cast` / `dim_media_cast`、`auto_recirc_enabled` / `auto_recirc_inner_min(30)` / `auto_recirc_outer_min(5)` |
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
| [docs/调研案例.md](docs/调研案例.md) | E03 打包配置结论、60 个开源案例速览、历轮参考与取舍、v0.24.2 长按菜单 18 例、v0.24.3 真机联调（ADB 增强 + 非 ADB 方案 72 例）、许可声明 |
| [docs/reference/appmanager-1.9.0-gongqian/README.md](docs/reference/appmanager-1.9.0-gongqian/README.md) | 应用管家 1.9.0 公签版解析（证书/权限/重启列表/自启动/媒体授权） |
| [docs/reference/hywebview-3.7/README.md](docs/reference/hywebview-3.7/README.md) | HYWebview 3.7 解析（环境检测 check.html、悬浮菜单 menu.html、组件/权限/取舍） |
| [docs/reference/speed-event-1.5/README.md](docs/reference/speed-event-1.5/README.md) | 车速事件 v1.5 解析（Dashboard、设置键表、无障碍说明、360 联动取舍） |
| [docs/reference/e03tools-ltools-speed240/README.md](docs/reference/e03tools-ltools-speed240/README.md) | E03Tools 1.5.4 / LTools 1.4.6 / 车速事件E03 2.40 解析（方控接管、开机自启、DIM 投屏、360 全偏好与本轮取舍）；同目录 `jadx-output.zip` 为三 APK 反编译产物归档 |
| [docs/验收对照.md](docs/验收对照.md) | v0.24.3 卸载误报修复与 ADB 真机联调增强，以及 v0.24.2/v0.24.1/v0.24.0 验收、自动化与模拟器实测、已知限制、真机验收清单 |
| [CHANGELOG.md](CHANGELOG.md) | 版本变更记录（v0.24.3 → v0.1.0） |

## 独立实现与参考声明

- 本工程全部 UI 与逻辑为独立编写的纯 Kotlin Canvas / 自定义 View 实现，**未复制** cardesk、uni-launcher 等参考项目的源码、图片或字体资源；调研仅作为交互与架构参考。
- `D:\code\android\cardesk`（PolyForm Noncommercial，署名为其作者）借鉴平台判定口径（dpi + 长边）、1920×1080 设计缩放与 `system` 变体思路；`D:\code\android\uni-launcher`（要求署名 **UNI桌面 (UNI Launcher) — https://github.com/flzyup/uni-launcher**）仅参考页面结构与「后台独立于 UI」方向，未引入 Flutter 或任何依赖。
- `platform-key/platform.jks` 若存在为 **AOSP 公开 testkey**，仅用于 MuMu/AOSP 模拟器验证，真机请用 OEM 平台密钥替换；密钥文件不入库。

## 已知限制

- **导航状态**。主动进入分屏或点「重启到分屏」可能中断导航或播放。任务归属不明或有多个外部任务时保留原任务并提示。自动任务、预热、普通重载与周期检查不移除主屏任务。
- **模拟器标签页**。MuMu 会为获得焦点的任务创建独立标签；右侧内嵌实例额外通过 `nemuinit` 通知宿主关闭本屏任务标签（真机无该服务自动跳过），左侧保持原逻辑。B 站等需要页内跳转的应用请放在右侧（竖屏、trusted 虚拟屏）；左侧分屏应用保持自动高德，把 B 站设为左侧应用会在横屏容器内反复被系统结束（v0.18 既有行为）。
- **多屏权限**。嵌入依赖系统权限，部分应用仅支持主屏。任务不在虚拟屏或无法确认安全启动时，提示重试或更换应用。
- **车控/媒体真实数据**：依赖实车 ECARX AdaptAPI / TPMS / 高德广播 / MediaSession；模拟器未连接时显示「—」或空态，不伪造数据。
- **应用管理与自启动管理**：修改其它应用/系统组件依赖 system 变体（平台签名 + uid 1000）；普通 debug/release 包可查看列表，操作失败会 toast 提示且不崩溃。`release` 为平台公签普通应用（同公签证书、无 `sharedUserId`，身份≈公签版），`system` 为平台公签 + `android.uid.system`（uid 1000，最高权限，已授予 294 项权限）。不包含隐藏/伪卸载/权限逐项/组件管理，自启动管理仅管理 `BOOT_COMPLETED` 开机广播接收器；未使用 ecarx/flyme 车厂专有权限与 Shizuku。
- **媒体授权自动开启**：优先走系统隐藏接口 `INotificationManager.setNotificationListenerAccessGranted`（system uid 直接放行），回退 `cmd notification allow_listener` 与 `enabled_notification_listeners` 安全设置；全部失败时打开系统通知使用权页由用户手动开启。Android 12 实测通过，旧版本 2 参数方法已由反射适配。
- **重启 / 关机**：Android 12 MuMu 的 `ShutdownThread` 只接受 `TriggeredByNemu` 作为 reason，且对非法 reason 的 binder 调用可能不返回；实现中对 PowerManager 调用设 1.2 秒超时并自动回退系统命令（`svc power`、`reboot`、`su`）。实车 Android 9/10 使用 `PowerManager.reboot("userrequested")` 即可；页面不提供 recovery/bootloader 等高风险项。
- **车速联动与 360 独立开关**：车速事件的车速/转向灯/雷达/车门真实信号 ID 需实车验证；当前车速回退 GPS 速度，转向灯/雷达/车门用模拟输入验证策略；超速提醒为 Toast 提示。360 自动关闭只关闭对应触发源打开的 360，不影响手动/Dock 打开的 360。v0.23.1 起挡位联动（倒档/R→D/D 挡/N·P）不接管，由原车自行处理；左/右转向灯合并为一个触发开关，双闪单独开关。
- **DIM 仪表投屏**：按 E03Tools 反射新 AdaptAPI `DimInteraction` + 旧 `DiServer` 双接口移植；模拟器无 DIM 服务仅验证不可用降级不崩溃；v0.26.12 起媒体投屏含专辑封面 Uri（落盘 `probe_cover.jpg`）；开启媒体投屏会自动关闭原车 MediaCenter 桥接。
- **低风险车控 3 项**：自动内外循环（依赖空调电源信号与内外循环写入）、启停持续守护（依赖启停读取/写入）、车门联动显示（依赖车门信号）均需实车 eCarX 句柄验证，模拟器不做写入、不伪造状态。
- **第三方工具共存**：若 E03Tools / L工具箱 / 车速事件仍安装，请关闭其同名功能（方控接管、360 触发、开机自启等）避免广播/车控竞争；本桌面内部已做方控媒体键与语音键分流、DIM 与 MediaCenter 互斥、360 触发源归属与开机应用跳过默认音乐源。车速事件 2.40 其余车控（车窗/天窗/座椅/后视镜/转向助力/LKA/主题亮度等）与加速计时/壁纸/应用市场/系统工具（DPI/分辨率/开机动画/priv-app）本轮未采纳。
- **主题 Wallpaper 夜间罩层**：预设与自定义壁纸夜间统一叠 40% 黑 + 顶部渐深，不再为每张预设单独维护夜间配色。
- **云端应用与在线更新**：依赖后端服务 `https://muxuetianyin.cn/app-api/launcher` 与站点 `/launcher/apk/` 文件；车机需联网访问该域名，无网络/接口异常时页面提示失败并可重试（不崩溃）。下载校验长度与 SHA-256 失败自动删除残包；安装走 PackageInstaller，普通 debug/release 包无 `INSTALL_PACKAGES` 会回退系统确认或失败提示，需 `system` 包静默安装。云端应用图标暂用首字彩色块（接口已预留 `iconUrl`）；管理端 CRUD 已提供 `/admin-api/launcher/app/**` 与 `/admin-api/launcher/version/**`（需管理员登录与对应权限），暂无独立管理后台页面，可先用接口/SQL 上架。在线更新为整包覆盖安装（静默安装成功会重启桌面进程）。
- **全部应用长按管理**：仅在普通「全部应用」抽屉启用（选择器/快捷应用/分屏应用选择模式不启用）；操作其它应用需 system 包（普通 debug/release 包会提示失败）。核心/当前桌面等 `AppManager.isProtected` 应用隐藏卸载/禁用/清数据/强制停止。禁用（冻结）后应用从桌面与抽屉隐藏，需在「设置 → 应用管理 → 已禁用」中恢复。卸载会自动先备份 APK 到 `Download/E03Backup`（Android 10+ 写入 Downloads），系统应用卸载仅移除当前用户更新并保留系统分区原始包。v0.24.3 修复 Android 12+ 结果回调丢 extras 导致「已卸载却提示失败」的问题。
- **ADB 调试**：依赖 system 包（平台签名 + uid 1000）与 `WRITE_SECURE_SETTINGS`/`CHANGE_COMPONENT_ENABLED_STATE`/`MANAGE_USB`；真车 Android 9/10 无线 ADB 依赖可写 `service.adb.tcp.port` 与 USB 功能位点火（已在开启链路内置兜底与真实失败提示），实车仍需验证；ADB 开启期间同网段任何设备都能连接，联调结束请点「恢复全部设置」；部分模拟器（MuMu）显示的 10.0.2.15 为 NAT 地址，电脑直连需端口转发或改用真车局域网 IP。
- **其它**：Android 12+ 最近任务可见范围受系统限制；Android 9 全局单 resumed，内嵌应用唤醒走虚拟屏栈焦点（不抢主屏）；视频/GIF 壁纸导入沿用应用内文件选择器与规格限制，v0.26.10 起统一入 `WallpaperLibrary` 私有目录（视频在 `getExternalFilesDir`）。
