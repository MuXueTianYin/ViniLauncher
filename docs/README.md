# e03-launcher · 文档索引

领克 03（E03）纯 Kotlin 车机桌面：自定义 View / Canvas、零第三方运行时依赖、兼容 Android 9（API 28）与 Android 10（API 29）。

- 版本：`0.26.15`（`versionCode 45`）
- 目标平台：E03（`compileSdk 29` / `minSdk 28` / `targetSdk 29`，platform 签名）；MuMu Android 12（API 32，1600×900@240dpi）`system` 包实测
- 更新：2026-12-22

## 文档清单

| 文档 | 内容 |
|------|------|
| [../README.md](../README.md) | 项目概览、v0.26.10 要点、当前状态、功能一览、快速开始、目录结构与已知限制 |
| [配置.md](./配置.md) | SDK/工具链、签名密钥、三变体（公签证书 / uid 1000）、云端服务配置 §4.1、平台识别、Prefs 键表、MuMu/AVD、Manifest 权限（含 `INSTALL_PACKAGES`）、资源与发版清单 |
| [接口文档.md](./接口文档.md) | 分层结构、页面与交互、v0.26.10 壁纸图库/日夜四同步源/设置页 iOS·macOS 风格、v0.26.8 分屏音乐卡歌词换行与跨行高亮、v0.26.7 歌词高精度同步、v0.26.5 紧凑状态栏（48）与全量适配、v0.26.4 桌面单任务归一化、v0.26.3 分屏加载占位与打包、v0.24.3 卸载回调修复与 ADB 真机联调、CloudApi/CloudCenter、MapEmbed/SplitLaunchPolicy、CardLayout、权限自检、AppManager/应用管理/自启动管理、Dock、媒体、SystemOps、360 独立开关、方控媒体键、开机启动应用、DIM 投屏、VehicleAuto、Wallpapers、Prefs、日志规范、单测（103 条/20 类） |
| [调研案例.md](./调研案例.md) | E03 打包配置结论、60 个开源案例速览、v0.24.0 云端应用商店/在线更新 56 例、v0.24.2 抽屉长按菜单 18 例、v0.24.3 真机联调 72 例、**v0.26.4 重复任务/标签与状态栏紧凑化调研**、许可声明 |
| [验收对照.md](./验收对照.md) | **v0.26.10 壁纸图库/日夜同步验收**、历史版本结果、自动化检查、MuMu 实测、已知限制、真机验收清单 |
| [../CHANGELOG.md](../CHANGELOG.md) | 版本变更记录（v0.26.10 → v0.1.0） |
| [reference/dudu-e03-1.015017/README.md](./reference/dudu-e03-1.015017/README.md) | 嘟嘟桌面（领克专享 1.015017）APK 反编译参考资料归档；仅本地研究，不参与构建 |
| [reference/appmanager-1.9.0-gongqian/README.md](./reference/appmanager-1.9.0-gongqian/README.md) | 应用管家 1.9.0 公签版解析：公签证书/101 项权限、应用/自启动/媒体授权、重启命令列表与本项目取舍 |
| [reference/hywebview-3.7/README.md](./reference/hywebview-3.7/README.md) | HYWebview 3.7 解析：360 加固、环境检测 check.html（含 360 车机卫士/官方 OTA 包名）、悬浮菜单 18 项、组件与取舍 |
| [reference/speed-event-1.5/README.md](./reference/speed-event-1.5/README.md) | 车速事件 v1.5 解析：Dashboard 双表/加速计时、setting_preferences 全键表、无障碍说明、360 联动落地对照 |
| [reference/e03tools-ltools-speed240/README.md](./reference/e03tools-ltools-speed240/README.md) | E03Tools 1.5.4 / LTools 1.4.6 / 车速事件E03 2.40 解析：应用管理/开机自启/方控接管/仪表投屏实现、LTools 360 增强、车速事件 avm 与车控偏好全键表及本轮取舍；同目录 `jadx-output.zip` 为反编译产物归档（sources/resources/manifest-tree） |
| [reference/lynkdesk-1.0.1465-820a/README.md](./reference/lynkdesk-1.0.1465-820a/README.md) | LynkDesk 1.0.1465-exp-system（com.lynkdesk）反编译备忘：双平台 E03/820A、车况弹层无保养账本、与「权限」目录 E03 工具链关系 |

## 阅读路径

