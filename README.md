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

## 快速构建与测试

需要 JDK 17 或兼容版本与 Android SDK Platform 37.2（`platforms;android-37.2`）。项目使用 Gradle Wrapper 9.9.4 和 AGP 9.5.3，`targetSdk` 保持 37。

```powershell
# 三变体 Debug 包与 Eink Release 包
.\gradlew.bat assembleStandardDebug assembleLegacyDebug assembleEinkDebug
.\gradlew.bat assembleEinkRelease

# JVM 单元测试（25 条）与三变体 Lint
.\gradlew.bat testStandardDebugUnitTest
.\gradlew.bat lintStandardDebug lintLegacyDebug lintEinkDebug
```

- APK 输出至 `app/build/outputs/apk/<flavor>/<buildType>/`；未配置签名时 Release 产出 `*-unsigned.apk`。
- GitHub Actions 提供自动校验（[.github/workflows/verify.yml](.github/workflows/verify.yml)）与手动签名出包/发布 Release（[.github/workflows/build-apk.yml](.github/workflows/build-apk.yml)）。
- 详细的沙箱环境变量、签名 Secrets、Release 发布规则、真机 `MainActivityUiTest` 运行步骤见 [docs/WORKFLOW.md](docs/WORKFLOW.md)；真机与 HyperOS 调试踩坑见 [docs/LEARNINGS.md](docs/LEARNINGS.md)。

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

默认资源（`values/`）为英文，简体中文位于 [values-zh/strings.xml](app/src/main/res/values-zh/strings.xml)。新增语言只需新建对应 `values-<语言>/strings.xml` 并保持键集合与默认资源一致（详见 [docs/CONVENTIONS.md](docs/CONVENTIONS.md)）。

## 已知限制

- 真机验证覆盖了 `standard` 变体在 Android 17（API 37，arm64）深浅色外观与 instrumentation 套件，以及同机 `eink` 竖/横屏布局；Android 5.x、32 位 ARM、`legacy` 变体、真实墨水屏与真实平板仍待真机验证
- 极限难度的给定数目标为 24，有限次重试下仍可能达不到；给定数不等于解题技巧难度
- 图标外框在圆形遮罩下会被切掉四角（外框半对角约 41dp，超出 66dp 安全圆的半径）

## 文档

详细文档按主题拆分，总入口见 [AGENTS.md](AGENTS.md)：

- [docs/PROJECT.md](docs/PROJECT.md)：项目概览、变体架构、代码入口、大屏布局与应用图标
- [docs/CONVENTIONS.md](docs/CONVENTIONS.md)：开发规范、多语言约束与存档/UI 不变量
- [docs/WORKFLOW.md](docs/WORKFLOW.md)：本地构建、单测、lint、真机验证与 CI/Release 流程
- [docs/PROGRESS.md](docs/PROGRESS.md)：开发演进、代码审查整改、验证记录与待办
- [docs/LEARNINGS.md](docs/LEARNINGS.md)：真机调试、构建与 CI 踩坑记录及设计取舍

## 许可证

本项目采用 [MIT License](LICENSE) 开源许可证。
