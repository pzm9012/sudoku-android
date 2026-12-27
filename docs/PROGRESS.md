# 开发进度、验证记录与剩余风险

下文标注的测试结果均为开发期间的历史记录，不代表每个版本都已重新通过真机测试。

## 开发演进

1. **初版核心**：搭建原生界面、四档题目与后台生成逻辑（位掩码 + MRV 回溯，挖空计数最多两解，交付前唯一解与答案一致性复核）。
2. **主题与交互**：新游戏移至右上角并加放弃进度确认；加入提示标亮、九宫候选标记、浅色/深色/跟随系统及固定/Android 12+ 动态配色（默认靛蓝），菜单/设置/关于同步配色。
3. **启动崩溃修复与改包名**：在小米 Android 17 真机通过 `logcat -b crash` 修复 `DecorView` 尚未创建时调用 `getInsetsController()` 的空指针；改包名为 `com.fmyron.sudoku`（不覆盖旧 `app.sudoku`）。
4. **低版本兼容与分体**：最低版本下探到 API 21，拆出 `standard`（系统弹窗）与 `legacy`（自绘 Material 3 弹窗）；设置开关统一为自绘 `M3Switch`。
5. **Eink 变体**：面向 212 PPI / 1024×758 墨水屏推出纯白黑字高对比版，单框/双框/下划线分别表达选中/提示/错误，支持横屏侧栏并去除动画。
6. **矢量自适应图标**：将 3×3 格 + 对角线 4/9/2 构图重绘为彩色版与墨水屏版两套矢量自适应图标及关于页图标。
7. **第一轮代码审查与整改**：清理 `onSaveInstanceState` 死字段、存档改为 `apply()` + `onPause()` 同步兜底、快照边界改为推导常量、生成器加 `MAX_ATTEMPTS = 32` 上限、界面文字全量抽至 `strings.xml`、修复 Eink 菜单左右描边被行背景覆盖。
8. **多语言支持**：默认资源切为英文，简体中文移至 `values-zh`，应用名随系统语言切换；`MainActivityUiTest` 去除 12 处硬编码中文改按资源 ID 断言。
9. **填对自动清同宫标记**：`MainActivity.set()`（`fill()` / `hint()` 共用）填入正确数字自动清除同宫该数字候选标记，撤销栈引入分组标记支持一步整组回退。
10. **大屏布局与 CI 完善**：新增平板横屏左右半屏布局、480dp 棋盘上限、`ScrollView` 侧栏；补齐 `verify.yml` 与 `build-apk.yml`（含可选签名与发布 Release）。
11. **第二、三轮代码审查与整改**：抽离纯 Java `GameSession`、集中撤销编码于 `GameState`、解耦资源数组与 Java 常量、修复撤销栈淘汰导致的空撤销、统一登记并清理弹窗、将 `Pal` 改为 Activity 级实例、修正棋盘外框裁切与首帧除零防护、顶栏按钮自适应宽、墨水屏清单直设 `unspecified`。
12. **文案统一与文档重组**：统一简体中文界面标点为全角（完成提示、确认弹窗与设置提示）；将单一 `PROJECT_MEMORY.md` 拆分为根目录 [AGENTS.md](../AGENTS.md) 与 `docs/` 下五份专项文档，并精简 [README.md](../README.md) 的重复细节。

## 历次代码审查与整改摘要

### 第一轮（约 1200 行 Java 全量审查）

- 删除 `onSaveInstanceState` 中从未读回的 10 个棋局字段，仅留生成令牌 3 项。
- `saveGame()` 改 `apply()` + `onPause()` 同步 `commit()` 兜底。
- `GameState` 推导 `MIN_HEX`/`MAX_HEX`（838/2438）并补单测锁定。
- `Sudoku.generate()` 增加 32 轮上限（实测 140 次全在首轮成功）。
- 文案全抽至 `strings.xml`，消除 2 条 `SetTextI18n` lint；修复 Eink 菜单横向内边距缺失。

### 第二轮（2026-11-24）

- 解耦 `difficulty_names`/`palette_names` 与 Java 常量长度，按钮容器改为 `List<Button>`。
- 抽出可单测的纯 Java `GameSession`，`pick()` 改为水库采样；新增 `GameSessionTest` 13 条。
- 撤销编码集中至 `GameState`；新增 `.github/workflows/verify.yml`。
- 修复首局生成期间进程被杀后重开静默退回简单难度的问题；`MainActivityUiTest` 补充「填对清同宫标记 + 整组撤销」用例（仅编译验证）。
- **验证**：`testStandardDebugUnitTest` 24 条通过；lint 0 error（14 / 5 / 5 warning）；三变体 Debug、`assembleStandardDebugAndroidTest`、`assembleEinkRelease` 均通过。