- **快速了解/上手**：根 [README](../README.md) → [验收对照.md](./验收对照.md) §0
- **部署与换机构建**：[配置.md](./配置.md) §1–§4、§6
- **改分屏/卡片/壁纸代码**：[接口文档.md](./接口文档.md) §3–§5 + 对应源码与单测
- **排查实车问题**：[接口文档.md](./接口文档.md) §7 日志规范 + `docs/evidence/v0.23.1/00-verify-v0231.txt`（360 移除挡位联动/转向灯合并/设置页无参考来源标注/反编译归档）、`docs/evidence/v0.23.0/00-verify-v0230.txt`（360 全套独立开关/方控媒体键接管/开机启动应用/DIM 投屏/应用备份恢复/低风险车控）、`docs/evidence/v0.22.0/00-verify-v0220.txt`（Dock 重排/重启关机/音乐自启/环境优化/360 车速联动）、`docs/evidence/v0.21.0/00-verify-v0210.txt`（公签研究/应用管理/自启动/媒体自动授权/Dock 收起）、`docs/evidence/v0.20.0/00-verify-v0200.txt`（权限自检与一键申请）与 `docs/evidence/v0.19.0/00-verify-v0190.txt`（右侧分屏隔离/卡片新布局/日志 UI）

## 证据目录（`docs/evidence/`）

### v0.26.15（保养记录 / 车况去重胎压 / 弹层上移）

续航卡进入车辆状态：新增保养 Tab；胎压仅首页卡；面板上移 24dp。

### v0.26.13（`docs/evidence/v0.26.13/`，`00-verify-v02613.txt` + 8 张截图）

空调 Dock 二次收回、360 实车信号（无模拟）、局域网调试页与 HTTP `/debug*`；MuMu 安装 0.26.13-system，curl status/prefs 通过；实车 CarSignal 待验。

### v0.26.10（`docs/evidence/v0.26.10/`，`00-verify-v02610.txt` + 6 张截图）

| 文件 | 内容 |
|------|------|
| `00-verify-v02610.txt` | 壁纸图库/日夜同步/选择器与设置页重排、103 条单测（20 类）、三变体 SHA-256 与验签、MuMu 安装 system 包实测与 logcat |
| `01-wallpaper-gallery.png` | 壁纸页：预设 9 张 + 自定义 4 列缩略图网格（动图/视频角标、删除、选中描边）+ 三段导入胶囊 + 轮播 |
| `02-picker-header.png` | 文件选择器：路径截断 + 分隔线 + 右上「↑ 上一级」无重叠 |
| `03-daynight-sync.png` | 日夜模式：外观主题/2×2 同步方式卡片/当前外观状态卡/主题色 |
| `04-daynight-light-fallback.png` | 选择「跟随光感」后的降级提示 |
| `05-wallpaper-preset.png` | 切回预设壁纸选中态（图库取消选中） |
| `06-wallpaper-delete.png` | 删除导入项后的网格与 toast |

### v0.26.9

[分屏标签、后台重启与视频详情验证](./evidence/v0.26.9/00-verify-v0269.txt)

### v0.26.8（`docs/evidence/v0.26.8/`，`00-verify-v0268.txt` + 3 张截图）

| 文件 | 内容 |
|------|------|
| `00-verify-v0268.txt` | 分屏音乐卡歌词截断问题、`wrapLines` bold 测宽/英文按空格断词、主歌词与上下句各最多 2 行动态避让、跨行连续擦除、93 条单测与构建 SHA-256、MuMu 实测与限制 |
| `01-nav-lyric-wrap.png` | 第二页音乐卡：`And in the morning we` / `turned to strangers` 两行完整显示无省略号 |
| `02-nav-lyric-wrap-zoom.png` | 歌词局部放大：第一行全蓝、第二行 `turn` 蓝 + `ed to strangers` 黑，跨行高亮连续 |
| `03-nav-lyric-normal.png` | 另一句中文歌词：单行布局与上下句/进度条正常无回归 |

### v0.26.7（`docs/evidence/v0.26.7/`，`00-verify-v0267.txt` + 3 张截图）

| 文件 | 内容 |
|------|------|
| `00-verify-v0267.txt` | 歌词滞后 5 项根因、elapsedRealtime/倍速/QQ 补间/会话回调/50ms 本地推进实现、93 条单测与构建 SHA-256、MuMu 实测与 CPU |
| `01-home-lyric-wipe-a.png` | 首页歌词高亮帧 A：当前句「要面对最狠毒的嘲讽和羞辱」蓝字约 4 字 |
| `02-home-lyric-wipe-b.png` | 约 1 秒后帧 B：切到下一句「人生像一场无本的戏」蓝字约 3 字，逐字推进/切行正常 |
| `03-nav-lyric-wipe.png` | 第二页音乐卡歌词局部蓝色高亮正常 |

