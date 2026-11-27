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
7. 做了一轮代码审查并整改：删除 `onSaveInstanceState` 里从未被读回的棋局字段、存档改为 `apply()` + `onPause` 兜底、快照长度边界改为推导常量、生成器外层加重试上限、界面文字全部抽到 `strings.xml`；另修复 Eink 菜单左右描边被行背景盖住的问题。详见下文「代码审查与整改」。
8. 增加英文支持：默认资源改为英文，简体中文移到 `values-zh`，应用名称随系统语言切换（`Sudoku` / `数独`）。`MainActivityUiTest` 原先硬编码了 12 处中文界面文字，改为按资源 ID 取值，测试不再依赖设备语言。
9. 加入「填对自动清标记」：在 3×3 宫内填入正确数字后，同宫其他空格里该数字的候选标记自动消除；填错则一个标记都不动。实现放在 `MainActivity.set()`，`fill()` 与 `hint()` 共用。为此给撤销栈加了**分组标记**（`GameState.UNDO_GROUP + 条目数`，压在该组条目之上），使「落子 + 清若干标记」只占一步撤销；`GameState.valid()` 相应放行该标记。清除范围只限同宫（按需求原文），不含同行同列。
10. 第三轮整改：修掉撤销栈淘汰后可能出现的「空撤销」；弹窗改为统一登记、Activity 销毁时收尾；配色从进程级静态字段改成每个 Activity 一份实例并加初始化保护；棋盘外框内缩半个线宽；顶栏按钮宽度改为自适应；墨水屏清单直接 `unspecified`。详见下文「第三轮代码审查与整改」。

## 多语言

- 语言分层：`values/strings.xml` 是英文（默认回退），`values-zh/strings.xml` 是简体中文。系统语言为 `zh` 时取中文，其他语言一律英文。
- 应用名称也在资源里（`app_name`），所以启动器显示名会随语言变化；三个变体共用同一份语言资源，Eink 不另做覆盖。
- 两套文件的键集合必须一致（当前各 29 项，含 `difficulty_names`、`palette_names` 两个数组）。lint 的 `MissingTranslation` 会在缺译时报警，可作为校验手段。
- 界面文字一律走资源引用，Java 源码中不留可见中文。难度名数组顺序须与 `Sudoku.CLUES` 对齐，加语言时也要保持 4 项。
- `values-night/styles.xml` 只有样式、没有文字，不需要语言副本。
- 验证方式：`aapt2 dump badging` 确认出现 `application-label` 默认英文与 `application-label-zh` 中文两条；`aapt2 dump resources` 确认每个字符串条目同时带 `()` 与 `(zh)` 两种配置；`dump strings` 可见两套文案都在资源表内。

## 代码审查与整改

对全部 Java 源码（约 1200 行）做过一轮审查，结论是没有崩溃或算错类缺陷，问题集中在死代码、健壮性与规范。已完成以下整改：

1. **删除失效的 Bundle 状态写入**（原 `onSaveInstanceState` 同时写 `given/cur/sol/undo/notes/sel/hint/noteMode/solved/level`，但 `onCreate` 只从 SharedPreferences 恢复，全文没有任何 `getIntArray`）。现在只保留生成令牌三项：`generationLevel`、`generating`、`generationEpoch`；棋局恢复唯一来源是磁盘快照。
2. **存档改为非阻塞**：`saveGame()` 走 `apply()`，置 `savePending`；新增 `flushGame()` 在 `onPause()` 补一次同步 `commit()`，保证进程被回收后仍能恢复。写入前经 `snapshot()` 统一编码，编码失败记录日志而不抛给 UI。
3. **快照校验边界改为推导值**：`GameState` 新增 `UNDO_CAPACITY`、`HEADER_BYTES`、`BOARD_BYTES`、`CRC_BYTES`，`MIN_HEX`/`MAX_HEX` 由此算出（仍等于 838/2438），改格式不再静默失配；补测试锁定这两个字面值。
4. **生成器加上限**：`generate()` 外层由 `while (true)` 改为最多 `MAX_ATTEMPTS = 32` 轮，超限抛 `IllegalStateException`（调用方原本就捕获 `RuntimeException` 并显示「生成失败，请点击新游戏重试」）。实测 140 次生成全部第一轮成功，上限只用于兜底。
5. **界面文字全部抽到** [strings.xml](app/src/main/res/values/strings.xml)：难度与色板名改为 `string-array`，`Pal.NAMES` 已删除，`MainActivity` 改为从资源读取 `difficulty_names`；`SetTextI18n` 的 2 条 lint 已消除。带占位符的两处用 `%1$s`（`confirm_level_message`、`about_version`）。
6. **Eink 菜单左右边框回归**：`Chrome.menu()` 的行背景不透明（白/黑），原来上下各 8dp 内边距而横向为 0，行背景铺满宽度把弹层背景的左右描边盖住，只剩上下可见。现在横向也留 12dp（与圆角半径等宽），纵向维持 8dp。**已在真机上目视确认四边圆角黑框完整**（见「真机验证」）。

审查中未采纳的一条建议值得记录：原计划给 `cur` 增加「同行/列/宫不得重复」校验，实际查证后这是**错误**的——玩家填错必然产生冲突，`cur` 冲突是合法局面；同理 `set()` 填数字不清空 `notes[i]`，已填格上残留标记也合法。因此在 `valid()` 中留下注释说明这两项不能作为拒绝条件，并补测试 `acceptsLegalPlayStateWithConflictsAndLeftoverNotes` 锁住该行为。

