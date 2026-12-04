# 开发规范与架构约束

本文件列出必须遵守的约束与不变量；背后的踩坑原因与取舍见 [LEARNINGS.md](LEARNINGS.md)。

## 变体与模块边界

- **共享逻辑**：`standard`、`legacy`、`eink` 共用同一套棋局与界面代码，严禁为单个变体复制整个 `MainActivity`；外观与弹窗差异集中在各 flavor 的 `Chrome.java` 与 `res/`。
- **规则与界面解耦**：棋局状态与规则集中在纯 Java 类 [GameSession.java](../app/src/main/java/com/fmyron/sudoku/GameSession.java)，内部数组保持私有并通过只读访问器供 `BoardView` 与单元测试读取；`MainActivity` 只负责界面、后台生成调度、偏好与落盘恢复。
- **低版本 API 兼容**：`legacy` / `eink` 最低支持 API 21，窗口边距、系统栏图标与版本号读取须保留旧 API 分支。

## 多语言与资源约束

- **语言分层**：默认资源 [values/strings.xml](../app/src/main/res/values/strings.xml) 为英文，简体中文位于 [values-zh/strings.xml](../app/src/main/res/values-zh/strings.xml)。三变体共用同一份语言资源，Eink 不另做覆盖；`values-night/styles.xml` 仅含样式，无需语言副本。
- **键集合一致**：两套 `strings.xml` 的键集合须完全一致（当前各 29 项），新增文案双端同步补齐并用 lint `MissingTranslation` 校验。
- **禁止硬编码界面文字**：所有可见文案（含应用名、难度名、配色名及 `%1$s` 占位符文案）一律走资源引用，Java 源码与 UI 测试不写硬编码中文。
- **中文标点统一**：简体中文界面文案统一使用全角标点（逗号、问号、叹号、中文括号等）。
- **数组长度对齐**：`difficulty_names` 须与 `Sudoku.CLUES`（4 项）、`palette_names` 须与 `Pal.SEEDS`（6 项）保持顺序和数量一致（代码侧已做截断/补齐与越界兜底）。

## 存档、生成器与撤销栈不变量

- **单一恢复源**：棋局仅从 `SharedPreferences` 磁盘快照恢复；`onSaveInstanceState` 仅保存生成令牌三项（`generationLevel`、`generating`、`generationEpoch`）。无存档时首局难度取 Bundle 中的 `generationLevel`。
- **非阻塞落盘 + 同步兜底**：常规落盘 `saveGame()` 用 `apply()` 并标记 `savePending`，`onPause()` 中由 `flushGame()` 补一次 `commit()`；编码失败仅记日志不抛给 UI。
- **推导边界与集中编码**：`GameState` 的 `MIN_HEX` / `MAX_HEX`（838 / 2438）由常量推导并用单测锁定；撤销条目的编解码统一经 [GameState.java](../app/src/main/java/com/fmyron/sudoku/GameState.java) 的 `valueEntry` / `noteEntry` / `groupEntry` 及解析方法处理。
- **同宫自动清标记**：`fill()` 与 `hint()` 填入正确数字时清除同宫其他空格该数字的候选标记（填错不动标记），并与落子合并为一个撤销分组；范围仅限同宫，不含同行同列。
- **不得收紧 `GameState.valid()` 的三条合法状态**：允许 `cur` 存在冲突、允许已填格残留 `notes`、允许淘汰后分组条数大于剩余条数（由 `undo()` 截断兜底，原因见 [LEARNINGS.md](LEARNINGS.md)）。
- **撤销栈淘汰规则**：`push()` 丢弃栈底条目后须连带清理紧邻的孤立分组标记；`undo()` 对 `steps == 0` 返回 `false` 作为旧存档兜底。
- **生成器重试上限**：`Sudoku.generate()` 外层最多重试 `MAX_ATTEMPTS = 32` 轮，超限抛 `IllegalStateException`。

## UI 与生命周期规范

- **窗口与弹窗生命周期**：`getInsetsController()` 必须在 `setContentView` 之后获取并判空；`Chrome.dialog` / `Chrome.menu` 在 `show` 前向 `MainActivity.trackPopup()` 登记幂等 `dismiss`，在 `OnDismissListener` 中 `untrackPopup()`，`onDestroy` 统一收尾。
- **配色实例隔离**：`Pal` 色值字段为 Activity 级实例字段，由 `MainActivity` 注入 `BoardView` / `M3Switch`，构造前须通过 `requireInitialized()` 断言；仅 `SEEDS`、`dynamicSupported()`、`mix()` 保持静态。
- **自绘开关与菜单**：设置开关统一用 `M3Switch` 并保留 `@SuppressLint("ViewConstructor")`；Eink 菜单横向须保留 12dp 内边距（背景与原因见 [LEARNINGS.md](LEARNINGS.md)）。
- **棋盘与顶栏健壮性**：非墨水屏棋盘外框内缩半个线宽、`BoardView.onTouchEvent` 保留 `cell <= 0` 防护；顶栏标题单行尾部省略，操作按钮使用 `wrap_content` + 最小宽度（88dp / 64dp）。

## 仓库与环境卫生

- 不将开发机个人 SDK 绝对路径写入共享文档或版本库。
- 本地工具目录 `app-icons/`、Gradle 缓存 `.gradle-home` 与 Android Studio 签名副本 `app/*/release/` 不入库。