### v0.26.6（`docs/evidence/v0.26.6/`，`00-verify-v0266.txt` + 1 张截图）

| 文件 | 内容 |
|------|------|
| `00-verify-v0266.txt` | 常驻 Dock 层级问题（原 type=2038）、修复为 TYPE_SYSTEM_ERROR(2010)、Android 12 层级对照表、MuMu 窗口层/触摸实测、92 条单测/三变体构建与 SHA-256 |
| `01-dock-above-app.png` | 网易云音乐全屏页面上底部 Dock 悬浮窗位于最上层 |

### v0.26.5（`docs/evidence/v0.26.5/`，`00-verify-v0265.txt` + 6 张截图）

| 文件 | 内容 |
|------|------|
| `00-verify-v0265.txt` | 状态栏 64→48 与控件收窄、全部面板/页面适配清单、92 条单测/三变体构建与 SHA-256、MuMu 实机验证与任务状态 |
| `01-home-statusbar-48.png` | 首页：48 高紧凑状态栏 + 首页主视觉上移 16 |
| `02-settings-statusbar-48.png` | 设置中心：面板顶 48、标题与关闭按钮对齐 |
| `03-nav-statusbar-48.png` | 导航页：卡片顶 48（高 928）、地图与音乐卡正常 |
| `04-drawer-statusbar-48.png` | 应用抽屉：面板 48..952，头部/网格上移 |
| `05-recents-statusbar-48.png` | 最近任务：面板 48..932 |
| `06-appmanager-statusbar-48.png` | 应用管理：面板顶 48，头部/筛选/列表正常 |

### v0.26.4（`docs/evidence/v0.26.4/`，`00-verify-v0264.txt` + 5 张截图）

| 文件 | 内容 |
|------|------|
| `00-verify-v0264.txt` | 状态栏 84→64 与适配范围、重复任务/标签根因与修复、MuMu 单任务日志、92 条单测/三变体构建与 SHA-256 |
| `01-home-statusbar-64.png` | 首页：64 高状态栏与页面居中效果 |
| `02-nav-card-64.png` | 导航页：卡片顶部 64、卡片高度 912、地图正常内嵌 |
| `03-drawer-64.png` | 应用抽屉：面板对齐 64 状态栏、标题/网格上移 |
| `04-recents-64.png` | 最近任务面板 64..932、居中内容无重叠 |
| `05-settings-64.png` | 设置中心面板与 64 状态栏对齐 |

### v0.26.2

[日间云蓝与手动分屏检查记录](./evidence/v0.26.2/00-verify-v0262.txt) · 本轮未做设备测试。

### v0.26.3

[分屏加载占位、打包命名与云端默认 system 检查记录](./evidence/v0.26.3/00-verify-v0263.txt) · MuMu 热切换分屏无占位闪烁。

### v0.26.1

[验签、权限与加油回归记录](./evidence/v0.26.1/00-verify-v0261.txt) · 车机安装包和普通版区别见[配置说明](./配置.md)第 3、4 节。v0.26.0 的玻璃主题和行程账本原图保留在 `evidence/v0.26.0/`。

### v0.25.0

[构建与实测](./evidence/v0.25.0/00-verify-v0250.txt) · 常驻 Dock、右侧任务复用、加油估算、两处应用搜索。OEM 实车待验。

### v0.24.3（`docs/evidence/v0.24.3/`，`00-verify-v0243.txt` + 8 张截图）

| 文件 | 内容 |
|------|------|
| `00-verify-v0243.txt` | 卸载误报根因与修复、ADB 真机联调增强、替代方案 72 例调研、74 条单测/三变体构建、线上 0.24.3 发布、MuMu 实测（卸载成功/安装成功/ADB 复制/刷新/开启/恢复） |
| `00-user-report-uninstall-failure.png` | 用户反馈原截图：卸载后 Toast「卸载失败「HY仪表方控助手」」 |
| `00-user-report-adb-page.png` | 用户反馈原截图：原 ADB 调试页 |
| `01-drawer-uninstall-success.png` | 修复后卸载 HY仪表方控助手：抽屉 17 个应用 + Toast「已卸载「HY仪表方控助手」」 |
| `02-adb-page.png` | 新版 ADB 调试页：联调连接卡片、当前状态 8 行、自动开关、5 按钮 |
| `03-adb-copy-command.png` | 点击复制命令：Toast「已复制：adb connect 10.0.2.15:5555」 |
| `04-adb-wireless-enabled.png` | 开启无线 ADB：端口 5555、adbd running、恢复记录 有/无/有、Toast |
| `05-adb-restored.png` | 恢复全部设置并重启后：原值恢复、恢复记录 无/无/无 |
| `06-install-apk-success.png` | 应用管理安装备份 APK：Toast「…安装成功」 |