未处理、留待单独评估的项：三套计数做取消（`generationEpoch`/`gen`/`myGenerationEpoch`，逻辑正确但可合并为令牌对象）、`M3Switch` 未做 RTL 镜像、`BoardView` 缺无障碍描述。lint 现存 14 条（standard；legacy/eink 各 5 条）：`ObsoleteSdkInt` 9 条（各变体 minSdk 分支，属预期）、`ClickableViewAccessibility` 1 条（`pressAnim` 的动画监听）、`ViewConstructor` 1 条、`DiscouragedApi` 1 条（固定竖屏，Android 16 起会被忽略）、`DataExtractionRules` 1 条、`AndroidGradlePluginVersion` 1 条（提示 Gradle 9.9.2 可用，当前仍固定 9.9.1）。

## 第二轮代码审查与整改

第二轮审查确认没有当前版本的功能性缺陷，重点整改了三项：

1. **资源数组与 Java 常量解耦**：`difficulty_names` 与 `Sudoku.CLUES`、`palette_names` 与 `Pal.SEEDS` 的条目数来自可翻译资源，长度不一致时旧代码会在 `gameBtns[17]` 或 `paletteNames[i]` 处数组越界。现在 `loadDifficultyNames()` 会截断/补齐并记录错误，色板按 `Math.min(Pal.SEEDS.length, paletteNames.length)` 显示，`Sudoku.generate()` 也拒绝超出范围的难度；按钮容器改成 `List<Button>`，不再依赖固定 17 格。
2. **棋局逻辑抽成可单测的 `GameSession`**：`given/cur/sol/notes`、撤销栈、选中格、标记模式与 `solved` 都集中到纯 Java 类；数组改为私有，`BoardView` 与测试通过只读访问器读取，`MainActivity` 只保留界面、生成调度与落盘。`pick()` 改为水库采样，不再每次分配 `int[81]`。新增 `GameSessionTest` 13 条，覆盖同宫清标记 + 整组撤销、分组存档往返、错误落子、清除保留隐藏标记、提示（选中格/无选中/满盘纠错）、改动判断、存档往返和撤销历史裁剪。
3. **撤销编码集中到 `GameState`**：新增 `valueEntry`/`noteEntry`/`groupEntry` 与对应解析方法，`GameState.valid()` 和 `GameSession` 共用，`MainActivity` 不再重复 `*10`、`*512`、`200`。新增 `.github/workflows/verify.yml`，push/PR 时跑单元测试、三变体 Debug 构建（含 instrumentation 测试包）与 lint。
4. **进程死亡后的首局难度**：`MainActivity.onCreate` 在没有存档时改用 Bundle 里最后选择的 `generationLevel`，避免首次生成过程中进程被杀、重开后静默退回简单难度。`MainActivityUiTest` 也补了一条「填对清同宫标记 + 一次撤销整组还原」的用例，但当前环境无设备，尚未实际运行。

## 第三轮代码审查与整改

第三轮审查确认没有功能缺陷，整改了下面这几处（改动集中在 `GameSession`、`Pal`、`MainActivity`、两个 flavor 的 `Chrome` 与 `BoardView`）。

