# 数独 · Android

轻量、离线的 Android 数独应用。使用 Java 与系统控件实现，棋盘用 Canvas 自绘，不打包原生库、不按 ABI 拆包，面向弱 CPU 与小内存设备。

同一套游戏逻辑构建出三个变体：常规版、Legacy 版（下探到 Android 5.0）和 Eink 版（电子墨水屏）。

## 功能

- 简单、中等、困难、极限四档难度，给定数目标分别为 40 / 32 / 28 / 24；不设计时
- 数字键盘、撤销、清除、候选标记（按 1–9 映射到格内九宫位置）、提示、新游戏
- 在 3×3 宫内填入正确数字时，该数字在其他格的候选标记自动消失；填错则标记原样保留，撤销可整组回退
- 开局含唯一解与答案一致性复核；放弃当前进度前会请求确认
- 深浅模式支持浅色、深色、跟随系统；配色可固定，Android 12 及以上还可跟随系统动态取色
- 菜单、设置、关于跟随当前配色
- 界面文字支持简体中文与英文，跟随系统语言切换，应用名称也随之改变
- 平板横屏：左右各占半屏，左半屏放难度与棋盘，右半屏放九宫格数字键与操作键；平板竖屏把棋盘边长限制在 480dp，避免在高分辨率屏幕上撑满整屏
- Eink 版：纯白背景、黑色文字，选中／提示／错误分别用单框、双框、下划线表示；横屏把数字键放在棋盘右侧，竖屏放在下方；关闭按键缩放、水波纹和窗口动画

## 变体

| Flavor | 最低系统 | 应用 ID | 外观与差异 |
| --- | --- | --- | --- |
| `standard` | Android 11 / API 30 | `com.fmyron.sudoku` | 系统对话框、单选控件及列表弹窗，应用色板参与着色 |
| `legacy` | Android 5.0 / API 21 | `com.fmyron.sudoku` | 自绘 Material 3 风格的弹窗、菜单和分段控件；版本名带 `-legacy` 后缀 |
| `eink` | Android 5.0 / API 21 | `com.fmyron.sudoku.eink` | 黑白高对比，复用 Legacy 的弹窗代码；版本名带 `-eink` 后缀 |

`standard` 与 `legacy` 包名相同，不能并装；`eink` 可以与其中任一版本并装。

## 构建

需要 JDK 17 与 Android SDK（`compileSdk` / `targetSdk` 37）。Gradle Wrapper 固定 9.9.1，AGP 9.5.2。

```powershell
# 三个变体的 Debug 包
.\gradlew.bat assembleStandardDebug assembleLegacyDebug assembleEinkDebug

# 墨水屏 Release（启用代码与资源压缩）
.\gradlew.bat assembleEinkRelease
```

APK 输出到 `app/build/outputs/apk/<flavor>/<buildType>/`。未配置发布签名时 Release 产出 `*-unsigned.apk`，需要签名后才能安装。

> 在沙箱或只允许写工程目录的环境里，Gradle 默认写 `%USERPROFILE%\.gradle` 会被拒绝，需先把 `GRADLE_USER_HOME` 指向工程内的 `.gradle-home`：
>
> ```powershell
> $env:GRADLE_USER_HOME = (Resolve-Path .\.gradle-home).Path
> ```

### 在 GitHub Actions 上手动出包

[.github/workflows/build-apk.yml](.github/workflows/build-apk.yml) 只能手动触发（`workflow_dispatch`）：在仓库的 Actions 页面选 *Build APK* → *Run workflow*，再选变体（`all` / `standard` / `legacy` / `eink`）和构建类型（`both` / `debug` / `release`）。跑完在本次运行的 Artifacts 里下载，保留 14 天。

每个 APK 单独作为一个 artifact，artifact 名与 APK 同名（去掉 `.apk`），下载得到的就是一个只含该安装包的 zip。

产物名格式为 `sudoku-v<version>-<flavor>-<type>.apk`（如 `sudoku-v1.0.2-standard-release.apk`）。版本号取自该变体构建时生成的 `output-metadata.json`，所以 `legacy` / `eink` 的 `1.0.2-legacy` 之类后缀会被剥掉，三个变体统一显示主版本号。

Release 默认无签名，产物带 `-unsigned` 后缀（`sudoku-v1.0.2-standard-release-unsigned.apk`）、不能直接安装。在仓库 Secrets 里配好下面四项后，工作流会用 `apksigner` 签名并把这个后缀去掉——签名包就是不带后缀的正常名字 `sudoku-v1.0.2-standard-release.apk`；同时把 R8 的 `mapping.txt` 单独存档：