### v0.24.2（`docs/evidence/v0.24.2/`，`00-verify-v0242.txt` + 5 张截图）

| 文件 | 内容 |
|------|------|
| `00-verify-v0242.txt` | 长按管理菜单调研结论、DrawerPage 实现、70 条单测/三变体构建、线上 0.24.2 发布、MuMu 实测（含禁用→隐藏→恢复） |
| `01-drawer-longpress-menu.png` | 全部应用长按 ES文件浏览器 弹出毛玻璃上下文菜单（详情/强制停止/清除缓存/禁用/清除数据/卸载） |
| `02-confirm-disable.png` | 禁用（冻结）iOS Alert 风格确认弹窗 |
| `03-after-disable-hidden.png` | 禁用红绿灯领航后：16 个应用、图标隐藏、Toast 指引恢复路径 |
| `04-after-enable-restored.png` | 重新启用后 17 个应用（抽屉广播原地刷新） |
| `05-protected-app-menu.png` | 受保护应用「设置」仅显示 应用详情/清除缓存 |

### v0.24.1（`docs/evidence/v0.24.1/`，`00-verify-v0241.txt` + 3 张截图）

| 文件 | 内容 |
|------|------|
| `00-verify-v0241.txt` | 云端应用替换（高德地图/ES文件浏览器 APK 哈希与接口输出）、去来源网址、关于页作者/免责声明、70 条单测与三变体构建、MuMu 实测 |
| `01-cloud-apps.png` | 云端应用货架：高德地图 9.5.0（已安装）/ ES文件浏览器 4.4.3.6（更新），顶部无来源网址 |
| `02-about-top.png` | 关于页顶部（v0.24.1-system (26)，底部可见「关于作者」） |
| `03-about-author-disclaimer.png` | 关于页上滑后：作者 Suzuriel + 三行免责声明完整显示 |

### v0.24.0（`docs/evidence/v0.24.0/`，`00-verify-v0240.txt` + 7 张截图）

| 文件 | 内容 |
|------|------|
| `00-verify-v0240.txt` | 70 条单测/13 类、三变体构建与 SHA-256、云端接口实测输出、后端部署服务状态、管理端 CRUD 实测、MuMu 云端应用/在线更新/按键增强 UI 实测、截图清单 |
| `01-cloud-apps-list.png` | 云端应用货架列表（红绿灯领航 2.6.2 / HY仪表方控助手 1.6，安装按钮） |
| `02-cloud-app-downloading.png` | 云端应用下载进度（23% · 951.5 KB / 4.5 MB · 1.1 MB/s，进度条，另一项稍候） |
| `03-cloud-app-installed.png` | 安装成功状态（已安装 + 顶部「红绿灯领航」安装成功） |
| `04-update-latest.png` | 在线更新：当前版本 0.24.0-system (25) 已是最新版本 |
| `05-update-available-force.png` | 在线更新：发现新版本 v0.24.1 (26) 强制更新卡片（徽标/日志/立即强制更新） |
| `06-update-downloading.png` | 在线更新下载中（50% · 1.9 MB / 4.1 MB · 912.3 KB/s） |
| `07-keys-ui-optimized.png` | 图一按键增强页 UI 优化（自测改为操作按钮行，无溢出/贴边） |

### v0.23.1（`docs/evidence/v0.23.1/`，`00-verify-v0231.txt` + 4 张截图）

| 文件 | 内容 |
|------|------|
| `00-verify-v0231.txt` | 反馈口径、仅文案清理参考来源标注、移除挡位联动、左右转向灯合并为单开关、迁移与单测 65 条/12 类、三变体构建与 SHA-256、MuMu 实测、反编译产物 `jadx-output.zip`（12,946,506 B / 2770 条目） |
| `01-home.png` | 0.23.1 首页（干净单实例） |
| `02-360-top.png` | 360 环影顶部：视角与延迟（无挡位联动）+ 碰撞预警/雷达 + 车速联动（无参考来源文字） |
| `03-360-turn-door-debug.png` | 转向灯联动（单个转向灯触发 + 双闪独立）+ 车门联动（实车待验证）+ 调试（无模拟挡位） |
| `04-360-bottom.png` | 360 环影滚动到底部：调试模拟输入 + 360 开关 + 说明，无截断 |