1. **撤销栈淘汰导致的「空撤销」**：撤销栈满时 `push()` 原先只丢栈底一条。分组标记压在该组成员**之上**，成员被逐条挤掉后标记会变成孤儿；它落到栈顶时 `undo()` 会先 `undoN--`，再算出 `steps = min(组内条数, 剩余条数) = 0`，循环不执行却仍返回 true —— 界面表现为「撤销没反应」，但状态栏被清空、还多落一次盘。现在 `push()` 丢栈底条目后会**连带清理紧邻的孤立分组标记**（标记永远在成员之上，所以栈底出现标记就说明其成员已全部淘汰，连续丢弃是安全的）；`undo()` 再加一条 `steps == 0` 时返回 false 的兜底，该分支现在只对旧存档里的孤儿标记生效。组成员只被淘汰一部分时仍靠 `min(组内条数, 剩余条数)` 收窄，整组仍是一次回退。
2. **`GameState.valid()` 刻意不校验「分组标记条数 == 下方剩余条数」**：上面的淘汰场景会真实产生 `n > 下方条数` 的存档，加严会把正常存档判为损坏。这条不一致只能在 `undo()` 的 clamp 里兜，不要挪进校验。
3. **弹窗统一登记**：两个 flavor 的 `Chrome.dialog`／`Chrome.menu`（共 4 处）改在 show 前把「幂等 dismiss」登记到 `MainActivity.trackPopup()`，并在 `OnDismissListener` 里 `untrackPopup()`；`onDestroy` 统一收尾，避免 Activity 销毁（`finish()`／换主题 `recreate()`）时留下泄漏的对话框或弹窗窗口。打开新弹窗会先关掉上一个，这是有意的模态语义，已写在 Javadoc 里；standard 侧的 `Chrome.dialog` 顺带从 `builder.show()` 改成 `create()` + `show()`，否则没有注册监听器的时机。
4. **配色改为实例**：`Pal` 的色值字段从 `static` 改为实例字段，`MainActivity` 持有一份并注入 `BoardView`／`M3Switch`，不再有进程级可变全局态；`SEEDS`、`dynamicSupported()`、`mix()` 是纯常量／纯函数，刻意保持静态。新增 `initialized` 标记与 `requireInitialized()`，两个视图在构造时先断言已初始化，避免漏调 `init()` 时静默使用全 0（透明）颜色。`M3Switch` 构造签名因此变成 `(Context, Pal)`，会触发 lint `ViewConstructor` —— 已用 `@SuppressLint("ViewConstructor")` 标注（该视图只由代码创建，不存在 XML 膨胀路径），三个变体的 lint 计数因此维持在 14／5／5。
5. **棋盘外框不再被裁**：非墨水屏路径把 `i = 0`／`i = 9` 的线内缩半个线宽（`thick / 2`、`W - thick / 2`），外框不再贴着 View 边界被裁掉一半、视觉宽度与内部粗线一致（右侧与下侧因此比旧版看起来更粗，是有意的修正）。`onTouchEvent` 另加 `cell <= 0` 防护：首帧绘制前 `cell` 还是 0，除零会得到 NaN／无穷大，索引不可控。
6. **顶栏与按钮宽度自适应**：标题改为单行 + 尾部省略；「新游戏」「取消」从硬编码宽度改为 `wrap_content` + 最小宽度（88dp／64dp），长译文不再被截断。`refreshGenerationUi()` 删掉了重复的 `levelBtns` 使能循环——难度按钮本来就在 `gameBtns` 里，行为等价。
7. **墨水屏清单方向**：`eink` flavor 用 `manifestPlaceholders` 只覆盖 `screenOrientation` 为 `unspecified`（占位符按键合并，`gameConfigChanges` 不受影响，已核对合并产物），墨水屏首启不再「清单先锁竖屏、`onCreate` 再解开」那一跳；平板仍由 `onCreate` 解除锁定，因为清单属性不能按 `sw600dp` 分档。

验证（2026-11-27，无连接设备）：`testStandardDebugUnitTest` 25 条通过（`GameSessionTest` 14、`GameStateTest` 7、`SudokuTest` 4）；三变体 Debug、`assembleEinkRelease`、`assembleStandardDebugAndroidTest` 构建成功；三变体 lint 0 error / 14、5、5 warning。新用例 `evictedGroupedUndoLeavesNoPhantomNoOpStep` 做过反向验证：只把 `push()`／`undo()` 还原成修复前，该用例失败（`GameSessionTest` 14 条里 1 条失败），改回后全绿，说明它确实锁住了这个缺陷。**未验证**：边框内缩、顶栏按钮宽度、墨水屏真机旋转的目视效果（本轮没有连接设备），以及 `MainActivityUiTest` 未实跑。

## 当前构建版本

当前版本 `versionName = 1.0.2`、`versionCode = 3`（各变体另有 `-legacy` / `-eink` 后缀）。升版本时同时改 [app/build.gradle](app/build.gradle) 的这两个字段，`versionCode` 必须递增才能覆盖安装。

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
- [Android CI 工作流](.github/workflows/build-apk.yml)：手动触发，按变体与构建类型出 Debug/Release APK，可选签名。
- [MainActivity.java](app/src/main/java/com/fmyron/sudoku/MainActivity.java) 与 [GameSession.java](app/src/main/java/com/fmyron/sudoku/GameSession.java)：界面、棋局交互、后台生成、偏好和 Activity 重建时的状态恢复；纯 Java 的棋局规则在 `GameSession`。
- [BoardView.java](app/src/main/java/com/fmyron/sudoku/BoardView.java)：棋盘、自绘数字与候选标记、选中和提示反馈。
- [Sudoku.java](app/src/main/java/com/fmyron/sudoku/Sudoku.java)：生成器和唯一解校验。
- [Pal.java](app/src/main/java/com/fmyron/sudoku/Pal.java) 与 [M3Switch.java](app/src/main/java/com/fmyron/sudoku/M3Switch.java)：主题色板和共用开关。
- [Standard Chrome.java](app/src/standard/java/com/fmyron/sudoku/Chrome.java)、[Legacy Chrome.java](app/src/legacy/java/com/fmyron/sudoku/Chrome.java) 与 [Eink 资源](app/src/eink/res/values/app.xml)：各版菜单、弹窗和主题差异。
- 图标生成脚本 `app-icons/tools/gen_icon.ps1`（本地工具，不入库）、[彩色版前景](app/src/main/res/drawable/ic_launcher_foreground.xml) 与 [墨水屏版前景](app/src/eink/res/drawable/ic_launcher_foreground.xml)：启动图标；[关于页图标](app/src/main/res/drawable/ic_about_logo.xml) 由 [MainActivity.showAbout](app/src/main/java/com/fmyron/sudoku/MainActivity.java) 使用，详见「应用图标」。

## 构建与排查

当前配置：`compileSdk = 37`、`targetSdk = 37`、AGP `9.5.2`、[Gradle Wrapper](gradle/wrapper/gradle-wrapper.properties) `9.9.1`、Java 源码及目标级别 17。SDK 路径按开发机配置，不应把个人绝对路径写进共享文档或版本库。

在 Windows 工程根目录运行：

