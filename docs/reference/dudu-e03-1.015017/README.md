# 嘟嘟桌面（领克专享）反编译参考资料

> 本目录是用户提供的第三方 APK 反编译归档，**仅作本地技术研究与行为对照**，不参与 `e03-launcher` 构建；e03-launcher 未复制其任何源码或资源。

## 1. 来源与版本

| 项 | 值 |
|----|----|
| 原始安装包 | `领克桌面专属pro版本.apk`（用户上传，仅用于分析，未入库） |
| 包名 | `com.dudu.autoui` |
| 版本 | `领克专享1.015017`（`versionCode 1015017`） |
| SDK | `minSdk 21` / `targetSdk 28` / `compileSdk 28` |
| 反编译工具 | jadx 1.5.1（输出见 `jadx-output.zip`） |
| 元信息 | `meta/app-info.txt`（aapt badging）、`meta/AndroidManifest.xmltree.txt`（清单树） |

## 2. 平台说明（重要）

- 按用户说明：**嘟嘟桌面的 E03（领克 03 车机）配置已经在实车上测试过**，对照 E03 实际行为时优先参考嘟嘟桌面。
- 参考仓库 `cardesk` 的 `car` 适配最初是从 **820A** 平台改过来的，与 E03 的差异不能直接当作 E03 结论。
- 嘟嘟桌面的「画中画 / 增强型导航栏（状态栏）」属于**会员登录后功能**，未做动态登录验证；相关实现只做静态阅读参考。

## 3. 归档内容

- `jadx-output.zip`：jadx 1.5.1 全量反编译输出（约 43MB；`sources/` 共 7690 个 `.java` 源码 + `resources/` 资源，含 `AndroidManifest.xml`；jadx 报告 19 处方法/类反编译错误，其余可正常检索），解压后可直接用编辑器/搜索查阅。
- `meta/`：APK 基本信息（`app-info.txt`）与 AndroidManifest 树/明文（`AndroidManifest.xmltree.txt`、`AndroidManifest.xml`）。
- `KEY-NOTES.md`：本轮已确认的关键线索索引（包名、画中画类、壁纸导入规格、E03/820A 线索等），便于快速定位。

## 4. 已知关键线索（v0.9.0 静态分析结论）

- 桌面入口：`com.dudu.autoui.ui.activity.launcher.LauncherActivity`（`screenOrientation=0` 横屏、`launchMode=2`、`configChanges=0x7a7`；`application resizeableActivity=true`）。
- 主题/壁纸设置：`com.dudu.autoui.ui.activity.nnskin.NNSkinActivity`（「主题中心 → 壁纸中心 → 我的壁纸」）。
- 画中画相关类：`com.dudu.pipsdk.PipView`、`Pip28View`、`com.dudu.autoui.ui.activity.launcher.dpip.DPipAndroid28View` / `DPipAndroid29View` / `DPipLowAndroidView` / `DPipBydView` / `DPipLs7870View` / `DoublePipRootView` / `ShuDoublePipRootView`；dex 引用 `android.app.ActivityView`、`ActivityView$StateCallback`、`VirtualDisplay`、`Presentation`、`MediaProjectionManager`、`com.autonavi.amapauto` 等。
- 壁纸导入规格（资源字符串 + 导入界面实测）：视频不大于 2560×1440@60 帧、支持 MP4、文件小于 500MB；图片尺寸不大于 5000×4000、支持 PNG/JPG/JPEG；动画文件不大于 5MB、GIF 格式。导入先弹规格提示，再进入应用内文件浏览器（路径、文件夹项数、图片缩略图与文件大小）。
- 嘟嘟「我的壁纸」采用应用内文件选择器而非系统相册/DocumentsUI；e03-launcher v0.9.0 的静态壁纸选择器参考了该流程（规格提示 + 应用内目录浏览 + 缩略图/大小），但为独立实现。

## 5. 许可与使用边界

- 本目录内容版权归原应用开发者所有，仅作为本地私有仓库的研究资料保存，不应再分发或用于商业用途。
- 若需要清理仓库体积或移除该参考目录，可直接删除本目录后提交。