### v0.23.0（`docs/evidence/v0.23.0/`，`00-verify-v0230.txt` + 11 张截图）

| 文件 | 内容 |
|------|------|
| `00-verify-v0230.txt` | 人工确认口径、三 APK 解析结论、实现摘要、68 条单测、三变体构建与 SHA-256、MuMu 实测（360 独立开关迁移/双闪/转向灯自动关闭/车门/减速触发+自动关闭/忽略 360；方控媒体键接管与语音键不抢占；开机启动应用列表与拉起；DIM 投屏降级与桥接互斥；应用安装/卸载前备份/恢复；空调联动与启停守护；Dock 残留清理）与清理 |
| `01-home.png` | 最终 0.23.0 首页（干净单实例） |
| `02-boot-bootapps-section.png` | 启动与开机：新增「开机启动应用」区域（开关/延时/列表） |
| `03-bootapps-picker.png` | 开机启动应用勾选页（iOS 风格列表） |
| `04-keys-actions-media-takeover.png` | 按键增强：7 个动作 chips + 方控多媒体键接管区 |
| `05-cluster-dim.png` | 方控仪表：DIM 导航/媒体投屏开关与不可用降级状态 |
| `06-hvac.png` | 空调联动页（自动切换内外循环） |
| `07-360-independent-switches-top.png` | 360 环影：挡位联动独立开关 |
| `08-360-speed-independent-switches.png` | 360 环影：车速事件独立开关 |
| `09-360-debug-sim-inputs.png` | 360 环影：调试模拟输入（挡位/转向灯/车速/雷达/车门） |
| `10-appmanager-install-restore.png` | 应用管理：安装/恢复备份弹层 |
| `11-appmanager-uninstall-backup.png` | 卸载确认文案（提示卸载前自动备份到 `Download/E03Backup`） |

### v0.22.0（`docs/evidence/v0.22.0/`，`00-verify-v0220.txt` + 9 张截图）

| 文件 | 内容 |
|------|------|
| `00-verify-v0220.txt` | 人工确认口径、实现摘要、66 条单测、三变体构建与 SHA-256、MuMu 实测（Dock 新排版/收起、重启关机多路径与 uptime 重置、音乐自启动状态机 tick 6/7/8/9、环境优化页禁用/恢复、360 转向灯/雷达延时关闭/车速触发/超速提醒）与恢复 |
| `01-home-dock-new-layout.png` | 首页新 Dock：三段分组（功能/媒体/车控）+ 独立收起圆钮 |
| `02-home-dock-collapsed.png` | 收起态：仅右下角小胶囊「展开」把手 |
| `03-restart-shutdown-page.png` | 重启车机页：立即重启 / 立即关机 |
| `04-env-page.png` | 环境优化页：5 项环境检测 + 360 车机卫士/官方 OTA（临时测试包已启用） |
| `05-env-confirm.png` | 禁用 360 车机卫士二次确认弹窗 |
| `06-env-disabled.png` | 禁用后状态（已禁用 + 恢复 + Toast） |
| `07-360-settings-top.png` | 360 环影页顶部（基础 + 车速事件设置） |
| `08-360-settings-debug.png` | 360 环影页滚动后调试区（模拟挡位/转向灯/车速/雷达） |
| `09-360-overspeed-toast.png` | 超速提醒 Toast 与「360 开关 已打开」 |

### v0.21.0（`docs/evidence/v0.21.0/`，`00-verify-v0210.txt` + 11 张截图）