```powershell
.\gradlew.bat lintStandardDebug lintLegacyDebug lintEinkDebug
.\gradlew.bat assembleStandardDebug assembleLegacyDebug assembleEinkDebug
.\gradlew.bat assembleEinkRelease
```

APK 按变体和构建类型输出到 `app/build/outputs/apk/<flavor>/<buildType>/`。Debug 默认使用调试签名；Release 启用了代码与资源压缩，未配置发布签名时产出 `*-unsigned.apk`，需签名才能安装。比较包体积时先区分 Debug/Release，并看 APK ZIP 条目是否压缩：历史构建中 Standard 的 DEX 原始大小更小，但未压缩存放，APK 反而更大。遇到启动崩溃，先确认 `adb devices -l` 和实际安装包名，复现后读取 `adb logcat -d -b crash`，优先看 `Caused by` 和首条应用栈帧。

### GitHub Actions 手动出包

[build-apk.yml](.github/workflows/build-apk.yml) 只有 `workflow_dispatch`，入参是变体（`all`/`standard`/`legacy`/`eink`）与构建类型（`both`/`debug`/`release`）。选完之后脚本拼出 `assemble<Flavor><Type>` 任务列表，一次 Gradle 调用构建全部目标；产物从 `app/build/outputs/apk/*/*/*.apk` 收进 `dist/` 并改名为 `sudoku-v<version>-<flavor>-<type>.apk`，未签名的 release 产物此时带 `-unsigned` 后缀。

