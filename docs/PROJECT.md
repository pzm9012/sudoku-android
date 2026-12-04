# 项目概览与架构

当前配置以源码和构建文件为准。

## 产品目标

轻量、离线的 Android 数独应用，兼顾弱 CPU 和小内存。提供简单、中等、困难、极限四档，目标给定数分别为 40、32、28、24（给定数不等于解题技巧难度评级，极限档有限次重试下仍可能超过目标）。支持数字键盘、撤销、清除、候选标记（按 1–9 映射到格内九宫位置）、提示和新游戏，不设计时功能。项目使用 Java 和 Android 系统控件，棋盘用 Canvas 自绘，不打包原生库，不按 ABI 拆包。

## 当前版本与变体

当前版本 `versionName = 1.0.2`、`versionCode = 3`（`legacy` / `eink` 另有 `-legacy` / `-eink` 后缀）。升版本时同时改 [app/build.gradle](../app/build.gradle) 的这两个字段，`versionCode` 必须递增才能覆盖安装。

| Flavor | 最低系统 | 应用 ID | 外观与差异 |
| --- | --- | --- | --- |
| `standard` | Android 11 / API 30 | `com.fmyron.sudoku` | 系统对话框、单选控件及列表弹窗，应用色板参与着色 |
| `legacy` | Android 5.0 / API 21 | `com.fmyron.sudoku` | 自绘 Material 3 风格的弹窗、菜单和分段控件；版本名后缀 `-legacy` |
| `eink` | Android 5.0 / API 21 | `com.fmyron.sudoku.eink` | 面向 212 PPI / 1024×758 墨水屏的黑白高对比方案；复用 Legacy 弹窗代码；取消按键缩放、水波纹和窗口动画；隐藏配色设置，保留「关于」；版本名后缀 `-eink` |

`standard` 与 `legacy` 包名相同，不能并装（相同签名且满足版本更新条件时可互相覆盖）；`eink` 可与其中任一版本并装。

## 工程入口

- [app/build.gradle](../app/build.gradle)：版本、包 ID、三变体、最低 API、Eink 源集与 Release 压缩配置。
- [build-apk.yml](../.github/workflows/build-apk.yml)：手动触发，按变体与构建类型出 Debug/Release APK，可选签名与发布 Release。
- [verify.yml](../.github/workflows/verify.yml)：push/PR 自动跑单元测试、三变体 Debug 构建（含 instrumentation 测试包）与 lint。
- [MainActivity.java](../app/src/main/java/com/fmyron/sudoku/MainActivity.java) 与 [GameSession.java](../app/src/main/java/com/fmyron/sudoku/GameSession.java)：前者负责界面、后台生成调度、偏好与落盘恢复；后者为纯 Java 棋局规则与状态（落子、标记、提示、撤销、改动判断）。
- [BoardView.java](../app/src/main/java/com/fmyron/sudoku/BoardView.java)：棋盘、自绘数字与候选标记、选中与提示反馈，数据从 `GameSession` 读取。
- [GameState.java](../app/src/main/java/com/fmyron/sudoku/GameState.java)：版本化存档、CRC 校验与撤销条目统一编解码。
- [Sudoku.java](../app/src/main/java/com/fmyron/sudoku/Sudoku.java)：位掩码 + MRV 回溯题目生成与唯一解/答案一致性校验。
- [Pal.java](../app/src/main/java/com/fmyron/sudoku/Pal.java) 与 [M3Switch.java](../app/src/main/java/com/fmyron/sudoku/M3Switch.java)：主题色板（含动态取色与默认靛蓝）与共用自绘开关。
- [Standard Chrome.java](../app/src/standard/java/com/fmyron/sudoku/Chrome.java)、[Legacy Chrome.java](../app/src/legacy/java/com/fmyron/sudoku/Chrome.java) 与 [Eink 资源](../app/src/eink/res/values/app.xml)：各变体的菜单、弹窗与主题差异。
- [彩色版图标前景](../app/src/main/res/drawable/ic_launcher_foreground.xml)、[墨水屏版图标前景](../app/src/eink/res/drawable/ic_launcher_foreground.xml) 与 [关于页图标](../app/src/main/res/drawable/ic_about_logo.xml)：启动图标与 `MainActivity.showAbout` 使用的矢量资源。

