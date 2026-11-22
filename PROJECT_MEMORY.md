# 数独 Android 项目记忆

这份文件供后续开发接续使用。当前配置以源码和构建文件为准；下文标注的测试结果是开发期间的记录，不代表每个版本都已通过真机测试。

## 产品目标

轻量、离线的 Android 数独应用，兼顾弱 CPU 和小内存。提供简单、中等、困难、极限四档，支持数字键盘、撤销、清除、候选标记、提示和新游戏，不设计时功能。项目使用 Java 和 Android 系统控件，棋盘用 Canvas 绘制，没有打包原生库，不按 ABI 拆包。

## 开发演进

1. 初版搭建原生界面、四档题目和后台生成逻辑。生成器用位掩码和 MRV 回溯，逐格挖空时最多数到两个解，发现多解即回退；后来加入交付前的唯一解与答案一致性复核。四档的目标给定数为 40、32、28、24，给定数不是解题技巧难度评级，极限档有限次重试仍可能超过目标。
2. 加入主题、设置和交互改进：新游戏移到右上角，放弃当前填写进度前请求确认；提示填入答案并标亮；候选数字按 1–9 映射到格内九宫位置。标记可切换、清除、撤销，普通版和 Legacy 版支持浅色、深色、跟随系统，以及固定配色或 Android 12 及以上的系统动态取色。固定配色默认靛蓝，菜单、设置、关于随应用配色更新。
3. 在小米 Android 17 真机上通过 `adb logcat -b crash` 定位过启动闪退：窗口尚未有 `DecorView` 时调用 `getInsetsController()`，在 `PhoneWindow` 内抛空指针。修复为在设置内容视图之后获取控制器，并判空；当次复测未再出现该启动崩溃。后续改包名为 `com.fmyron.sudoku`，旧 `app.sudoku` 不会被它覆盖。
4. 最低版本下探到 API 21，为窗口边距、系统栏图标和版本号读取保留旧 API 分支。随后按设备年代拆分 Standard 与 Legacy：Standard 使用系统对话框，Legacy 保留自绘外观。设置内的开关后来改成共用自绘 `M3Switch`，避免系统开关根据滑块 drawable 的内边距重算轨道导致错位。
5. 新增面向 212 PPI、1024×758 屏幕的 Eink 版。背景和按钮为纯白，文字、图标、棋盘线及按钮边框为黑色；选中、提示、错误分别用单框、双框、下划线表示。横屏把数字和操作键放在棋盘右侧，竖屏放在棋盘下方。取消按键缩放、水波纹和窗口动画，隐藏不适用的配色设置，保留「关于」。
6. 补齐启动图标。先用图像模型出过几版概念图（`app-icons/icon-*.png`，仅作参考，已排除在版本库外），最终选定的构图（3×3 格加对角线已知数 4/9/2）重绘为矢量自适应图标，并拆成彩色版与墨水屏版两套资源，细节见下文「应用图标」。

## 当前构建版本

| Flavor | 最低系统 | 应用 ID | 外观与差异 |
| --- | --- | --- | --- |
| `standard` | Android 11 / API 30 | `com.fmyron.sudoku` | 系统对话框、单选控件及列表弹窗，应用色板参与着色 |
| `legacy` | Android 5.0 / API 21 | `com.fmyron.sudoku` | 自绘 Material 3 风格的弹窗、菜单和分段控件；版本名后缀 `-legacy` |
| `eink` | Android 5.0 / API 21 | `com.fmyron.sudoku.eink` | 黑白高对比；复用 Legacy 弹窗代码；版本名后缀 `-eink` |

Standard 和 Legacy 包名相同，不能并装；相同签名且满足版本更新条件时可互相覆盖。Eink 可以与其中任一版本并装。三版共享游戏逻辑，不要为单个变体复制整个 Activity。

## 应用图标

图形是 3×3 数独格加上对角线位置的已知数 4/9/2，全部矢量，没有位图依赖（回退位图除外）。

- 几何：108dp 画布；外框中心线 27–81（视觉 58dp，画布 53.7%）、圆角 7dp；分格线在 45.25 与 62.75；数字 cap 高度 10.4dp。字形轮廓取自 DejaVu Sans 并转成贝塞尔路径（该字体的 Bitstream Vera 衍生许可允许嵌入），再外扩 0.5dp 描边。
- 彩色版：白底 `#FFFFFF`；框线与分格用默认靛蓝色板偏浅的 `#6B82C9`（见 [Pal.java](app/src/main/java/com/fmyron/sudoku/Pal.java) 的 `SEEDS[0]`），框线 2.4dp、分格 1.6dp；格内铺同色板的浅靛蓝 `#E2E8FF` 作为「线框内背景」，数字纯黑 `#000000`。内板按框线内沿对齐（28.2–79.8、圆角 5.8dp），绘制在框线之下。
- 配色演进：曾有一版灰蓝底 `#7F899A` + 深灰格 `#4C5460` + 白字，格线试过更浅的 `#636B78`（1.7:1）几乎看不出格子；最终统一为白底靛蓝，与默认靛蓝主题同源，数字黑在浅靛蓝内板上约 18:1。
- 墨水屏版：白底 `#FFFFFF`、框线与数字纯黑 `#000000`，框线 3dp、分格 2dp，不铺内板。图形里没有大面积实黑块，翻页时残影代价低。
- 层结构：`mipmap-anydpi-v26/ic_launcher{,_round}.xml` 由 background（纯色）/ foreground / monochrome 三层组成，API 21–25 用 `mipmap-*dpi` 的回退位图。墨水屏版只覆盖 `values/colors.xml` 与 `drawable/ic_launcher_foreground.xml`，再加自己的回退位图，自适应图标定义继续复用主源集。
- 「关于」对话框复用同一份图形：`drawable/ic_about_logo.xml`，58dp、按外框裁切（设计坐标 25–83），各变体各自一份，56dp 的 ImageView 显示。单色层（monochrome）不铺内板，只留格线与数字，否则主题图标会糊成一个实心方块。
- 生成脚本：`app-icons/tools/gen_icon.ps1 -Theme main|eink`，两套资源都由同一份字形轮廓与几何常量产出，改顶部常量即可换色、换数字；预览图输出到 `app-icons/preview/`。`app-icons/` 整体不入库（概念图、预览、脚本都属本地工具），成品 drawable 与位图才是仓库内容。