- 上传：每个 APK 单独一个 artifact（14 天），artifact 名与 APK 同名去 `.apk`，下载即「一个 zip 装一个安装包」。`upload-artifact` 是 action 不能在 shell 里循环调用，所以 `Resolve APK names` 步骤按 `dist/` 实际内容算出 `standard_debug` … `eink_release` 六个输出，再由 6 个带 `if: steps.names.outputs.X != ''` 的上传步骤各传一个；`dist/` 为空则步骤直接报错退出。
- 版本号：`Resolve build info` 步骤用 `sed` 从 [app/build.gradle](app/build.gradle) 取 `defaultConfig.versionName`（只匹配 `versionName =`，不会误取 `versionNameSuffix`），供命名兜底使用；单个 APK 的文件名则读同目录的 `output-metadata.json`（`jq -r '.elements[0].versionName'`），拿不到才回退默认版本。`legacy`/`eink` 的 `versionName` 带 `-legacy`/`-eink` 后缀，文件名里 flavor 已体现，故命名时剥掉该后缀，三者都显示 `-v1.0.2`。
- 签名：仓库 secrets 里配 `KEYSTORE_BASE64`、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD` 四项齐全时，用最新 `build-tools` 的 `apksigner` 给 release 的 unsigned 产物签名，输出名去掉 `-unsigned`（签名包即 `sudoku-v<version>-<flavor>-release.apk`，与 AGP「只在未签名产物上加后缀」的习惯一致）并删掉未签名那份；缺任一项只告警，保留 unsigned。keystore 落在 `$RUNNER_TEMP` 并在 `always()` 步骤里删除。
  - **坑**：待签名的 glob 必须在改命名规则时同步检查。版本号夹在中间那版要用 `*-release-*-unsigned.apk`；现在版本号在最前，回到 `*-release-unsigned.apk`。glob 匹配不到时不会报错，会「没有待签名的 APK」静默跳过。
  - **坑**：`Resolve APK names` 必须放在签名步骤之后，否则拿到的是 unsigned 名字。
- Action 版本：`actions/checkout@v7`、`actions/setup-java@v6`、`actions/upload-artifact@v7`，均为 node24 运行时，用于消除 Node.js 20 弃用警告（旧版 checkout v4 / setup-java v4 / upload-artifact v4 都是 node20）。v7/v6 都是 ESM 重写版，输入参数与用法未变；`setup-java` v6 需要 `distribution: temurin` 这类新式发行版名，且默认不再注册 Java problem matcher。
- SDK：`ubuntu-latest` 自带 SDK，工作流先 `sdkmanager --licenses` 并尝试补装 `platforms;android-37`，缺失的 build-tools 交给 AGP 自动下载。
- 不跑单元测试与 lint，只出包；不写 `$GITHUB_STEP_SUMMARY`（原来的汇总表已移除）；R8 的 `mapping.txt` 单独作为 artifact 留档。
- 发布到 Release（可选）：`workflow_dispatch` 多了 `publish_release`（布尔，默认 false）与 `release_tag`（字符串，留空用 `v<version>`）。写 Release/tag 需要 `contents: write`，故 `permissions.contents` 由 `read` 改成 `write`；工作流只在 dispatch 下运行，暴露面有限。发布步骤用 runner 自带的 `gh`，分三种情况：
  - 同名 Release 已存在 → `gh release upload --clobber`，重跑幂等；
  - tag 已在远端但没有 Release → `gh release create` **不带** `--target`（带了 gh 会试图移动 tag），先用 `git ls-remote --exit-code --tags origin refs/tags/<tag>` 判断；
  - 两者都不存在 → 带 `--target $GITHUB_SHA`，把 tag 固化在本次构建的提交上。
  - `--generate-notes` 与 `--notes` 可以同时用，官方文档明确 `--notes` 会前置到自动生成的说明之前。
  - **取舍**：Release 只挂 APK；`app/build/outputs/mapping/*/mapping.txt` 仍只作为 artifact 保留 14 天。早期实现曾把 mapping 一起挂到 Release，但三个变体的文件同名会撞名（需按父目录改名 `mapping-<variant>.txt`），按「只发安装包」的要求已去掉。
  - **坑**：`dist/` 里没有 `*-release.apk`（只有 `-release-unsigned.apk`）时直接报错退出，不发空壳 Release；这同时是「忘了配签名 secrets」的兜底。签名包不带后缀，发布 glob 用 `*-release.apk` 才能把 unsigned 排除在外。
  - **坑**：Release 开启「不可变发布」后资产不可改，`--clobber` 会失败。
  - **坑**：`gh release create` 是「建 draft → 传资产 → 发布」三步，中途被 `concurrency` 取消会留下草稿 Release。恢复时用 `gh release edit <tag> --draft=false` 提为正式版，或删掉重跑。

### Android Studio 签名向导会多留一份 APK

用 *Build → Generate Signed App Bundle / APK* 签名时，向导最后的 **Destination Folder** 默认是 `<module>/<flavor>/<buildType>/`，即 `app/standard/release/`、`app/legacy/release/`、`app/eink/release/`，与 Gradle 的输出目录 `app/build/outputs/apk/<flavor>/<buildType>/` 是两个独立位置。向导会先让 AGP 在 `build/outputs` 构建，再把 APK、`mapping.txt`、`output-metadata.json` 一并复制到 Destination Folder，所以两处会各出现一份、内容与时间戳完全相同（一次构建两次落盘，不是构建了两遍）。

这个目录结构容易被误读成“`app/standard` 也是源码目录”。清理时注意：`gradlew clean` 只删 `app/build/`，**不会**动这些副本，它们会一直留旧文件；`.gitignore` 的 `app/*/release/` 已挡住，不会入库。工程里已删除这三处残留目录，以后签名时把 Destination Folder 指向 `app/build/outputs/apk/<flavor>/<buildType>` 或留空，就只会有一份产物。R8 的 `mapping.txt` 在 Gradle 侧的实际路径是 `app/build/outputs/mapping/<flavor><BuildType>/mapping.txt`（如 `standardRelease`），不是 `mapping/<flavor>/release/`。

在受限环境（例如沙箱内只允许写工程目录）里跑构建时，Gradle wrapper 默认往用户目录写 `.gradle` 会被拒绝，需先把 `GRADLE_USER_HOME` 指向工程内的 `.gradle-home`：

```powershell
$env:GRADLE_USER_HOME = (Resolve-Path .\.gradle-home).Path
```

## 验证记录与剩余风险

### 真机验证（2026-11-23，Xiaomi 2509FPN0BC / Android 17 / API 37）

设备信息：`arm64-v8a`、1200×2608 @ 480dpi（1dp = 3px）、系统语言 `zh-CN`、系统深色模式。被测包为 `standard` Debug、`versionCode 2` / `versionName 1.0.1`，源码对应 `c8ad09b`（含自动清标记与 CI 改动）。

已确认可用：

- 启动无崩溃；`logcat -b crash` 中与本包无关的条目均属其他应用。
- 中文界面完整：标题「数独」、「新游戏」、「简单/中等/困难/极限」、「撤销/清除/标记/提示」，数字键 1–9 齐全。
- 棋盘自绘正确；选中格、同行同列同宫关联格、同值格三种高亮均正常。
- 落子：填入错误数字显示为红色；撤销可正确回退（数字消失）。
- 标记模式：按钮高亮，候选数字以 0.24×格宽小字显示在格内对应九宫位置。
- 提示：填入正确答案并用提示底色标出该格。
- 持久化：`am force-stop` 后重启，棋盘、已填数字、标记与标记模式均原样恢复，未重新生成题目——验证了 `apply()` + `onPause` 兜底提交这条路径。
- 弹窗：溢出菜单（设置/关于）正常；关于页图标（3×3 格 + 对角线 4/9/2、靛蓝框、浅靛蓝内板）渲染正常，版本显示「版本 1.0.1 (2)」。
- 多语言：用 `cmd locale set-app-locales com.fmyron.sudoku --locales en-US` 切到英文后重启，界面变为 Sudoku / New game / Easy / Medium / Hard / Extreme / Undo / Erase / Notes / Hint / Menu；设置对话框为 Settings / Theme / System / Light / Dark / Color / Use system color / CANCEL / OK，六个色板圆点正常，无文字溢出。英文下棋局状态同样正确恢复。
- **Instrumentation 套件完整通过**：`am instrument -w com.fmyron.sudoku.test/com.fmyron.sudoku.MainActivityUiTest` 返回 `All MainActivity UI instrumentation checks passed.`（`INSTRUMENTATION_CODE: -1`）。覆盖建盘与控件、真实触摸选格、填数/撤销/标记/提示、`finish()` 后重启的进度与撤销恢复、生成中取消、设置开关的触控区尺寸与语义、换主题后 `recreate()` 的应用。为了让它在 HyperOS 上跑通，测试代码本身做了两处改动，见「真机调试踩到的问题」第 3、4 条。
- 设置里的开关：手动 `adb shell input tap` 点击中心可从关切到开，且开启后色板圆点按预期变暗（`dyn` 生效路径）。
- **浅色模式**：系统切到浅色后界面正确——白底 `#FEF7FF`、深色标题与棋盘数字、靛蓝实心「新游戏」按钮、`#D9E0FF` 数字键、描边操作键；状态栏白底深色图标、导航栏白底，`Pal.init` 的 `night` 分支与 `applySystemBars` 都按预期工作。
- **Eink 变体**（装在同一台手机上验证，包名 `com.fmyron.sudoku.eink` 可并存）：
  - 竖屏：纯白背景、黑字与黑框线，四档难度、数字键一行 9 个、撤销/清除/标记/提示齐全，棋盘粗线（3dp 框线、2dp 分隔）与细线区分明显。
  - 横屏：`sideKeys` 侧栏布局生效——棋盘在左、数字键按 3×3 排在右侧面板、操作键 2×2 也在右侧。
  - **菜单边框修复得到真机确认**：弹出菜单的四边圆角黑框完整，不再出现「左右描边被行背景盖住」。