### 第三轮（2026-11-27）

- 修复撤销栈满淘汰后孤立分组标记引起的「空撤销」，`push()` 连带清理孤立标记、`undo()` 加 `steps == 0` 兜底，新增单测 `evictedGroupedUndoLeavesNoPhantomNoOpStep` 并完成反向验证（还原修复即挂、恢复即过）。
- `Chrome.dialog`/`Chrome.menu` 4 处全部接入 `MainActivity.trackPopup()`/`untrackPopup()` 并在 `onDestroy` 收尾。
- `Pal` 色值字段改为实例并加 `requireInitialized()` 断言；`M3Switch` 标注 `@SuppressLint("ViewConstructor")`。
- 非墨水屏棋盘外框内缩半个线宽；`onTouchEvent` 增加 `cell <= 0` 防护。
- 顶栏标题单行省略，新游戏/取消按钮改 `wrap_content` + 最小宽；删除 `refreshGenerationUi()` 冗余循环；`eink` 变体清单直设 `screenOrientation="unspecified"`。
- **验证（无连接设备）**：`testStandardDebugUnitTest` 25 条全过（`GameSessionTest` 14、`GameStateTest` 7、`SudokuTest` 4）；三变体 Debug、`assembleEinkRelease`、`assembleStandardDebugAndroidTest` 构建成功；三变体 lint 0 error（14 / 5 / 5 warning）。

## 验证记录

### 真机验证（2026-11-23，Xiaomi 2509FPN0BC / Android 17 / API 37）

设备：`arm64-v8a`、1200×2608 @ 480dpi（1dp = 3px）、`zh-CN`、深色模式。被测包为 `standard` Debug（`versionCode 2` / `1.0.1`，提交 `c8ad09b`）。

- **基础功能**：启动无崩溃；中文界面、棋盘自绘与三类高亮、错数红显、撤销、九宫候选标记、提示标亮均正常。
- **持久化**：`am force-stop` 后重启，棋盘、已填数字、标记与标记模式原样恢复。
- **弹窗与关于页**：溢出菜单、设置开关（`input tap` 切换并触发色板变暗）、关于页图标与版本显示正常。
- **多语言**：`cmd locale set-app-locales ... en-US` 切英文后界面、设置弹窗与棋局恢复全部正常，无文字溢出。
- **Instrumentation**：`MainActivityUiTest` 全通过（`INSTRUMENTATION_CODE: -1`），覆盖建盘、触摸选格、填数/撤销/标记/提示、`finish()` 重启恢复、生成中取消、开关触控区与换主题 `recreate()`。
- **浅色模式**：`#FEF7FF` 背景、靛蓝主按钮、状态栏/导航栏浅底深色图标表现正常。
- **Eink 变体**（同机并装 `com.fmyron.sudoku.eink`）：竖屏与横屏侧栏布局、粗细线区分及菜单四边圆角黑框修复均已目视确认。
- **模拟平板（`wm size 1600x2560; wm density 320`）**：横屏 `w1280dp / h800dp` 下棋盘 960×960px（480dp）与难度行左半屏居中，右侧键区居中且四操作键完整可见；竖屏 `w800dp / h1280dp` 棋盘 480dp 居中；还原手机尺寸后仍保持竖屏锁定。原先 400dp 高手机横屏裁剪操作键的缺陷已由 `ScrollView` 修复。

### CI 与其他历史验证