| Secret | 内容 |
| --- | --- |
| `KEYSTORE_BASE64` | keystore 文件的 base64，如 `base64 -w0 release.jks` |
| `KEYSTORE_PASSWORD` | keystore 口令 |
| `KEY_ALIAS` | 密钥别名 |
| `KEY_PASSWORD` | 密钥口令 |

### 可选：发布到 GitHub Release

勾选 `publish_release`（`build_type` 需含 `release`）后，工作流会额外建一个 GitHub Release，把签名后的 APK 挂成资产（只发 APK；R8 的 `mapping.txt` 不进 Release，仍只作为 artifact 保留 14 天）：

- tag 默认 `v<version>`（取 `defaultConfig.versionName`），也可以在 `release_tag` 里指定；
- 同名 Release 已存在时覆盖上传资产，重跑不会失败；tag 已在远端但还没有 Release 时复用该 tag，不会移动它；
- `dist/` 里没有已签名的 `*-release.apk`（此时只剩 `*-release-unsigned.apk`）时该步骤直接报错，不会发一个只含 unsigned 包的 Release —— 这也是「忘了配签名 secrets」的兜底告警；
- `publish_release` 与 `build_type=debug` 的组合会在构建前的 `Resolve build info` 步骤报错退出，避免跑完却没有 Release；
- 资产里只有 `sudoku-v<version>-<flavor>-release.apk`，不含 mapping、unsigned 包或其他中间物。

Release 是长期归档，适合发版（artifact 只保留 14 天）。同一 tag 分多次发布（如先 `standard` 后 `eink`）建议串行，并发时可能有一方创建失败，重跑即可。

## 测试与静态检查

```powershell
# JVM 单元测试（GameSessionTest 14 + GameStateTest 7 + SudokuTest 4，共 25 条）
.\gradlew.bat testStandardDebugUnitTest

# 静态检查（三个变体）
.\gradlew.bat lintStandardDebug lintLegacyDebug lintEinkDebug
```

[.github/workflows/verify.yml](.github/workflows/verify.yml) 会在每次 `push` 和 PR 时跑单元测试、三变体 Debug 构建（含 instrumentation 测试包）与 lint；出包仍由手动触发的 `build-apk.yml` 负责。

`app/src/androidTest` 下还有一条 `MainActivityUiTest`，需要连接设备或 AVD 才能运行。这个测试直接继承平台 `Instrumentation`，没有引入 androidx.test，所以 Gradle 的 `connected*AndroidTest` 任务不一定能接管，也可以手动跑：

```powershell
# 测试包与被测包必须同一签名,否则 am instrument 会报 signature matching 失败
.\gradlew.bat assembleStandardDebugAndroidTest
adb install -r -t app\build\outputs\apk\androidTest\standard\debug\app-standard-debug-androidTest.apk

# runner 用测试类自己的类名,不是 android.app.Instrumentation
adb shell am instrument -w com.fmyron.sudoku.test/com.fmyron.sudoku.MainActivityUiTest
```

跑之前先让屏幕保持常亮（`adb shell svc power stayon true`）。熄屏后界面焦点会转到通知栏，测试会卡在 `waitForIdleSync()` 上。小米/HyperOS 设备若报 `INSTALL_FAILED_USER_RESTRICTED`，把 APK 推到 `/data/local/tmp` 再 `pm install` 可绕过安装确认界面。套件中也包含「填入正确数字后同宫候选标记被清除、一次撤销整组还原」的用例；当前开发环境没有设备，这条新用例只做了编译验证。

注意 `MainActivityUiTest` 内部用 `UiAutomation` 的 shell 命令启动 Activity，而不是 `Instrumentation.startActivitySync`：国产 ROM（实测 HyperOS / Android 17）会拦截应用在后台自己拉起 Activity，而 `startActivitySync` 没有超时，会导致测试永久挂起且没有任何输出。同理，设置里那个自绘开关的状态切换断言用的是无障碍 `ACTION_CLICK`，因为向对话框窗口注入触摸在 HyperOS 上不生效（真实触摸是正常的）。这两处的取舍都写在代码注释里。更多踩坑记录见 [PROJECT_MEMORY.md](PROJECT_MEMORY.md) 的「真机调试踩到的问题」。

## 代码结构