### 大屏布局（1.0.1 之后新增）

横屏侧栏的触发条件是 `横屏 && (墨水屏 || 最小宽度 >= 600dp)`；棋盘的尺寸上限只对平板生效（`sw >= 600dp`），墨水屏与手机维持原样。

- **左右各占半屏**：左半屏竖向排列「难度分段 + 棋盘」，右半屏放「状态行 + 数字九宫格 + 操作键」，两组各自在半屏内居中。数字键 3 列 × 3 行，操作键 2 列 × 2 行。平板侧栏宽 264dp，墨水屏沿用 `min(216, max(136, 屏宽/3))`。
- **难度行跟着棋盘走**：原先难度分段占满整行；横屏时移进左半屏、棋盘上方，宽度与棋盘上限一致并居中，避免四个按钮被拉成一长条。
- **棋盘边长上限 480dp（仅平板）**：`BoardView.setMaxSize(px)` 在 `onMeasure` 里把 `min(可用宽, 可用高)` 再夹一次上限。平板上棋盘原本会被撑满——横屏时按高度铺满（模拟 800dp 高时装满约 690dp）、竖屏时按屏宽铺满（800dp 宽时接近整屏），比右侧键盘大出一截，两半屏明显头重脚轻。夹到 480dp 后：横屏棋盘 960px（=480dp）、难度行同步收窄到 480dp 与之左右对齐；竖屏棋盘也收到 480dp 并水平居中。上限传 0 表示不限制，手机与墨水屏都传 0，行为与之前完全一致。
- **侧栏可滚动**：侧栏内容约需 300dp。窗口高度不足时（例如手机横屏只有约 192dp 可用）多余部分会被父容器裁掉、按钮直接消失，所以套了一层 `ScrollView`（`fillViewport`）。放得下时布局与不加容器完全一致，放不下时能滚动到。
- **方向策略**：清单仍写 `screenOrientation="portrait"`（`eink` 变体由 `manifestPlaceholders` 覆盖为 `unspecified`），手机启动即竖屏、不会有旋转闪烁；`MainActivity.onCreate` 在 `pal.eink || smallestScreenWidthDp >= 600` 时调用 `setRequestedOrientation(UNSPECIFIED)` 解除锁定，让平板跟随设备旋转（墨水屏已在清单里放开，这次调用对它已成冗余，但平板仍需它——清单属性不能按 `sw600dp` 分档）。同时 `configChanges` 去掉了 `orientation|screenSize`，旋转会重建 Activity，由 `buildUi` 重新选择布局（原先带着这两项时旋转不重建，侧栏布局永远不会出现）。

验证方式（这台设备本身是 400dp 宽的手机，用显示覆盖模拟平板）：

```powershell
adb shell wm size 1600x2560; adb shell wm density 320   # 最小宽度 800dp,等效平板
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1           # 横屏;改 0 看竖屏
adb shell wm size reset; adb shell wm density reset     # 测完还原
```

模拟 `sw800dp` 实测：横屏 `w1280dp / h800dp` 下棋盘 `960×960px`、难度行与棋盘在左半屏居中，数字键与操作键在右半屏居中（面板中心 1904px，右半屏中心同为 1904px），四个操作键完整可见；竖屏 `w800dp / h1280dp` 下棋盘同为 `960×960px` 并水平居中，顶部难度行仍占满整行。说明平板已不再被锁竖屏。还原屏幕尺寸后用 `user_rotation=1` 强制横屏，应用仍保持 `w400dp h869dp` 竖屏，手机侧的锁定没有被破坏。

### 之前的横屏裁剪缺陷已修复

上一轮记录的「400dp 高手机横屏时右侧控制栏裁掉撤销/清除/标记/提示」已由上述 `ScrollView` 解决：同样条件下滚动面板后，四个按钮的 bounds 从被截断的 36px 高恢复为完整的 144px 高并全部可点击。目标墨水屏设备横屏约 572dp 高，内容本来就放得下，加容器后布局不变。

未验证：

- Eink 在**真实墨水屏面板**上的表现（残影、灰阶、刷新）——这台是普通 LCD 手机，只能验证布局与配色逻辑。
- 平板布局在真实平板设备上的表现：本次是用 `wm size` / `wm density` 覆盖把手机模拟成 `sw800dp` 验证的，没有真机平板；墨水屏横屏同样只在模拟尺寸下看过（目标设备横屏约 572dp 高，按内容高度推算放得下）。
- `legacy` 变体的真机运行（只跑过构建与单测）。

