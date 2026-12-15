# 嘟嘟桌面反编译 · 关键线索索引

> 解压 `jadx-output.zip` 后，在 `sources/` 下按下列路径查阅；仅作参考，不在 e03-launcher 构建链路中。

## 1. 平台口径

- 用户说明：**嘟嘟桌面的 E03 配置已在 E03 车机上测试通过**；`cardesk` 仓库的 `car` 适配是从 **820A** 修改而来，对比时不要把 820A 的结论直接当 E03 结论。
- APK 清单：`meta/AndroidManifest.xmltree.txt`（`LeadingActivity` 横屏 `screenOrientation=0`，`application resizeableActivity=true`）。

## 2. 画中画（PIP）相关

- `com.dudu.pipsdk.PipView` / `com.dudu.pipsdk.Pip28View`
- `com.dudu.autoui.ui.activity.launcher.dpip.DPipAndroid28View` / `DPipAndroid29View` / `DPipLowAndroidView` / `DPipBydView` / `DPipLs7870View` / `DoublePipRootView` / `ShuDoublePipRootView`
- 相关系统 API 引用：`android.app.ActivityView`、`ActivityView$StateCallback`、`android.hardware.display.VirtualDisplay`、`android.app.Presentation`、`MediaProjectionManager`
- 高德包名引用：`com.autonavi.amapauto`
- 注意：嘟嘟的画中画属于**会员登录功能**，未做动态登录验证；e03-launcher v0.9.0 实际使用的是自建 `VirtualDisplay + TextureView`（见 `MapEmbed.kt`），仅把嘟嘟作为行为参考。

## 3. 静态壁纸导入（e03 v0.9.0 参考点）

- 入口：`com.dudu.autoui.ui.activity.nnskin.NNSkinActivity`（主题中心 → 壁纸中心 → 我的壁纸 → 导入壁纸）。
- 规格提示（资源字符串与界面实测）：
  - 图片尺寸不大于 **5000×4000**，支持 **PNG / JPG / JPEG**；
  - 动画文件不大于 5MB、GIF 格式；
  - 视频不大于 2560×1440@60 帧、MP4、文件小于 500MB。
- 文件选择：应用内文件浏览器（路径面包屑、上一级、文件夹项数、图片缩略图与「文件大小」），不依赖系统相册/DocumentsUI。
- e03-launcher 的独立实现：`WallpaperPickerPage.kt` + `CustomWallpaper.kt`（规格提示 ≤5000×4000、目录浏览、缩略图懒加载、超限拒绝原因）；动态视频壁纸保持原有流程。

## 4. E03 / 820A 平台差异线索

- `sources/com/dudu/autoui/repertory/sp/LkSharedPreUtil.java`：常量 `SDATA_E03_HAS_TF = "SDATA_E03_HAS_TF"`（默认 `true`），用于 E03 平台判断/配置。
- `sources/com/dudu/autoui/ui/activity/nnset/e0/t.java` 与 `sources/com/dudu/autoui/ui/activity/nset/content/g/h3.java`：界面中直接出现 `"820A"` / `"E03"` 平台档位设置与 `SDATA_E03_HAS_TF` 开关。
- 用户口径：**嘟嘟的 E03 配置已在 E03 上实测可用；cardesk 的 `car` 适配是从 820A 改过来的**，两者不可简单等同。

## 5. 其它可能用到的搜索关键词

- 壁纸：`壁纸中心`、`我的壁纸`、`导入壁纸`、`图片尺寸不大于`、`重新适配分辨率`
- 桌面：`LauncherActivity`、`NNSkinActivity`、`doublePip`、`persist.duduos.launcher_pip`
- 平台适配：`E03`、`820A`、`SDATA_E03_HAS_TF`
- 本归档由 jadx 1.5.1 全量反编译生成（`sources/` 共 7690 个 `.java` 文件，含资源）；jadx 报告 19 处方法/类反编译错误（大型/混淆方法常见，不影响其余源码检索），`androidx` 等第三方包也在归档中，可按需只搜索 `com/dudu`。
