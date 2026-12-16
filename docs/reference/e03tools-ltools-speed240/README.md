# E03Tools 1.5.4 / LTools 1.4.6 / 车速事件E03 2.40 · 解析记录

> 本地研究资料；APK 不入库。E03Tools 未加固可直接反编译；LTools 与车速事件E03 为 360 加固（静态仅得壳类），基于 Manifest、资源（`xml/*_preferences.xml`、`arrays.xml`、layout、strings）、assets 与运行观察整理。本轮落地取舍见文末与 `docs/evidence/v0.23.0/00-verify-v0230.txt`。
>
> 反编译产物归档：同目录 `jadx-output.zip`（12,946,506 B，2770 条目）含 `e03tools/`、`ltools/`、`speed240/` 三组 `sources/`、`resources/` 与 `manifest-tree.txt`。

## 1. E03Tools 1.5.4（`com.ecarx.e03tool`）

| 项 | 值 |
|----|----|
| 版本 | 1.5.4（versionCode 26），compileSdk 29 / targetSdk 29 / minSdk 21 |
| 签名 | AOSP 平台测试证书（与公签/本桌面同证书，普通应用身份但获平台签名权限） |
| 关键权限 | `WRITE_SECURE_SETTINGS`、`TETHER_PRIVILEGED`、`MEDIA_CONTENT_CONTROL`、`FOREGROUND_SERVICE_MEDIA_PLAYBACK`、`QUERY_ALL_PACKAGES`、`REQUEST_INSTALL_PACKAGES` 等 |

功能模块（反编译 `com.ecarx.e03tool`）：
- **应用管理 `AppsActivity`**：系统/个人应用列表、内存/存储概况；白名单保护关键应用；卸载前备份 APK 到本地并可「恢复/回滚」（恢复 = 重装备份 APK）；支持安装本地 APK。
- **系统工具 `ToolsActivity`**：动画倍率、DPI、分辨率调节、开机动画替换/还原、priv-app 安装、截屏/录屏等（高风险，本项目不采纳）。
- **开机自启 `BootAppsActivity` + `BootLaunch`**：可勾选任意可启动应用（不受其自身 `BOOT_COMPLETED` 限制），`BOOT_DELAY` 开关与延时；开机后按队列顺序逐个拉起（间隔约 2 秒）、已在前台跳过、同次开机只执行一次；`RootShell` 通过本机 ADB 回环 `127.0.0.1:5555` 执行 `am start` / `monkey`（本项目用 system 身份直接 `startActivity`，无需 RootShell）。
- **方控多媒体键接管 `KeyInjectService`**：动态注册 `BroadcastReceiver`，`priority=1000`，监听 `ECARX_KEY_RMULTIFUNCTION_EVENT`、`ECARX_KEY_RSRC_EVENT`、`ECARX_KEY_CUSTOM_EVENT`、`ECARX_KEY_SEEK_INC`、`ECARX_KEY_SEEK_DEC`、`ECARX_KEY_RNEXT_EVENT`、`ECARX_KEY_RPREVIOUS_EVENT`、`MEDIA_BUTTON`；`codeOf` 优先扫描 extras 中整数 `85/87/88/89/90`，否则按 action 名含 `NEXT`/`PREV`/`MULTIFUNCTION`/`RSRC`/`SEEK_INC`/`SEEK_DEC` 映射，600ms 去抖后用 `Instrumentation.sendKeyDownUpSync` 注入媒体键。
- **仪表盘投屏 `DimApi` + `DimClient` + `NavCastService` + `MediaCastService`**：
  - `DimApi`：反射新 AdaptAPI `com.ecarx.xui.adaptapi.diminteraction.DimInteraction.create(context)` → `getNaviInteraction()/getMediaInteraction()`，代理 `INaviInteraction$INavigationInfo` / `IMediaInteraction$IPlaybackInfo` 推送导航与媒体。
  - `DimClient`：绑定旧服务 `com.ecarx.dim_interaction/.server.DiServer`（`IAdapterDI$Stub.asInterface` → `getINavigationDI/getIMediaDI`），用旧 bean `com.ecarx.dim_interaction.bussiness.bean.Turn` / `Media` 调用 `turnByTurn` / `updateMediaInfo` / `updateCurrentProgress`。
  - `NavCastService`：监听 `AUTONAVI_STANDARD_BROADCAST_SEND/RECV`、`com.autonavi.amapauto.action.NAVI_INFO`、`AUTONAVI_STANDARD_BROADCAST`，`KEY_TYPE=10001`，解析 `ICON`、`NEXT_ROAD_NAME`、`SEG_REMAIN_DIS/TIME`、`ROUTE_REMAIN_DIS/TIME`；ICON<=0 或 12 秒无数据自动结束；地图 ICON/白箭头映射与 `Turn` 字段赋值见该类。
  - `MediaCastService`：1.5 秒轮询 `MediaSessionManager.getActiveSessions(null)` 读取歌名/歌手/专辑/时长/播放状态/进度，优先新接口、回退旧接口；封面写 `/sdcard/Music/mediacenter/images/probe_cover.jpg` 并通过 FileContentProvider 传递。