### 真机调试踩到的问题

1. **签名不一致会导致 instrumentation 直接失败**。设备上原先的 1.0.1 是 `CN=FoxMyron` 的 release 证书签的，而 Gradle 构建用 `~/.android/debug.keystore`（`CN=Android Debug`），两者 SHA-256 不同。表现有两层：`adb install -r` 报 `INSTALL_FAILED_UPDATE_INCOMPATIBLE`；强行装上测试包后 `am instrument` 报 `does not have a signature matching the target`。解决方式是卸载后改装 debug 签名版本，代价是丢掉设备上的存档。**注意**：`FoxMyron` 那份 keystore 在磁盘上没找到，重装签名版前需要先卸载当前 debug 版。
2. **MIUI/HyperOS 会拦截 adb 安装**，报 `INSTALL_FAILED_USER_RESTRICTED: Install canceled by user`。绕开方式是把 APK 推到 `/data/local/tmp` 再 `pm install`，不需要在手机上点「允许安装」。
3. **屏幕熄屏或被通知栏遮挡会让测试静默卡住**。测试依赖 `waitForIdleSync()` 与窗口焦点；熄屏后 `mCurrentFocus` 变成 `NotificationShade`，任务表现为长时间无输出、既不报错也不结束。跑前先 `input keyevent KEYCODE_WAKEUP`、`svc power stayon true`、`cmd statusbar collapse`，并让手机别自动锁屏。
4. **`am instrument` 的 runner 类名不是默认值**。本项目的 `MainActivityUiTest` 直接继承平台 `Instrumentation`，必须用 `am instrument -w com.fmyron.sudoku.test/com.fmyron.sudoku.MainActivityUiTest`，用 `android.app.Instrumentation` 会报 `INSTRUMENTATION_FAILED`。
5. **HyperOS 的后台应用冻结 + 后台启动拦截会让 `Instrumentation.startActivitySync()` 永久阻塞**（本轮最主要的坑）。症状很隐蔽：`am instrument` 无任何输出、进程不崩溃、桌面在前台、`dumpsys activity processes` 里该进程仍挂着 `mInstr=ActiveInstrumentation`、`curProcState=4`。根因是被测进程处于后台时，系统会丢弃「应用自己拉起 Activity」的请求，而 `startActivitySync` 没有超时。
   - 先试过 `dumpsys deviceidle whitelist +com.fmyron.sudoku` 与 `appops set ... RUN_ANY_IN_BACKGROUND allow`，**都不足以绕过**——这两项解决的是冻结与后台运行，而拦住的是后台启动 Activity（BAL）本身。
   - 最终改测试代码解决：`launchActivity()` 不再用 `startActivitySync`，改为用 `getUiAutomation().executeShellCommand("am start ...")` 以 shell uid 启动，再轮询 `latestActivity` 等 Activity 就绪。Activity 仍建在被测进程里，`Instrumentation.callActivityOnCreate` 照常回调，所以 `latestActivity` 依然能被拿到。改动只影响测试，不影响应用。
6. **UiAutomation 注入的触摸对对话框窗口不生效**（同一套代码对 Activity 窗口是有效的——棋盘选格那步能过）。表现为设置里 `tapScreen(switch 中心)` 后开关状态不变，报 `Center touch should toggle the switch`；但同一坐标用 `adb shell input tap` 真实触摸可以正常切换，说明是注入通道的问题，不是应用缺陷。测试已改为验证 48dp 触控区尺寸 + 用 `ACTION_CLICK` 确认开关语义，并在代码注释里写明原因。
7. **`build/reports/problems/problems-report.html` 被 Android Studio 锁住会让构建失败**，报 `AccessDeniedException`，即使所有编译任务都是 UP-TO-DATE。加 `-Dorg.gradle.problems.report=false` 可绕过（该文件也删不掉，需关掉持有它的进程）。
8. **Android Studio 的 Gradle daemon 与本机构建抢文件监视器**，偶发 `FileWatcherTimeoutException: Starting the watcher timed out`。加 `-Dorg.gradle.vfs.watch=false` 规避。
9. `gradlew clean` 会删掉 `app/build` 里的调试签名中间产物，紧接着的第一次构建常在 `validateSigning*` 上失败，**原样重跑一次即可成功**（已观察到三次，每次都是同样的任务、同样的重试即过）。

### 历史验证

