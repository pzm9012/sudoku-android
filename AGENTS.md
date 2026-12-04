# AGENTS.md

本仓库为轻量、离线的 Android 数独应用（Java + 原生控件 + Canvas 自绘棋盘，含 `standard` / `legacy` / `eink` 三个变体）。当前配置与实现以源码和构建文件为准；以下文档按主题拆分，供协作与后续开发按需查阅。

## 文档索引

| 文档 | 内容范围 | 何时阅读 |
| --- | --- | --- |
| [docs/PROJECT.md](docs/PROJECT.md) | 产品目标、版本与三变体差异、代码入口、大屏布局与应用图标规范 | 熟悉项目结构、定位模块或调整布局/图标时 |
| [docs/CONVENTIONS.md](docs/CONVENTIONS.md) | 架构边界、多语言与资源约束、存档/撤销不变量、UI 与生命周期规范 | 改动业务逻辑、资源文件、弹窗或配色前 |
| [docs/WORKFLOW.md](docs/WORKFLOW.md) | 本地构建、单测、lint、真机/模拟平板验证、GitHub Actions 出包与发版 | 编译、测试、排查构建或维护 CI 时 |
| [docs/PROGRESS.md](docs/PROGRESS.md) | 开发演进、历次代码审查与整改、真机/历史验证记录、剩余风险与待办 | 了解历史上下文、当前验证边界与待办项时 |
| [docs/LEARNINGS.md](docs/LEARNINGS.md) | 真机/HyperOS、Android Studio/Gradle、CI/Release 踩坑与关键设计取舍 | 遇到环境/测试异常或修改既有边界逻辑前 |

## 开发守则速览

- **三变体共享逻辑**：`standard`、`legacy`、`eink` 共用棋局规则与主体界面，不要为单个变体复制整个 `MainActivity`。
- **多语言同步**：`app/src/main/res/values/strings.xml`（英文默认）与 `app/src/main/res/values-zh/strings.xml`（简体中文）键集合必须保持一致；Java 源码不写可见界面文案；中文界面标点使用全角。
- **数组长度对齐**：`difficulty_names` 对应 `Sudoku.CLUES`（4 项），`palette_names` 对应 `Pal.SEEDS`（6 项），顺序与数量须一致。
- **不破坏存档与撤销不变量**：`GameState.valid()` 刻意允许 `cur` 存在冲突、已填格残留 `notes` 以及裁剪后的分组条数大于剩余条数；改动前先看 [docs/CONVENTIONS.md](docs/CONVENTIONS.md) 与 [docs/LEARNINGS.md](docs/LEARNINGS.md)。
- **提交前校验**：本地变更尽量执行 `testStandardDebugUnitTest` 与三变体 `lint*Debug`；不要把本机 SDK 绝对路径、`app-icons/` 工具目录或 `app/*/release/` 签名副本提交入库。
- **文档同步**：改动版本、流程、约束、重要排错经验或完成新验证时，同步更新 `docs/` 下对应文档。
