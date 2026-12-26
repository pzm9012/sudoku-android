# 踩坑记录与设计取舍

## 真机调试与 HyperOS

1. **签名不一致导致 instrumentation 直接失败**
   - 曾出现设备已装 `CN=FoxMyron` release 签名包，而 Gradle 构建使用 `~/.android/debug.keystore`（`CN=Android Debug`），导致 `adb install -r` 报 `INSTALL_FAILED_UPDATE_INCOMPATIBLE`，强装测试包后 `am instrument` 报 `does not have a signature matching the target`。
   - 处理：卸载旧包后改装 debug 签名包（会丢失设备本地存档）。注：旧 `FoxMyron` keystore 未在磁盘找到，重装发布签名版前需先卸载 debug 版。
2. **MIUI / HyperOS 拦截 `adb install`**
   - 报 `INSTALL_FAILED_USER_RESTRICTED: Install canceled by user`。
   - 绕过：先 `adb push` 到 `/data/local/tmp`，再 `adb shell pm install`，无需在手机端手动点确认。
3. **熄屏或通知栏遮挡导致测试静默卡死**
   - `MainActivityUiTest` 依赖 `waitForIdleSync()` 与窗口焦点；熄屏后 `mCurrentFocus` 变为 `NotificationShade`，任务无输出且永不结束。
   - 处理：跑测试前先唤醒亮屏、开启常亮并收起通知栏（见 [WORKFLOW.md](WORKFLOW.md)）。
4. **`am instrument` 的 runner 类名不是默认值**
   - `MainActivityUiTest` 直接继承 `android.app.Instrumentation`，必须指定 `com.fmyron.sudoku.test/com.fmyron.sudoku.MainActivityUiTest`，用默认 `android.app.Instrumentation` 会报 `INSTRUMENTATION_FAILED`。
5. **HyperOS 后台启动拦截（BAL）令 `Instrumentation.startActivitySync()` 永久阻塞**
   - 症状：`am instrument` 无输出不崩溃，桌面在前台，`dumpsys activity processes` 显示 `mInstr=ActiveInstrumentation`、`curProcState=4`。
   - 无效尝试：`dumpsys deviceidle whitelist` 与 `appops set ... RUN_ANY_IN_BACKGROUND allow` 均无法绕过，因为被拦的是后台拉起 Activity（BAL）而非冻结。
   - 最终方案：测试内改用 `getUiAutomation().executeShellCommand("am start ...")` 以 shell uid 启动，再轮询 `latestActivity` 等待就绪（`callActivityOnCreate` 照常触发）。
6. **UiAutomation 注入触摸对对话框窗口不生效**
   - 同一套注入代码在 Activity 窗口（棋盘选格）正常，但在设置对话框里点击 `M3Switch` 中心无效，而 `adb shell input tap` 真实触摸正常。
   - 处理：测试改为断言 48dp 触控区尺寸 + 无障碍 `ACTION_CLICK` 验证开关切换语义。

## Android Studio 与 Gradle 构建

1. **签名向导会在 `app/<flavor>/release/` 留冗余副本**
   - *Generate Signed App Bundle / APK* 默认 Destination Folder 为 `<module>/<flavor>/<buildType>/`，会把 `app/build/outputs/` 下的 APK、`mapping.txt`、`output-metadata.json` 再复制一份（一次构建两次落盘）。
   - 该目录容易被误认为源码目录，且 `gradlew clean` **不会**清理它。`.gitignore` 已用 `app/*/release/` 挡住；签名时应将 Destination Folder 改回 `app/build/outputs/apk/<flavor>/<buildType>` 或留空。
2. **`problems-report.html` 被 Android Studio 锁住**
   - 即使所有任务都是 `UP-TO-DATE` 也会报 `AccessDeniedException`。构建时加 `-Dorg.gradle.problems.report=false` 绕过（彻底删除需先关闭持有进程）。
3. **文件监视器争用超时**
   - Android Studio 的 Gradle daemon 与命令行构建偶发 `FileWatcherTimeoutException: Starting the watcher timed out`，加 `-Dorg.gradle.vfs.watch=false` 规避。
4. **`gradlew clean` 后首编 `validateSigning*` 偶发失败**
   - `clean` 删掉调试签名中间产物后首次构建易在 `validateSigning*` 失败，原样重跑一次即可通过（已复现三次）。
5. **比较包体积需区分是否压缩**
   - 历史构建中 `standard` 的原始 DEX 更小，但因 APK ZIP 条目未压缩存放，最终 APK 体积反而更大；比较包体时需先区分 Debug/Release 及 ZIP 压缩方式。