- 历史 JVM 抽查每档 30 道题，共 120 道，均通过唯一解检查；这不证明每道极限题都能达到目标给定数，也不代表低端设备耗时已验证。
- 代码审查整改后：8 条单元测试（`GameStateTest` 5 条、`SudokuTest` 3 条，加入自动清标记后又补 1 条，现为 9 条）在三个变体上全部通过，`assembleDebug`（Standard/Legacy/Eink）、`assembleStandardDebugAndroidTest`、`lintStandardDebug` 均成功。新增测试含 `acceptsLegalPlayStateWithConflictsAndLeftoverNotes` 与 `encodedLengthStaysWithinAcceptedBounds`。
- 第二轮整改后（2026-11-24）：`testStandardDebugUnitTest` 共 24 条通过（`GameSessionTest` 13、`GameStateTest` 7、`SudokuTest` 4）；`lintStandardDebug` 0 error / 14 warning，`lintLegacyDebug` 与 `lintEinkDebug` 各 0 error / 5 warning；三变体 Debug APK、`assembleStandardDebugAndroidTest` 与 `assembleEinkRelease` 构建成功（新增的自动清标记 instrumentation 用例只做了编译，尚未运行）。`verify.yml` 尚未在 GitHub 上实际触发。
- 多语言：`clean` 后三版 Debug 构建、单元测试、`assembleStandardDebugAndroidTest`、`lintStandardDebug` 均通过，lint 未新增 `MissingTranslation`（仍 14 条）。用 `aapt2` 核对三版 APK 均为 `application-label: Sudoku` + `application-label-zh: 数独`，`locales: '--_--' 'zh'`；`values` 与 `values-zh` 键集合比对完全一致（29 项）。英文界面后续已在真机上目视确认，见上文「真机验证」。
- 新增 Eink 后，三版 Debug 构建和 Lint 均通过，Eink Release 构建通过。最后一轮没有连接设备或可用 AVD；这次整理文档未重新构建。
- 图标：三版 Debug 构建通过；用 `aapt2 dump resources` 与 `dump xmltree` 直接核对两个变体 APK 的编译产物，确认彩色版是白底 / `#E2E8FF` 内板 / `#6B82C9` 框线（2.4dp、1.6dp）/ 黑字，墨水屏版是白底 / 黑线（3dp、2dp），两版数字描边同为 0.5dp，覆盖确实生效；`ic_about_logo.xml` 在 standard / legacy / eink 三个 APK 中都已打进去。**关于页那份图标已在真机上确认渲染正确**（见上文「真机验证」）；启动器图标与墨水屏图标仍未目视确认。
- 图标已知风险：外框视觉宽 58dp，半对角约 41dp，超过 66dp 安全圆的半径 33dp，圆形遮罩会切掉四角；要完全避免需把外框缩到约 47dp（画布 43%）。此外矢量里的 `A` 圆弧命令由 Android `PathParser` 解析，只做过编译级验证。
- 仍需补测：Android 5.x 安装与启动、32 位 ARM 设备、`legacy` 变体真机运行；eink 在真实墨水屏面板上的残影与灰阶、以及目标设备（横屏约 572dp 高）下侧栏是否完整。像素尺寸估算不能代替真机验证。
- 「填对自动清标记」当时在没有 JDK/SDK 的环境里只做了代码走查与逻辑仿真（按 Java 代码等价移植到脚本，随机 2 万次「落子／改标记／清除 + 单步撤销」，校验撤销后 `cur` 与 `notes` 与操作前完全一致；另用极小撤销容量（9）跑 2 万次，确认裁剪历史时不越界）。**后续已补齐编译与单测**：`GameStateTest` 的 `acceptsGroupedUndoMarker` 与实际代码一起在三个变体上运行通过；第二轮把逻辑搬进 `GameSession` 后，`GameSessionTest` 的 `correctFillClearsSameBoxNotesAndUndoRestoresGroupAsOneStep` 与 `groupedUndoSurvivesSnapshotRoundTrip` 覆盖「同宫清标记 + 一次撤销整体还原」及该分组经过存档往返后的还原，另补了两条 `pick()`/满盘纠错测试，当前共 24 条用例。`MainActivityUiTest` 新增 `testCorrectFillClearsSameBoxNotesAsOneUndoStep` 走真实点击路径，但当前环境没有设备，**该用例只编译通过，尚未实际运行**。
- `build-apk.yml` 在 GitHub 上还没跑过。本地做过的验证：用 YAML 解析器确认结构（触发方式、`flavor`/`build_type` 两个 choice 入参、`publish_release`/`release_tag`、17 个步骤与 `if` 条件、7 处 `upload-artifact`）；把「任务名生成」「产物收集改名」「APK 名解析」「空目录判定」四段 shell 抽出来在 bash 里跑过（`all/both` 展开为 6 个任务、6 个 APK 全部映射到正确组合、debug / release / 已签名 / 空目录四种场景符合预期、`nullglob` 下空数组不触发 `set -e` 退出）。签名步骤原先只按文档写参数，后来用本地临时生成的 PKCS12 keystore 实跑 `apksigner sign` + `verify` 验证：standard（minSdk 30）得到 v3-only，legacy（minSdk 21）得到 v1+v2+v3，符合 apksigner 按 APK 内 `minSdkVersion` 自动选签名方案的行为，签完的包不需要再 `zipalign`。改名加版本号那轮仿真抓到一处回归——签名 glob 会匹配不到而不报错、静默跳过签名，说明改命名规则后必须同步核对 glob；把版本号移到最前时 glob 改回 `*-release-unsigned.apk` 并复验（release 命中 3 个、debug 产物不被误判）。签名包去后缀那轮把 12 个可能产物名重新过了映射仿真：每个名字唯一命中 `standard_debug` … `eink_release` 之一，发布 glob `*-release.apk` 恰好命中 3 个签名包并排除 3 个 `-unsigned`。最近两轮（Release 发布、去掉 `-signed`）只做了 YAML 解析与逐行复核——本机 Git bash 在沙箱里起不来（`couldn't create signal pipe`），没能跑 `bash -n`，第一次真实运行仍需在 GitHub 上确认。
