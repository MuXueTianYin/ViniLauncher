# 车速事件 v1.5（sign）· 解析记录

> 本地研究资料；APK 不入库。该 APK 同样使用 360 加固（`com.stub.StubApp` + `libjiagu*.so`），以下结论来自 Manifest、资源（`strings.xml`、`setting_preferences.xml`、`arrays.xml`、layout）、eCarX 元数据与 MuMu 5560 运行界面（uiautomator 抓取）。

## 1. 基本信息

| 项 | 值 |
|----|----|
| 包名 / 应用名 | `cn.mtjo.speed` / 车速事件 |
| 版本 | `v1.5`（versionCode 73） |
| SDK | minSdk 18 / targetSdk 32 / compileSdk 32 |
| 签名 | `CN=mtjo, OU=mtjo, O=mt, L=gd, ST=gz, C=cn`，SHA-256 `a56b8221aa2a0303db59f29be73dc4bd46f0b483e2edd6db60d396cee8372cc2` |
| 加固/统计 | 360 加固；腾讯 Bugly（升级/统计，`BUGLY_APPID=7fcef02ca2`） |
| 车型接入 | `eCarX_OpenAPI_AppId` / `eCarX_OpenAPI_AppKey`（ecarx OpenAPI） |
| 权限 | `REQUEST_INSTALL_PACKAGES`、`WRITE_EXTERNAL_STORAGE`、`SYSTEM_ALERT_WINDOW`、`ACCESS_FINE/COARSE_LOCATION`、`RECEIVE_BOOT_COMPLETED`、`READ_PHONE_STATE`、`INTERNET`、`ACCESS_NETWORK_STATE`、`ACCESS_WIFI_STATE`、`READ_LOGS`、`READ_EXTERNAL_STORAGE`、自定义 `ecarx.systemui.plugin.permission.CUSTOM_ICON` |

## 2. 组件

- `ui.LauncherActivity`：MAIN / LAUNCHER + `android.intent.action.SYSTEMUI_WIDGET`。
- `ui.MainActivity`：主界面（底部 Dashboard / setting / help 三个入口）。
- `ui.BindDeviceActivity`：激活信息绑定页。
- `service.PositionService`、`service.SpeedService`：定位/车速/事件后台服务。
- `service.KeyEventService`：`AccessibilityService`（`canRequestFilterKeyEvents`、`flagRequestFilterKeyEvents`、`canRetrieveWindowContent`）。
- `receiver.BootReceiver`：`BOOT_COMPLETED`、`LOCKED_BOOT_COMPLETED`、`MEDIA_*`、`MEDIA_BUTTON`、`AUDIO_BECOMING_NOISY`（开机自启）。
- `BuglyFileProvider`、`TinkerResultService`、`BetaActivity` 等 Bugly 组件。

## 3. Dashboard 主界面（实测）

- 双速度表：左表 `GPS速度(左)`（同时显示 m/s 与 km/h），右表 `仪表盘速度(右)`（读取原车仪表信号，模拟器为空）。
- 文本区：纬度、经度、距离、GPS速度、仪表盘信号速度。
- 加速计时：`0-100KM/H直线加速`、`0-400米直线加速`（`gps_times` / `dash_times` / `end_speed_title`）。
- 底部入口：`Dashboard` / `setting` / `help`（用户须知与免责条款、授权说明）。
- 激活信息：淘宝用户名、淘宝订单号、激活状态、体验到期时间（`软件体验中，体验过期时间：...`）。

## 4. 设置项（`res/xml/setting_preferences.xml` 完整键表）