- **GitHub Actions 实跑**：`verify.yml` 已在 `main` 多次 push 中验证通过；`build-apk.yml` 已于 2026-11-27 在 `d19f5b9` 上跑通 `all · release` 签名出包，仓库已发布 `v1.0.2` Release。
- **题库抽查**：JVM 每档抽查 30 题（共 120 题）均通过唯一解校验。
- **多语言与图标产物**：`aapt2` 核对三变体 APK 均含中英文 `application-label`、`locales: '--_--' 'zh'`、29 项键一致，以及彩色/墨水屏图标覆盖和 `ic_about_logo.xml`。
- **自动清标记**：早期经 2 万次随机操作及小容量（9）撤销仿真，后续已全部转入 `GameStateTest` 与 `GameSessionTest` 单测。
- **Gradle 9.9.3 升级**（2026-12-06）：wrapper 由 9.9.1 升到 9.9.3（wrapper jar、`gradlew`、`gradlew.bat` 一并重生成），AGP 仍 `9.5.2`，`compileSdk` / `targetSdk` 仍 37，源码无改动。验证：25 条单测、三变体 Debug、`assembleEinkRelease`、`assembleStandardDebugAndroidTest` 全部通过；lint 0 error，警告数由 14/5/5 降为 13/4/4（`AndroidGradlePluginVersion` 那条随之消失）。Gradle 仍提示存在“与 Gradle 10 不兼容”的弃用（`Configuration.setVisible`，来自 AGP 自身，Gradle 11 才移除），不影响当前版本。

- **构建工具与 SDK 升级**（2026-12-26）
  - Gradle Wrapper 升至 `9.9.4` 并固定发行包 SHA-256，AGP 升至 `9.5.3`。本地和两条 CI 工作流使用 Android SDK Platform 37.2。
  - 在 Windows 上用 JDK 21 重新执行全部 202 个选定任务。25 项单测、三变体 Debug、Eink 未签名 Release 和 Standard 测试 APK 构建均通过。三变体 lint 均为 0 错误，按 standard、legacy、eink 顺序分别有 13、4、4 条警告。仍有 `Configuration.setVisible` 弃用提示。
  - lint 模型确认编译平台为 `android-37.2`，Java 兼容级别为 17。用 `aapt` 核对 APK，三变体的 `targetSdk` 均为 37，`minSdk` 依次为 30、21、21。
  - 两条工作流均通过本地 YAML 解析和 SDK 安装步骤的 Bash 语法检查。本次未运行 GitHub Actions 或真机测试。

- **出题校验、同宫清标记与界面刷新**（2026-12-27）
  - 最终校验在计数时保存首个解，确认唯一后与原答案比较。同宫清标记复用 `setNotes()`，按原顺序记录撤销条目。出题成功、失败和取消共用界面刷新逻辑。
  - 四档难度各用 50 个固定种子对照改动前后的结果，200 组题目与答案、88,000 份逐步编码的棋局快照均一致。25 项单测通过，三变体 lint 均为 0 错误，警告数依次为 13、4、4。Standard 界面测试 APK 编译通过，当前无可用设备或模拟器，未运行界面测试。

- **版本更新至 1.0.3**（2026-12-27）将 `versionCode` 从 3 递增至 4。三个 Debug APK 构建通过，`aapt` 确认版本代码均为 4，版本名分别为 `1.0.3`、`1.0.3-legacy`、`1.0.3-eink`。三变体 lint 均为 0 错误。

## 剩余风险与待办

### 待验证项

- **硬件与变体覆盖**：Android 5.x、32 位 ARM 设备、`legacy` 变体尚未真机运行；Eink 尚未在真实墨水屏面板上验证残影、灰阶与刷新；平板布局尚未在真实平板上实测；启动器图标与墨水屏图标尚未真机目视确认。
- **最新改动目视与 UI 测试**：第三轮的棋盘外框内缩、顶栏按钮自适应宽、墨水屏真机旋转未目视复测；`MainActivityUiTest` 新增的 `testCorrectFillClearsSameBoxNotesAsOneUndoStep` 仅编译通过，尚未实跑。

### 已知限制与待评估改进

- **图标圆形遮罩裁角**：外框视觉宽 58dp（半对角约 41dp），超出 66dp 安全圆半径 33dp，圆形遮罩会切掉四角；彻底避免需缩至约 47dp（画布 43%）。矢量 `A` 圆弧命令目前仅编译级验证。
- **极限档给定数**：目标 24 在有限重试下仍可能达不到，且给定数不代表推理难度。
- **待评估重构**：三套生成取消计数（`generationEpoch`/`gen`/`myGenerationEpoch`）可合并为令牌对象；`M3Switch` 尚未做 RTL 镜像；`BoardView` 缺无障碍描述。
- **既有 lint warning（预期内）**：`standard` 13 条（`legacy`/`eink` 各 4 条），包括 `ObsoleteSdkInt` 9 条、`ClickableViewAccessibility` 1 条、`ViewConstructor` 1 条、`DiscouragedApi` 1 条（手机固定竖屏）、`DataExtractionRules` 1 条。