| 文件 | 内容 |
|------|------|
| `00-verify-v0210.txt` | 公签 APK 签名/权限/实现研究、本桌面最高权限路径（release≈公签、system=uid 1000）、64 条单测、三变体构建与 SHA-256、MuMu 实测（媒体自动授权、应用管理 8 操作、自启动禁止/允许、Dock 收起首页/悬浮窗/持久化）与环境恢复 |
| `01-settings-media-auth-pending.png` | 默认设置：通知使用权待授权，计入「一键申请（1）」 |
| `02-settings-media-auth-done.png` | 一键申请后自动开启媒体授权，显示「通知使用权已授权 / 全部已授权」 |
| `03-app-manager-list.png` | 应用管理列表页（分段筛选、搜索框、圆角分组行、系统/个人标签） |
| `04-app-manager-actions.png` | 应用操作面板（2×4 操作按钮） |
| `05-app-manager-confirm.png` | 禁用/卸载/清数据二次确认卡片 |
| `06-autostart-list.png` | 自启动管理列表（个人应用启动广播接收器） |
| `07-autostart-disabled.png` | 禁止应用管家开机接收器后的状态与计数刷新 |
| `08-autostart-include-system.png` | 含系统应用列表与核心包「已保护」状态 |
| `09-dock-collapsed-home.png` | 首页 Dock 收起为右下角小胶囊「展开」把手 |
| `10-dock-collapsed-overlay.png` | 应用管家上的常驻 Dock 收起为右下角切片窗口 |
| `11-about-media-authorized.png` | 关于页通知使用权已授权 |

### v0.20.0（`docs/evidence/v0.20.0/`，`00-verify-v0200.txt` + 3 张截图）

| 文件 | 内容 |
|------|------|
| `00-verify-v0200.txt` | 权限清单口径、一键申请状态机、62 条单测、三变体构建与 SHA-256、system/debug 实测（允许/拒绝/多系统页顺序续接/运行时回调）与环境恢复 |
| `01-settings-permission-guide.png` | 默认设置·权限自检：一键申请（1）+ 6 项用户可授权 + 7 项系统签名权限（含系统身份） |
| `02-battery-permission-dialog.png` | 一键申请进行中（申请中 1/1）与电池优化系统弹窗 |
| `03-flow-finished-toast.png` | 拒绝后流程正常结束提示「权限申请流程结束，仍有 1 项未授权」 |

### v0.19.0（`docs/evidence/v0.19.0/`，`00-verify-v0190.txt` + 8 张截图）

| 文件 | 内容 |
|------|------|
| `00-verify-v0190.txt` | 62 条单测、三变体构建与 SHA-256、右侧分屏隔离设计、开机隔离/自动播放、高德 `rot=0`、右侧 B 站 `portrait=true` 与触摸视频页、切回音乐卡任务清理、离开/持久化冷启动 `deferred=true`、双侧 resize、设置冲突/恢复、卡片与日志 UI 实测 |
| `01-cards-presets.png` | 设置·桌面卡片：经典五卡 / 右侧竖排 / 双卡大组件 / 隐藏卡片 4 套预览 |
| `02-home-right-stack.png` | 首页·右侧竖排：快捷/音乐/车控靠右竖放，歌词区不遮挡 |
| `03-home-dual-focus.png` | 首页·双卡大组件：音乐与车控左右对半大卡 |
| `04-settings-logs-ui.png` | 设置·诊断日志：卡片留白、按钮行、18px/两行折行日志排版 |
| `05-settings-split-right-app.png` | 设置·分屏与画中画：四行布局，右侧应用=哔哩哔哩（恢复音乐卡/选择应用） |
| `06-nav-amap-right-bilibili.png` | 第二页：左高德（6px 细边框）+ 右 B 站内嵌（头栏 切换/音乐） |
| `07-right-bilibili-video.png` | 右侧 B 站内点击视频：右卡内播放页，主屏保持桌面 |
| `08-back-music-card.png` | 点「音乐」恢复音乐卡，B 站任务清理且不弹主屏 |

### v0.18.0（`docs/evidence/v0.18.0/`，`00-verify-v0180.txt` + 2 张截图）

| 文件 | 内容 |
|------|------|
| `00-verify-v0180.txt` | 61 条单测、三变体构建与 SHA-256、回退范围（仅移除 v0.16 右侧分屏，保留 v0.15/v0.17）、开机自动拉起网易云音乐日志、高德分屏 1146×733 rot=0 247ms、焦点保持桌面、设置三行布局 |
| `01-nav-amap-music-restored.png` | 第二页：左高德内嵌（6px 细边框）+ 右音乐卡（无右侧应用入口，v0.17 新高度） |
| `02-settings-split-restored.png` | 设置·分屏与画中画：恢复原三行布局（分屏应用/自动选择/分屏控制） |

### v0.17.0（`docs/evidence/v0.17.0/`，`00-verify-v0170.txt` + 2 张截图，右侧应用相关已随 v0.18.0 回退，卡片加长与细边框保留）