## 工程入口

- [应用构建配置](app/build.gradle)：版本、包 ID、变体、最低 API、Eink 源集和 Release 压缩。
- [MainActivity.java](app/src/main/java/com/fmyron/sudoku/MainActivity.java)：界面、棋局交互、偏好和 Activity 重建时的状态恢复。
- [BoardView.java](app/src/main/java/com/fmyron/sudoku/BoardView.java)：棋盘、自绘数字与候选标记、选中和提示反馈。
- [Sudoku.java](app/src/main/java/com/fmyron/sudoku/Sudoku.java)：生成器和唯一解校验。
- [Pal.java](app/src/main/java/com/fmyron/sudoku/Pal.java) 与 [M3Switch.java](app/src/main/java/com/fmyron/sudoku/M3Switch.java)：主题色板和共用开关。
- [Standard Chrome.java](app/src/standard/java/com/fmyron/sudoku/Chrome.java)、[Legacy Chrome.java](app/src/legacy/java/com/fmyron/sudoku/Chrome.java) 与 [Eink 资源](app/src/eink/res/values/app.xml)：各版菜单、弹窗和主题差异。
- 图标生成脚本 `app-icons/tools/gen_icon.ps1`（本地工具，不入库）、[彩色版前景](app/src/main/res/drawable/ic_launcher_foreground.xml) 与 [墨水屏版前景](app/src/eink/res/drawable/ic_launcher_foreground.xml)：启动图标；[关于页图标](app/src/main/res/drawable/ic_about_logo.xml) 由 [MainActivity.showAbout](app/src/main/java/com/fmyron/sudoku/MainActivity.java) 使用，详见「应用图标」。

## 构建与排查

当前配置：`compileSdk = 37`、`targetSdk = 37`、AGP `9.3.0`、[Gradle Wrapper](gradle/wrapper/gradle-wrapper.properties) `9.9.1`、Java 源码及目标级别 17。AGP 9.3.0 曾明确拒绝 Gradle 9.3.0，报最低要求为 Gradle 9.5.0。SDK 路径按开发机配置，不应把个人绝对路径写进共享文档或版本库。

在 Windows 工程根目录运行：

```powershell
.\gradlew.bat lintStandardDebug lintLegacyDebug lintEinkDebug
.\gradlew.bat assembleStandardDebug assembleLegacyDebug assembleEinkDebug
.\gradlew.bat assembleEinkRelease
```

APK 按变体和构建类型输出到 `app/build/outputs/apk/<flavor>/<buildType>/`。Debug 默认使用调试签名；Release 启用了代码与资源压缩，未配置发布签名时产出 `*-unsigned.apk`，需签名才能安装。比较包体积时先区分 Debug/Release，并看 APK ZIP 条目是否压缩：历史构建中 Standard 的 DEX 原始大小更小，但未压缩存放，APK 反而更大。遇到启动崩溃，先确认 `adb devices -l` 和实际安装包名，复现后读取 `adb logcat -d -b crash`，优先看 `Caused by` 和首条应用栈帧。

在受限环境（例如沙箱内只允许写工程目录）里跑构建时，Gradle wrapper 默认往用户目录写 `.gradle` 会被拒绝，需先把 `GRADLE_USER_HOME` 指向工程内的 `.gradle-home`：

```powershell
$env:GRADLE_USER_HOME = (Resolve-Path .\.gradle-home).Path
```

## 验证记录与剩余风险

- 历史 JVM 抽查每档 30 道题，共 120 道，均通过唯一解检查；这不证明每道极限题都能达到目标给定数，也不代表低端设备耗时已验证。
- 新增 Eink 后，三版 Debug 构建和 Lint 均通过，Eink Release 构建通过。最后一轮没有连接设备或可用 AVD；这次整理文档未重新构建。
- 图标：三版 Debug 构建通过；用 `aapt2 dump resources` 与 `dump xmltree` 直接核对两个变体 APK 的编译产物，确认彩色版是白底 / `#E2E8FF` 内板 / `#6B82C9` 框线（2.4dp、1.6dp）/ 黑字，墨水屏版是白底 / 黑线（3dp、2dp），两版数字描边同为 0.5dp，覆盖确实生效；`ic_about_logo.xml` 在 standard / legacy / eink 三个 APK 中都已打进去。仍未在真机或模拟器上看过实际渲染。
- 图标已知风险：外框视觉宽 58dp，半对角约 41dp，超过 66dp 安全圆的半径 33dp，圆形遮罩会切掉四角；要完全避免需把外框缩到约 47dp（画布 43%）。此外矢量里的 `A` 圆弧命令由 Android `PathParser` 解析，只做过编译级验证。
- 优先补测 Android 5.x 安装与启动、32 位 ARM 设备、Android 17 的系统栏及窗口边距、Standard/Legacy 的设置换色与状态恢复。Eink 需在目标真机分别检查横竖屏、数字键和弹窗是否完整、标记小字可读性，以及连续操作时的残影；像素尺寸估算不能代替真机验证。