- **其他**：网盘（百度/夸克/迅雷）、应用市场（服务端应用列表 + 静默安装/升级）、无线 ADB 5555/工程模式/抓日志/局域网互传（HTTPS 8443）、KeepService/KeepJob 守护、热点控制、激活（授权码）。
- 项目采纳情况：方控多媒体键接管（去抖/直连 MediaBridge/保留语音键分流）、开机自启应用列表、仪表盘投屏（导航+媒体，省略封面与旧 FileContentProvider）；不采纳 DPI/分辨率/开机动画/priv-app/网盘/市场/激活等。

## 2. LTools 1.4.6（`com.lyct.tools`，L工具箱）

- 360 加固（`assets/.appkey`、`libjiagu*.so`，壳类 `com.stub.StubApp`）；旧工具类应用（targetSdk 30），后续停更。
- 资源布局可见模块：`setting_panoramic_images`（全景影像：近距离/碰撞预警触发 360、灵敏度、转向联动、雷达/转向灯等）、`setting_keys`/`setting_custom_mode`（自定义按键与模式）、`setting_hot`（热点）、`setting_comfortable_in`（舒适进入）、`setting_boot`（开机自启）、`setting_multimedia` 等。
- 用户实测结论（本轮采纳依据）：仅 **360 增强**（碰撞预警/近距离开 360、转向灯开 360）工作正常；**自定义方控时好时坏**（动态/注入方式不稳定），其余旧功能不采纳。
- 对应本项目：360 页「碰撞预警（雷达）触发 360」与左/右/双闪转向灯独立开关；方控改用静态最高优先级接收 + 直接驱动媒体桥 + 去重，避免注入时序问题。

## 3. 车速事件E03 v2.40（`cn.mtjo.speed.e03`）

- 360 加固；platform 签名；versionCode 50 / targetSdk 33；manifest 申请大量平台权限（REBOOT、WRITE_SECURE_SETTINGS、FORCE_STOP_PACKAGES、INJECT_EVENTS、MASTER_CLEAR、CAMERA 等）。
- 在 MuMu 5560 安装启动时 360 加固壳崩溃（AppCrash），未取得运行界面；以下来自 `resources/res/xml` 偏好文件与 arrays/layout/strings 静态解析。

### 3.1 `avm_preferences.xml`（360 全景）

| 键 | 默认 | 含义 |
|----|------|------|
| `PARK_ASSI_SETTING` | true | 360 总开关 |
| `OPEN_BY_SPEED` / `OPEN_BY_SPEED_NUM` | true / 15 | 减速至阈值触发 360 |
| `OPEN_BY_SPEED_AUTOCLOSE` / `..._NUM` | true / 5s | 车速触发后自动关闭及延时 |
| `OPEN_BY_RADAR` / `OPEN_BY_RADAR_AUTO_CLOSE` / `..._SEC` | true / true / 3 | 雷达触发 + 消失自动关闭 |
| `OPEN_BY_TURN_SIGNAL_LEFT` / `RIGHT` | true / true | 左/右转向灯分别触发 |
| `OPEN_BY_CORNERING_LAMP` / `..._AUTO_CLOSE` / `..._SEC` | true / true / 3 | 双闪触发 + 自动关闭 |
| `OPEN_BY_STEERWHLAG_OPEN` / `CLOSE` / `SENSITIVITY` | true / true / 90 | 方向盘转向触发、回正关闭、灵敏度 |
| `OPEN_BY_GEAR_D` | true | 挂入 D 挡打开 360 |
| `DISABLE_SPEED_RE_ALERT` / `..._MIN` | false / 5 | 限制车速事件重复触发间隔（分钟） |
| `ENABLE_VIEW_SELECT` + `VIEW_SELECT_REVERSE_GEAR/CORNERING_LAMP/RADAR/STEER/DRIVE_GEAR` | false / 8,8,8,8,3 | 无 3D 视图默认视角（0 关闭 1 前视 2 广角前视 3 前视+顶部 4 顶视 5 后视 6 广角后视 7 后视放大 8 后视+顶部 9 两侧） |
| `MEDIA_KEY_VIEW_CHANGE` + `KEY_PLAY_VIEW`/`KEY_PRE_NEXT_VIEWS` | - | 多媒体键控制 360 视角 |

### 3.2 其他偏好文件