- [app/build.gradle](app/build.gradle)：版本、包 ID、三个变体、最低 API、Eink 源集
- [GameSession.java](app/src/main/java/com/fmyron/sudoku/GameSession.java)：纯 Java 的棋局状态与规则（落子、标记、提示、撤销、改动判断），可直接 JVM 单测
- [MainActivity.java](app/src/main/java/com/fmyron/sudoku/MainActivity.java)：界面、生成调度、偏好与落盘恢复
- [BoardView.java](app/src/main/java/com/fmyron/sudoku/BoardView.java)：棋盘、自绘数字与候选标记、选中与提示反馈；数据从 `GameSession` 读取
- [GameState.java](app/src/main/java/com/fmyron/sudoku/GameState.java)：版本化存档、CRC 校验与撤销条目的统一编解码
- [Sudoku.java](app/src/main/java/com/fmyron/sudoku/Sudoku.java)：题目生成与唯一解校验
- [Pal.java](app/src/main/java/com/fmyron/sudoku/Pal.java)、[M3Switch.java](app/src/main/java/com/fmyron/sudoku/M3Switch.java)：色板与共用开关
- `app/src/standard`、`app/src/legacy` 的 `Chrome.java` 与 `app/src/eink/res`：各变体的菜单、弹窗和主题差异

## 多语言

默认资源（`values/`）是英文，简体中文放在 [values-zh/strings.xml](app/src/main/res/values-zh/strings.xml)。系统语言为中文时使用中文，其余语言回退到英文。新增语言只需新建对应的 `values-<语言>/strings.xml`，无需改代码，也无需在 `build.gradle` 里声明 `resConfigs`。

界面文字全部通过资源引用（包括难度名与配色名，均为 `string-array`），Java 代码里没有可见的中文常量。新增 UI 文字时请同时补 `values/` 与 `values-zh/`，两边的键集合要保持一致，否则 lint 会报 `MissingTranslation`。`difficulty_names` 与 `palette_names` 的条目数必须分别和 `Sudoku.CLUES`、`Pal.SEEDS` 一致；长度异常时应用会截断/补齐并写错误日志，不会因数组越界崩溃，但仍应保持顺序和数量正确。

## 应用图标

图标是矢量自适应图标，没有位图依赖（API 21–25 的回退位图除外）。两套配色共用同一份几何：

- 彩色版：白底、浅靛蓝细框、浅靛蓝内板、黑色数字
- 墨水屏版：白底、纯黑框线与数字

「关于」对话框使用按外框裁切的 `drawable/ic_about_logo.xml`。所有图标都以 VectorDrawable 形式入库（彩色版在 `app/src/main/res`，墨水屏版在 `app/src/eink/res`），构建时不需要额外工具。

图标是用矢量脚本生成的：几何与配色写成常量，字形轮廓取自 DejaVu Sans 的贝塞尔路径（该字体的 Bitstream Vera 衍生许可允许嵌入）。生成脚本与概念图属于本地工具，不在仓库内；需要重画时改脚本常量后重跑，输出覆盖上述 drawable、`mipmap-anydpi-v26` 自适应图标、5 组密度回退位图和预览图。

## 已知限制

- 真机验证覆盖了 `standard` 变体在 Android 17（API 37，arm64）深色与浅色两种外观、以及 instrumentation 套件全通过；`eink` 变体也在同一台手机上验证了竖屏与横屏布局。Android 5.x、32 位 ARM、`legacy` 变体仍未在真机看过
- Eink 在真实墨水屏面板上的表现（残影、灰阶、刷新）待测，目前只在普通 LCD 手机上验证过布局与配色
- 平板布局是在 400dp 宽的手机上用 `wm size` / `wm density` 覆盖模拟 `sw800dp` 验证的，没有真实平板设备；墨水屏横屏同样只在模拟屏尺寸下看过
- 极限难度的给定数目标为 24，有限次重试下仍可能达不到；给定数不等于解题技巧难度
- 图标外框在圆形遮罩下会被切掉四角（外框半对角约 41dp，超出 66dp 安全圆的半径）
- Android 16 起系统会忽略固定屏幕方向，但目前只对 `sw600dp` 及以上的大屏生效；`standard`／`legacy` 手机侧仍由清单锁竖屏，平板在 `onCreate` 里解除锁定；`eink` 清单直接是 `unspecified`，不再需要「先锁竖屏、再在 `onCreate` 解开」
- 未声明开源许可证

## 文档

更详细的开发记录、构建排查、配色决策与验证记录见 [PROJECT_MEMORY.md](PROJECT_MEMORY.md)。
