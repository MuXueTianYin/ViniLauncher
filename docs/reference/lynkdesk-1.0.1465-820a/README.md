# LynkDesk 1.0.1465-exp-system（820A 包）反编译备忘

> 本地研究资料；APK 不入库。来源：`LynkDesk-1.0.1465-exp-system-4565.apk`（`com.lynkdesk`，versionCode 4565）。  
> 反编译产物仅在本机 `.tmp/apk-study/lynkdesk-1465-jadx/`（jadx 1.5.1），**未复制任何源码进工程**。

## 1. 包身份

| 项 | 值 |
|---|---|
| 包名 | `com.lynkdesk` |
| versionName / Code | `1.0.1465-exp-system` / `4565` |
| SDK | min 26 / target 29 / compile 29 |
| sharedUserId | `android.uid.system` |
| HOME | `com.lynkdesk.launcher.MainActivity`（HOME + LAUNCHER） |
| 权限规模 | 约 42 项（含 `INJECT_EVENTS` / `INTERNAL_SYSTEM_WINDOW` / `INSTALL_PACKAGES` / `MEDIA_CONTENT_CONTROL` 等） |

## 2. 与「权限」目录 E03 软件的关系

`D:\迅雷下载\车机软件\权限\` 下是 **E03 定制生态**，不是 LynkDesk 同源包：

| 文件 | 包名 | 说明 |
|---|---|---|
| 领克专属pro版本.apk | `com.dudu.autoui` 领克专享 1.015017 | 嘟嘟桌面（本仓已有 `docs/reference/dudu-e03-1.015017`） |
| 君君桌面-…4806.apk | `com.ecarx.qq.tool` | 君君桌面 / 媒体桥（已调研方控 `car_signal`） |
| E03Tools_v1.5.4.apk | `com.ecarx.e03tool` | 应用管理 / 方控 / DIM（已调研） |
| LTools / 车速事件 / HYWebview | — | 已调研，见对应 reference |

**结论**：LynkDesk 是独立桌面产品线（架构与本仓 `e03-launcher` / 本地 `cardesk` 同族）；「权限」目录是 E03 工具链与嘟嘟桌面，不能把 LynkDesk 当 E03 专用包直接装真车指望全功能。

## 3. 平台：双平台一套包，不是「只有 820A」

反编译 `CarPlatform` / `Platforms.detect`：

- 枚举：`E03` / `E820A` / `UNKNOWN`
- 判定与本仓一致：dpi≤160 且长边≥1800 → 820A；dpi 161..260 → E03；Prefs `platform_override` 可强制
- 设置页芯片：「自动识别 / 强制 E03 / 强制 820A」
- **DIM 导航投屏**等能力在代码里写死「仅 820A 启用」；E03 上这些路径会跳过并提示

所以文件名带 820A，但 **APK 内含 E03 分支**；真机 E03 仍建议用本仓 `com.e03.launcher` system 包。

## 4. 车辆状态 / 行程（对照本仓保养功能）

LynkDesk `VehicleStatusDialog` Tab 侧重点不同：

- **车况**：3D/标注车模 + 车门只读 + 四窗/后备箱可控（高风险车控，本仓未采纳）
- **行程账本**：`TripLedgerTab` + `TripLedgerStore` + `FuelEntryDialog`（加油/行程，与本仓同源思路）
- **场景**：`SceneTab` / `ScenePreset` 一键空调等

**全量源码检索无「保养 / ServiceLedger / 机油机滤」等保养账本实现。**  
本仓 v0.26.15 的保养 Tab 是相对 LynkDesk 的增量能力，不是从该 APK 移植。

## 5. 相对本仓的其它可见增量（仅调研，不落地）

| 模块 | 路径线索 | 备注 |
|---|---|---|
| 氛围灯 | `core/ambient/*` | 本仓设置页仍有占位，实车通道未接 |
| 频谱 | `core/audio/Spectrum*` | 媒体可视化 |
| 3D 车模 | `core/car3d/*` | 车况弹层用 |
| 仪表歌词 | `cluster/ClusterLyrics*` | DIM/副屏歌词 |
| 全局 Dock 服务 | `core/dock/GlobalDockService` | 独立 Service 常驻 |
| 车窗/后备箱控制 | `VehicleStatusDialog` + `OemWindowController` | 高风险，本仓铁律不跟 |

## 6. 对本仓的取舍

- **可参考**：平台双判定文案、行程/加油信息架构（本仓已有）、设置平台覆盖芯片。
- **不复制**：车窗/后备箱控制、3D 资源、氛围灯完整链路、任何 LynkDesk 源码/资源。
- **已领先**：保养记录（预设多选 + 里程默认带入）在 LynkDesk 1.0.1465 中未发现。