6. **minor SDK（37.1 / 37.2）不能作为 `targetSdk`**
   - `targetSdk = 37.2` **不报错**，却被 Groovy 悄悄截断成 37（以为升了其实没升）；`targetSdkVersion "37.2"` 则明确报 `'37.2' is not a valid API level.`。官方规定 minor SDK 不可被 target 或 require，其行为变更不由 `targetSdkVersion` 门控，`SDK_INT` 也仍是 37。
   - 项目用 `compileSdk = 37` 和 `compileSdkMinor = 2` 编译到 `android-37.2`。调用 37.2 新增 API 时，先判断 `SDK_INT >= 36`，再比较 `Build.VERSION.SDK_INT_FULL` 与 `Build.VERSION_CODES_FULL.CINNAMON_BUN_2`。参见 [Android 版本配置说明](https://developer.android.com/studio/publish/versioning)。
   - 编译平台升级时，同时核对 `verify.yml` 和 `build-apk.yml` 的 SDK 预装包名。当前两者均为 `platforms;android-37.2`。

## GitHub Actions 与 Release 发布

1. **改命名规则必须同步核对签名 glob**
   - 曾将版本号夹在文件名中间时，旧 glob 匹配不到 `*-release-unsigned.apk`，导致签名步骤不报错却静默跳过。当前版本号在最前，签名 glob 固定为 `*-release-unsigned.apk`，发布 glob 为 `*-release.apk`（可天然排除 unsigned）。
2. **步骤顺序约束**
   - `Resolve APK names` 必须位于签名步骤之后，否则产物名会停留在 `-unsigned` 版本。
3. **无已签名包不发空壳 Release**
   - `dist/` 中没有 `*-release.apk` 时直接报错退出，防止忘记配置签名 Secrets 时误发仅含 unsigned 包或空资产的 Release。
4. **Tag 与 Draft 边界**
   - 远端已存在 tag 但无 Release 时，`gh release create` **不能**带 `--target`（否则会尝试移动 tag）；需先用 `git ls-remote --exit-code --tags origin refs/tags/<tag>` 检测。
   - Release 若开启不可变发布，`--clobber` 会失败。
   - `gh release create` 分为建 draft → 传资产 → 发布三步，若中途被 `concurrency` 取消会留下草稿，需用 `gh release edit <tag> --draft=false` 转正或删除重跑。
5. **`mapping.txt` 不随 Release 发布**
   - 三个变体的 `mapping.txt` 同名会冲突（若发 Release 需改名），且按「只发安装包」需求，将其保留在 14 天 artifact 中即可。
6. **Node 24 Action 升级注意点**
   - 升到 `checkout@v7` / `setup-java@v6` / `upload-artifact@v7` 消除了 Node 20 弃用警告；`setup-java@v6` 要求使用 `distribution: temurin` 这类新发行版名，且默认不再注册 Java problem matcher。

## 架构与实现设计取舍

1. **启动闪退 `getInsetsController()` 空指针**
   - 窗口尚未建立 `DecorView` 时调用 `getInsetsController()` 会在 `PhoneWindow` 内抛 NPE；必须放在 `setContentView` 之后并判空。
2. **为什么 `GameState.valid()` 不收紧三项校验**
   - `cur` 冲突（玩家填错）、已填格残留 `notes`（清除数字可恢复原标记）、以及撤销栈淘汰后分组条数大于剩余条数，都是正常游玩必然产生的合法状态；强行收紧会把有效存档误判为损坏。对应边界由 `GameSession.undo()` 兜底并由单元测试锁死。
3. **Eink 菜单左右描边消失的根因**
   - 行背景是不透明白/黑色，先前横向 padding 为 0，导致行背景铺满宽度把弹层背景的左右圆角描边盖住；横向补齐 12dp（与圆角半径等宽）后解决。
4. **图标配色与单色层取舍**
   - 曾试过灰蓝底 `#7F899A` + 深灰格 `#4C5460` + 白字及 `#636B78` 格线（1.7:1 几乎看不清），最终改用与默认靛蓝主题同源的白底 + 浅靛蓝内板 + 纯黑数字（约 18:1）。自适应图标的 `monochrome` 层刻意不铺内板，避免系统主题着色时糊成实心方块。
5. **为何改用自绘 `M3Switch`**
   - 系统 `Switch` 会依据滑块 drawable 的内边距重算轨道宽度导致视觉错位，故统一改为自绘 `M3Switch`。
