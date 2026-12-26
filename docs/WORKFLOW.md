# 构建、测试与发布流程

## 构建环境

- Java 源码与字节码兼容级别均为 17。CI 使用 JDK 17，本地也可用 JDK 21 构建。
- 在 Android Studio 的 SDK Manager 中安装 Android SDK Platform 37.2，或运行 `sdkmanager "platforms;android-37.2"`。项目通过 `compileSdk = 37` 和 `compileSdkMinor = 2` 选择该平台，`targetSdk = 37`。
- 使用 AGP `9.5.3` 和 [Gradle Wrapper](../gradle/wrapper/gradle-wrapper.properties) `9.9.4`。升级 Wrapper 时同步更新 `distributionSha256Sum`，校验值见 [Gradle 官方校验和](https://gradle.org/release-checksums/)。
- 受限环境（如只允许写工程目录的沙箱）需先将 `GRADLE_USER_HOME` 指向工程内缓存目录：

```powershell
$env:GRADLE_USER_HOME = (Resolve-Path .\.gradle-home).Path
```

## 本地构建、单测与 Lint

在工程根目录执行（Linux/macOS 将 `.\gradlew.bat` 换为 `./gradlew`）：

```powershell
# JVM 单元测试（GameSessionTest 14 + GameStateTest 7 + SudokuTest 4，共 25 条）
.\gradlew.bat testStandardDebugUnitTest

# 静态检查（三个变体；当前预期 0 error，warning 计数为 standard 13 / legacy 4 / eink 4）
.\gradlew.bat lintStandardDebug lintLegacyDebug lintEinkDebug

# 三变体 Debug 包与 Eink Release 包
.\gradlew.bat assembleStandardDebug assembleLegacyDebug assembleEinkDebug
.\gradlew.bat assembleEinkRelease
```

- APK 输出目录：`app/build/outputs/apk/<flavor>/<buildType>/`。
- Debug 包默认使用调试签名；Release 包启用 R8 代码与资源压缩，未配置签名时产出 `*-unsigned.apk`（需签名后方可安装）。
- R8 混淆映射路径：`app/build/outputs/mapping/<flavor><BuildType>/mapping.txt`（如 `standardRelease`）。
- 使用 Android Studio *Generate Signed App Bundle / APK* 时，将 **Destination Folder** 指向 `app/build/outputs/apk/<flavor>/<buildType>` 或留空，避免在 `app/<flavor>/release/` 下产生不会被 `gradlew clean` 清理的冗余副本。

## 真机调试与 Instrumentation 测试

### 崩溃排查

先确认设备与实际安装包名，复现后读取崩溃日志（优先看 `Caused by` 与首条应用栈帧）：

```powershell
adb devices -l
adb logcat -d -b crash
```

### 运行 `MainActivityUiTest`

`MainActivityUiTest` 直接继承平台 `Instrumentation`（未引入 androidx.test），手动执行流程：

```powershell
# 1. 保持屏幕常亮并收起通知栏（熄屏会导致 waitForIdleSync 永久阻塞）
adb shell input keyevent KEYCODE_WAKEUP
adb shell svc power stayon true
adb shell cmd statusbar collapse

# 2. 构建并安装（测试包与被测包必须同签名）
.\gradlew.bat assembleStandardDebug assembleStandardDebugAndroidTest
adb install -r -t app\build\outputs\apk\androidTest\standard\debug\app-standard-debug-androidTest.apk

# 3. 使用测试类自身作为 runner
adb shell am instrument -w com.fmyron.sudoku.test/com.fmyron.sudoku.MainActivityUiTest
```

- MIUI/HyperOS 若报 `INSTALL_FAILED_USER_RESTRICTED`，将 APK 推至 `/data/local/tmp` 后执行 `adb shell pm install` 绕过安装确认弹窗。
- 切换应用语言做多语言验证：`adb shell cmd locale set-app-locales com.fmyron.sudoku --locales en-US`。

### 模拟平板与旋转验证

在普通手机上模拟 `sw800dp` 平板与横竖屏切换：

```powershell
adb shell wm size 1600x2560; adb shell wm density 320   # 等效 800dp 最小宽度
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1           # 1=横屏，0=竖屏
adb shell wm size reset; adb shell wm density reset     # 测完还原
```

### 产物资源核对（`aapt2`）

- 多语言校验：`aapt2 dump badging <apk>` 确认存在 `application-label`（英文）与 `application-label-zh`（中文）；`aapt2 dump resources` 确认字符串同时具备 `()` 与 `(zh)` 配置；`aapt2 dump strings` 核对资源表文案。
- 图标校验：`aapt2 dump resources` 与 `aapt2 dump xmltree` 核对彩色版/墨水屏版覆盖与 `ic_about_logo.xml` 是否打入各变体 APK。

## GitHub Actions

### 1. 自动验证（`verify.yml`）

[verify.yml](../.github/workflows/verify.yml) 在每次 `push` 和 PR 触发，执行单元测试、三变体 Debug 构建（含 instrumentation 测试包）与三变体 lint。

### 2. 手动出包与发布（`build-apk.yml`）

[build-apk.yml](../.github/workflows/build-apk.yml) 仅支持 `workflow_dispatch`，入参：

- `flavor`：`all` / `standard` / `legacy` / `eink`
- `build_type`：`both` / `debug` / `release`
- `publish_release`（布尔，默认 `false`）与 `release_tag`（留空默认 `v<version>`）

关键机制：

- **构建与命名**：一次 Gradle 调用构建全部选定任务，产物收进 `dist/` 并重命名为 `sudoku-v<version>-<flavor>-<type>.apk`（未签名 release 带 `-unsigned` 后缀）。版本号优先取同目录 `output-metadata.json` 并剥除 `-legacy` / `-eink` 后缀，缺失时由 `Resolve build info` 从 [app/build.gradle](../app/build.gradle) 兜底读取 `defaultConfig.versionName`。
- **自动签名**：配置齐 `KEYSTORE_BASE64`、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD` 四项仓库 Secrets 时，用最新 `build-tools` 的 `apksigner` 给 `*-release-unsigned.apk` 签名并去掉 `-unsigned` 后缀（删除原 unsigned 包）；缺项时仅告警并保留 unsigned 包。keystore 写入 `$RUNNER_TEMP` 并在 `always()` 步骤清理。
- **Artifacts 上传**：每个 APK 单独作为一个 artifact（保留 14 天，名称为 APK 去 `.apk`）；R8 的 `mapping.txt` 单独作为 artifact 留档，不写 `$GITHUB_STEP_SUMMARY`。
- **可选 Release 发布**：需 `permissions.contents: write`，仅挂签名后的 `*-release.apk`（不含 `mapping.txt` 与 `-unsigned` 包）。若 `dist/` 无已签名 `*-release.apk` 或 `build_type=debug` 且勾选发布，工作流直接报错退出。发布分支：
  - 同名 Release 已存在：`gh release upload --clobber`（重跑幂等）。
  - tag 已在远端但无 Release：`gh release create` **不带** `--target`（避免移动已有 tag）。
  - 两者均不存在：`gh release create --target $GITHUB_SHA` 固化在本次提交上，同时使用 `--notes` 与 `--generate-notes`。
- **运行环境**：Actions 使用 `actions/checkout@v7`、`actions/setup-java@v6`（`distribution: temurin`）、`actions/upload-artifact@v7`（均基于 node24）。两条工作流都在 `ubuntu-latest` 上尝试接受 SDK 许可并预装 `platforms;android-37.2`。许可已接受时，AGP 可以自动补装缺失的平台和 Build Tools。