## 大屏与方向布局

横屏侧栏触发条件为 `横屏 && (墨水屏 || 最小宽度 >= 600dp)`；棋盘尺寸上限仅对平板（`sw >= 600dp`）生效，墨水屏与手机维持原样。

- **左右各占半屏**：左半屏竖向排列「难度分段 + 棋盘」，右半屏放「状态行 + 3×3 数字九宫格 + 2×2 操作键」，两组各自在半屏内居中。平板侧栏宽 264dp，墨水屏沿用 `min(216, max(136, 屏宽/3))`。
- **难度行跟随棋盘**：横屏时难度分段移进左半屏、位于棋盘上方，宽度与棋盘上限一致并居中，避免四个按钮拉成过长横条。
- **棋盘边长上限 480dp（仅平板）**：`BoardView.setMaxSize(px)` 在 `onMeasure` 中对 `min(可用宽, 可用高)` 夹上限。上限传 0 表示不限制（手机与墨水屏均传 0）。
- **侧栏可滚动**：侧栏内容约需 300dp，外层套 `ScrollView`（`fillViewport`），高度充足时布局不变，窗口矮时可滚动触达全部操作键。
- **方向策略**：主清单声明 `screenOrientation="portrait"`，`eink` 变体通过 `manifestPlaceholders` 覆盖为 `unspecified`；`MainActivity.onCreate` 在 `pal.eink || smallestScreenWidthDp >= 600` 时调用 `setRequestedOrientation(UNSPECIFIED)` 以允许平板旋转（清单属性不能按 `sw600dp` 分档）。`configChanges` 不含 `orientation|screenSize`，旋转后重建 Activity 并由 `buildUi` 重选布局。

## 应用图标

图形为 3×3 数独格加对角线已知数 `4 / 9 / 2`，全部采用矢量绘制（API 21–25 保留回退位图）。

- **几何**：108dp 画布；外框中心线 27–81（视觉 58dp，占画布 53.7%）、圆角 7dp；分格线在 45.25 与 62.75；数字 cap 高度 10.4dp。字形轮廓取自 DejaVu Sans（Bitstream Vera 衍生许可允许嵌入）转贝塞尔路径，外扩 0.5dp 描边。
- **彩色版**：白底 `#FFFFFF`；框线与分格用默认靛蓝色板偏浅的 `#6B82C9`（对应 [Pal.java](../app/src/main/java/com/fmyron/sudoku/Pal.java) `SEEDS[0]`），框线 2.4dp、分格 1.6dp；格内铺浅靛蓝 `#E2E8FF` 内板（按框线内沿 28.2–79.8、圆角 5.8dp，绘制在框线之下），数字纯黑 `#000000`（对比度约 18:1）。
- **墨水屏版**：白底 `#FFFFFF`、框线与数字纯黑 `#000000`，框线 3dp、分格 2dp，不铺内板，减少大面积实黑块带来的翻页残影。
- **层结构与关于页复用**：`mipmap-anydpi-v26/ic_launcher{,_round}.xml` 由 background / foreground / monochrome 三层组成；墨水屏版仅覆盖 `values/colors.xml`、`drawable/ic_launcher_foreground.xml` 与回退位图，继续复用主源集的自适应图标定义。monochrome 层不铺内板，只留格线与数字。关于对话框使用按外框裁切的 `drawable/ic_about_logo.xml`（58dp，设计坐标 25–83），各变体各自一份，以 56dp `ImageView` 显示。
- **本地生成工具**：`app-icons/tools/gen_icon.ps1 -Theme main|eink`（预览输出到 `app-icons/preview/`）。`app-icons/` 整体属于本地工具，不入库，仅将生成的 drawable 与回退位图提交入库。