| 文件 | 内容 |
|------|------|
| `00-verify-v0170.txt` | 62 条单测、三变体构建与 SHA-256、卡片高度 892、高德细边框、音乐卡新纵向排版、B 站内嵌 440×800 实测 |
| `01-nav-music-taller-slim-map-border.png` | 音乐卡模式：卡片拉高 + 高德地图 6px 细边框 + 音乐卡新纵向排版 |
| `02-nav-right-app-taller.png` | 应用模式：右侧 B 站内嵌随卡片变高，左侧高德细边框（功能已回退） |

### v0.16.0（`docs/evidence/v0.16.0/`，`00-verify-v0160.txt` + 5 张截图；功能已在 v0.18.0 回退）

| 文件 | 内容 |
|------|------|
| `00-verify-v0160.txt` | 62 条单测、三变体构建与 SHA-256、右侧 B 站/左侧高德双内嵌、视频页/触摸/焦点、切回音乐卡任务清理、MuMu 标签页关闭、设置/持久化/分隔条实测 |
| `01-system-right-bili-and-left-amap.png` | system 包分屏页：左高德内嵌 + 右 B 站内嵌（头栏 切换/音乐） |
| `02-right-bili-video-in-card.png` | 右卡内点开 B 站视频播放页 |
| `03-restore-music-card.png` | 点「音乐」后恢复音乐卡（切换应用胶囊），B 站未覆盖主屏 |
| `04-right-app-picker.png` | 选择右侧应用选择器（音乐卡（默认）/应用列表） |
| `05-settings-split-right-app.png` | 设置中心分屏与画中画：右侧应用=哔哩哔哩，恢复音乐卡/选择应用 |

### v0.15.0（`docs/evidence/v0.15.0/`，`00-verify-v0150.txt` + 7 张截图）

| 文件 | 内容 |
|------|------|
| `00-verify-v0150.txt` | 61 条单测、三变体构建与 SHA-256、debug uid 10043 权限失败原因、system uid 1000 分屏日志、动态应用列表/搜索实测记录 |
| `01-debug-split-needs-system.png` | debug 普通签名包分屏页提示「需安装 system 版（平台签名）」与「全屏打开」按钮 |
| `02-system-split-amap.png` | system 包（uid 1000）分屏内嵌高德正常显示 |
| `03-system-split-touch.png` | system 包分屏地图触摸滑动后画面变化 |
| `04-drawer-live-before.png` | 安装测试应用前全部应用抽屉（16 个应用） |
| `05-drawer-live-after-install.png` | 抽屉保持打开时安装测试应用后实时变为 17 个应用并出现「ZTest新应用」 |
| `06-drawer-search-newapp.png` | 搜索 `ZTest` 过滤出新应用 |
| `07-drawer-search-cleared.png` | 点击搜索框 × 清除后恢复完整列表 |

### v0.14.0