| 键 | 默认 | 标题/说明 |
|----|------|-----------|
| `PARK_ASSI_SETTING` | true | 360全景影像设置（总开关） |
| `OPEN_BY_SPEED` | true | 车速触发开关（车速触发360全景影像） |
| `OPEN_BY_SPEED_NUM` | 15 | 触发360全景影像速度（「减速至指定速度触发」，15 Km/h） |
| `OPEN_BY_RADAR` | true | 雷达触发360（通过雷达触发） |
| `OPEN_BY_RADAR_AUTO_CLOSE` | true | 雷达信号消失自动关闭360 |
| `OPEN_BY_RADAR_AUTO_CLOSE_SEC` | 3 | 雷达信号消失自动关闭全景影像延时（秒） |
| `OPEN_BY_CORNERING_LAMP` | true | 通过转向灯触发 360 |
| `OPEN_BY_CORNERING_LAMP_AUTO_CLOSE` | true | 转向信号消失自动关闭 360 |
| `OPEN_BY_CORNERING_LAMP_AUTO_CLOSE_SEC` | 3 | 转向灯信号消失自动关闭延时（秒） |
| `OVER_SPEED_ALERT` | false | 超速警告开关 |
| `OVER_SPEED_LIMIT` | 120 | 超速设置（当加速至 120Km/h 触发超速提示） |
| `DISABLE_SPEED_RE_ALERT` | false | 限制车速事件重复触发 |
| `DISABLE_SPEED_RE_ALERT_MIN` | 5 | 重复提醒间隔（分钟） |
| `DOOR_LINKAGE_DISPLAY` | true | 车门联动显示 |
| `ENABLE_VIEW_SELECT` | false | 无3D视图车机强制定义默认视图 |
| `VIEW_SELECT_REVERSE_GEAR` | 7 | 倒档默认视图（7 = 后视+顶部） |
| `VIEW_SELECT_DRIVE_GEAR` | 2 | 其他默认视图（2 = 前视+顶部） |
| `KEY_EVENT` | false | 按键设置 |
| `KEY_ECARX_6_KEY_EVENT_PRESS` | false | 语音键打开360 |
| `KEY_ECARX_6_KEY_EVENT_LONG_PRESS` | false | 长按语音键打开语音（disabled） |

视角枚举（`arrays.xml` `view_entries/view_values`）：0 前视、1 广角前视、2 前视+顶部、3 顶视、4 后视、5 广角后视、6 后视放大、7 后视+顶部、8 两侧。

## 5. 无障碍服务说明（`accessibility_service_description`）

- 按键监听权限：1）语音键打开全景影像；2）全景打开时按「播放/暂停」键截图保存。
- 屏幕变化监听权限：1）雷达触发 360 全景：雷达触发时屏幕右侧弹出提示则触发 360 全景；2）全屏截图。

## 6. 对本项目的取舍（v0.22.0）

**已落地（360 环影联动增强）**：在现有 `Camera360Policy` / `Camera360Link` 与设置「360 环影」页（改为可滚动）新增：
- 车速触发：开关 + 触发速度（10/15/20/30 km/h，默认 15），满足「上一秒 > 阈值 且当前处于 1..阈值」时打开 360（默认视角取「D 挡视角」配置，若为「无」则仅打开）。
- 转向灯触发：开关；模拟转向灯 `关/左/右`，边沿（off→left/right）且 360 未打开时触发。
- 雷达消失自动关闭：开关 + 延时 1/3/5 秒；雷达信号消失后延时 `VehicleBridge.set360(false)`，重新出现则取消。
- 超速提醒：阈值 关闭/100/120/140 km/h + 重复提醒间隔 1/3/5/10 分钟；持续超速按间隔提醒（Toast + 日志），速度回落重新计数。
- 调试模拟输入：模拟挡位、模拟转向灯、模拟车速（关/10/30/60/120 km/h，选「关」时回退 GPS 速度）、模拟雷达触发；实车车速/转向灯信号待真机验证。
- 已有视角设置（按键/倒车/R→D/D 挡视角）即对应其「默认视图」能力；未新增独立默认视图配置项。

**未落地**：
- 0-100 km/h / 0-400m 加速计时 Dashboard（属测速娱乐功能，不在本轮“完善系统配置”范围）。
- 无障碍服务（语音键打开 360 已可由现有按键增强「语音键单击=360环影」映射实现；全屏截图/雷达弹窗识别需要无障碍权限，未引入）。
- 淘宝授权/激活、Bugly 更新、车门联动显示（无车门信号验证）。

## 7. 与 HYWebview 的关系

两者均申请 `eCarX_OpenAPI_AppId/AppKey`，面向领克 E03 车机的第三方增强：HY 偏向全局悬浮菜单/车控快捷入口与运行环境整治，车速事件偏向 360 全景联动与超速提醒。本桌面 `system` 包已具备车控 AdaptAPI（`VehicleBridge`）与 360 控制（`FUNC_360` / `FUNC_360_VIEW`），因此优先吸收车速事件中与本项目已有能力重合的 360 联动策略，并对环境检测类能力按 HY 思路落地为「环境优化」页。