- `car_setting_preferences.xml`：设置车型（领克03—白色）、`DOOR_LINKAGE_DISPLAY` 车门联动显示、`AUTO_CLOSE_SS` 禁用自动启停、`AUTO_OPEN_LKA` 自动开启车道保持、`AUTO_IN_OUT_CYCLE` 自动切换内外循环（`AUTO_IN_OUT_CYCLE_INNER/OUTER` 默认 30/5 分钟）、`START_ENGINE_DRIVE_MODE` 启动引擎默认驾驶模式（1 ECO…11 Individual）、PHEV 专属设置。
- `other_setting_preferences.xml`：解除高德安装限制、地图默认程序、高德关联光线感应、开机打开首页、`FIX_PERMISSION` 修复权限（针对 360 车机管家/新系统导致权限异常）、卸载高德、自动切换主题、自动隐藏状态栏应用列表、开机自动打开热点、开机后退出伴听、`OVER_SPEED_ALERT`/`OVER_SPEED_LIMIT`(120)、转向助力级别、自动检测更新、锁车声音、显示系统应用、`ENABLE_START_APP` + `START_APP_DELAYED` + `START_APP`（开机启动指定程序及延时）。
- `music_setting_preferences.xml`：`ENABLE_MUSIC_SETTING` 音乐投放到仪表与随心听桌面插件、`MUSIC_TYPE`、替换随心听默认打开的 app 与适配列表。
- `key_aircon_preferences.xml`：前/后窗除雾联动、双击内外循环键控制高德（搜索/加油站/停车场/回家/公司/快速通风）、AUTO 键联动座椅通风加热。
- `key_media_button_preferences.xml`：多媒体键设置（语音键单击/长按 12 种动作：语音识别、开关全景、临时切换模式、开关自动启停、切换模式列表、忽略 360 事件 5 分钟、电量保持、电池充电、打开指定 APP、熄屏/点亮、高德回家、自动泊车；播放暂停长按/双击；上下曲长按；驾驶模式设置；打开 app 设置）。
- `key_reset_preferences.xml`：RESET 键单击开关 360、双击强制关闭并 5 分钟忽略、三连击关闭并 1 小时忽略。
- `key_windows.xml`：车速 80km/h 关窗、双击内外循环控制车窗/天窗（百分比、天窗）。
- `seat_settings_preferences.xml`：座椅通风/加热预设、开门后移/启动复位/解锁策略/后视镜折叠/倾斜。
- `floating_ball_preferences.xml`：悬浮球服务状态、颜色、透明度。
- `back_light_settings_preferences.xml`：自动亮度（光线感应/白夜固定/范围、360 影像固定亮度）。
- `device_bind_preferences.xml`：淘宝授权绑定。

### 3.3 本项目取舍（v0.23.0）

- **采纳**：360 全套独立开关（挡位独立、雷达/碰撞预警、左/右/双闪分别触发、转向灯消失自动关闭、减速触发+自动关闭、车门联动、超速提醒、模拟输入）；自动切换内外循环；启停持续守护（禁用自动启停）；开机启动指定应用（与 E03Tools 合并为开机启动应用列表）。
- **不采纳**：方向盘转角触发（缺实车角度信号与灵敏度标定）、多媒体键切视角、RESET 键/模式旋钮/长按兼容、车窗/天窗/座椅/后视镜/LKA/转向助力/自动亮度/主题/隐藏状态栏/解除高德限制/修复权限（与本桌面一键申请/环境优化重复）、加速计时、壁纸/开机动画、快马市场/网盘/本地安装 UI。
- 理由：车控类功能需实车 eCarX 信号验证且涉及车窗/座椅/转向等安全面，避免引入不可控 Bug；本轮仅落地经确认的低风险 3 项并全部加独立开关与「实车待验证」标注。

### 3.4 v0.23.1 反馈调整

- **移除挡位联动**：倒档 / R→D / D 挡 / N·P 挡关闭及倒车视角 / R→D 视角 / 模拟挡位价值有限且可能与原车 360 冲突，改由原车自行处理（对应 `camera360_reverse_trigger / rd_trigger / d_trigger / np_close_v2 / reverse_view_v2 / rd_view_v2 / sim_gear` 已移除）。
- **左右转向灯合并**：左/右转向灯共用一个 `camera360_turn_trigger` 开关；双闪仍独立 `camera360_hazard`。旧 `camera360_turnlamp_trigger` 与 `camera360_turn_left/right` 任一开启迁移为 `camera360_turn_trigger=true`。
- **界面不展示参考来源**：设置页标题/说明中的 E03Tools、L工具箱、车速事件、HYWebview 等参考标注已移除，仅保留在文档与代码注释。详见 `docs/evidence/v0.23.1/00-verify-v0231.txt`。