- [构建、签名、任务、触摸与旋转记录](./evidence/v0.14.0/00-verify-v0140.txt)
- [切页、分屏设置、长文本与预设壁纸截图](./验收对照.md#3-模拟器实测)
- [九张原创风景的提示词与资源](./evidence/v0.14.0/wallpaper-prompts.md)

### v0.13.0（`v0.13.0/`，10 张截图 + `00-verify-v0130.txt`）

| 文件 | 内容 |
|------|------|
| `00-verify-v0130.txt` | 56 条单测、三变体构建与 SHA-256、包元数据、分屏隔离/预热/重试日志、卡片与壁纸实测记录 |
| `01-home-classic-newwall.png` | 经典五卡 + 新壁纸「绯刃余晖」 |
| `02-wallpaper-presets.png` / `03-wallpaper-picked.png` | 9 张新预设缩略图；选中第 1 张后当前生效名称与背景 |
| `04-cards-layout-presets.png` | 设置·桌面卡片：4 套布局缩略图选择器 + 保留的透明度/圆角/颜色 |
| `05-card-music-large.png` / `06-card-climate-large.png` / `07-card-hidden.png` | 音乐大卡 / 车控大卡 / 隐藏卡片桌面效果 |
| `08-split-prewarm-nav.png` | 10s 预热后切分屏页（attachMs=24，高德横屏正常） |
| `09-split-occupied-placeholder.png` | 任务在主屏时占位（不自动迁移） |
| `10-split-retry-reclaimed.png` | 显式重试回收主屏任务后分屏恢复（276ms 出画面） |

### 历史版本（归档保留，不再逐文件展开）

| 版本 | 目录 | 主要内容 |
|------|------|----------|
| v0.12.0 | `v0.12.0/` | 分屏防冻结自愈/启动性能、API28 兼容、设置侧栏滚动、图片缩略图（9 图 + 验证记录） |
| v0.11.0 | `v0.11.0/` | 冻结旋转防 90°、常驻悬浮 Dock、五卡 iOS 玻璃风格、日夜/强调色主题 |
| v0.10.0 | `v0.10.0/` | GIF/视频壁纸导入、分屏应用可选与失败回退、设置 iOS/macOS 重构、音乐来源直切 |
| v0.9.0 | `v0.9.0/` | MuMu 标签页无通知、自定义壁纸导入器、iOS 抽屉、自动任务、macOS Dock、重启持久化 |
| v0.8.0 | `v0.8.0/` | 锁方向与物理像素建屏、分屏可拖动/seek、快捷卡编辑、Dock 分屏键 |
| v0.7.0 | `v0.7.0/` | 内嵌高德首次可用、Dock 96、默认桌面强制、系统设置页、最近任务/诊断 |
| v0.6.0 | `v0.6.0/` | 真实媒体会话/任务快照、车辆信息与空调、LAN 文件服务、API29/28 实测 |
| v0.5.0 | `v0.5.0/` | 壁纸库/在线壁纸、原厂设置、系统诊断/日志导出、热点/ADB、整页走查 |
| v0.4.0 | `v0.4.0/` | 歌词/QQ 广播/媒体源/按键/Home/360/空调/平台覆盖 |
| v0.3.0 | `v0.3.0/` | 真实应用启动、媒体会话控制、任务管理、天气/导航/车控桥 |
| v0.2.0 | `v0.2.0/` | 图一 UI 对齐、最近任务、设计缩放、真机/AVD 截图归档 |
| v0.1.0 | `v0.1.0/` | 第一版 6 块 UI 最小闭环、平台识别、构建签名验证 |

## 当前范围

- **已交付**：场景/导航两页、Dock（含常驻悬浮窗、三段分组与收起）、抽屉（动态刷新+搜索清除；v0.24.2 长按管理菜单；v0.24.3 卸载结果回调修复）、最近任务、空调、设置中心全部已接入页面（v0.20.0 权限自检清单 + 一键申请顺序引导；v0.21.0 应用管理/自启动管理入口与模块页、媒体授权自动开启接入；v0.22.0 环境优化页、重启/关机多路径、360 车速联动可滚动页；v0.23.0 开机启动应用列表、DIM 投屏开关、空调联动页、360 全套独立开关、7 种语音键动作、方控媒体接管、应用管理安装/恢复；v0.24.0 云端应用货架 + 在线更新页面、按键增强页自测操作行 UI 优化；**v0.24.3 ADB 调试页联调连接卡片/复制命令/刷新/无线 USB 点火兜底**）、真实媒体/天气/导航/车控桥、壁纸预设/自定义/视频/GIF/轮播、分屏内嵌（任务隔离/预热/自愈/失败占位、右侧隔离分屏）、卡片 4 布局、应用管理/自启动管理/开机启动应用、方控多媒体键接管、360 联动（v0.23.1 移除挡位联动并合并左右转向灯）、诊断日志与导出、三变体构建与 93 条 JVM 单测（17 类）。
- **未交付/占位**：氛围灯实车通道、360 原车画面显示（仅调起原车 360）；真实 OEM 平台密钥与实车完整车控属性集需真机接入。应用管理不含隐藏/伪卸载/权限逐项/组件管理，自启动管理仅管理开机广播接收器；应用管理/自启动/媒体自动授权/环境优化/应用安装/静默在线更新依赖 system 变体。云端应用图标暂用首字色块（`iconUrl` 已预留）；管理端云端 CRUD 接口已上线，管理后台页面暂未接入。HY 悬浮车控菜单、车速事件加速计时页与其余高风险车控、E03Tools 系统工具本轮未采纳。DIM 投屏未推专辑封面且实车显示待验证；自动内外循环/启停守护依赖实车车控句柄；360 实车车速/转向灯/雷达/车门信号待真机验证（车速支持 GPS 回退 + 模拟输入）。
- **验证边界**：MuMu API 32 验证高德嵌入，API 28/29 AVD 验证普通权限路径。真车需按 [验收对照.md](./验收对照.md) §5 验收。
