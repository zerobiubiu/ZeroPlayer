# 启动图标更换为「分光棱镜」（浅色与夜间双模式）

状态：已执行（1.4.1 / 10401）。影响范围：`app` 启动图标资源（普通、圆形、浅色、夜间与 Android 13+ 单色主题层）、[`LauncherIconInstrumentedTest`](../../app/src/androidTest/java/com/privateplayer/media/LauncherIconInstrumentedTest.kt)、离线生成器 [`tools/render-launcher-icon.cjs`](../../tools/render-launcher-icon.cjs)、仓库矢量/预览资产及 [`README.md`](../../README.md)。不改动播放器逻辑、数据库、存储布局、签名配置或 `libplayer.so`。

## 背景

既有 1.3.0 矢量启动图标沿用早期深紫底与白色立体丝带 `0` 的设计。本次根据用户选定的全新「分光棱镜 · Cinema Prism」方案进行整体重塑，并按 Android 资源限定符同时提供浅色主题与夜间（暗色）模式两套原生自适应图标：

- **浅色主题**：冷月薰衣草瓷底（`#F7F5FD → #EBE5F8 → #DCD3F0`）+ 深墨紫 / 冷靛紫 / 影院琥珀金三瓣分光棱镜；
- **夜间模式**：黑曜暗底（`#1A1828 → #11101A → #0A0910`，中心叠 `#5B4BCE` 24% 微晕）+ 雪白冰瓷 / 电光靛紫 / 影院琥珀金三瓣分光棱镜；
- **Android 13+ 单色主题层**：复用同一组三瓣几何路径（彼此间隔 `2.4dp` 互不重叠，中央自然留出零点三角暗腔），直接以 `#FFFFFFFF` 填充以供系统动态着色。

## 方案

1. **纯解析几何原生矢量**：所有三瓣棱镜路径由 `tools/render-launcher-icon.cjs` 按 120° 旋转对称与切线圆角直接推导生成（外接圆半径 `31.0dp`、光学中心 `(51.2, 54.0)`、带厚 `13.2dp`、激光缝隙 `2.4dp`，外尖圆角 `3.2dp`、内切圆角 `1.8dp`），所有几何点严格位于 `108×108dp` 自适应画布的 `r ≤ 33dp` 安全圆内，不依赖 SVG 滤镜或固定密度位图。
2. **双模式资源配置**：
   - `mipmap-anydpi-v26/ic_launcher.xml` 与 `ic_launcher_round.xml` 的 `<background>` 改为引用 `@drawable/ic_launcher_background`，由系统按 `uiMode` 自动解析 `drawable/`（浅色）或 `drawable-night/`（夜间）的 `VectorDrawable` 背景与前景层；
   - 移除 `values/colors.xml` 中不再被引用的 `ic_launcher_background` 纯色定义，避免引入 Lint `UnusedResources` 警告。
3. **测试与仓库展示**：
   - 扩展 [`LauncherIconInstrumentedTest`](../../app/src/androidTest/java/com/privateplayer/media/LauncherIconInstrumentedTest.kt)，通过 `createConfigurationContext` 同时校验 `UI_MODE_NIGHT_NO` 与 `UI_MODE_NIGHT_YES` 下的普通/圆形一致性、背景明度、前景可见像素与单色剪影一致性；
   - 同步更新 `docs/assets/zeroplayer-icon.svg`、`zeroplayer-icon-dark.svg`、`zeroplayer-icon.png`、`zeroplayer-launcher.png`、`zeroplayer-launcher-dark.png`，并在 `README.md` 使用 `<picture>` 自动适配深浅页面主题。
   - 按项目版本规则递增默认版本至 `1.4.1`（`versionCode = 10401`），同步更新 [`docs/CHANGELOG.md`](../CHANGELOG.md)。

## 实施（改动文件清单）

| 文件 | 变更 |
|---|---|
| `tools/render-launcher-icon.cjs` | 重写为分光棱镜解析几何生成器，导出浅色/夜间背景与前景、单色层及双模式 SVG |
| `app/src/main/res/drawable/ic_launcher_background.xml` | 新增，浅色冷月薰衣草瓷底 108dp `VectorDrawable` |
| `app/src/main/res/drawable/ic_launcher_foreground.xml` | 替换，浅色三瓣分光棱镜前景 108dp `VectorDrawable` |
| `app/src/main/res/drawable-night/ic_launcher_background.xml` | 新增，夜间黑曜暗底 108dp `VectorDrawable` |
| `app/src/main/res/drawable-night/ic_launcher_foreground.xml` | 新增，夜间三瓣分光棱镜前景 108dp `VectorDrawable` |
| `app/src/main/res/drawable/ic_launcher_monochrome.xml` | 替换，三瓣分光棱镜单色主题层 108dp `VectorDrawable` |
| `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`、`ic_launcher_round.xml` | 背景层指向 `@drawable/ic_launcher_background` |
| `app/src/main/res/values/colors.xml` | 移除不再使用的 `ic_launcher_background` 纯色项 |
| `app/src/androidTest/java/com/privateplayer/media/LauncherIconInstrumentedTest.kt` | 扩展为同时验证浅色与夜间配置下的自适应图标与单色层 |
| `app/build.gradle.kts`、`docs/CHANGELOG.md` | 默认版本升至 `1.4.1`（`10401`）并补充版本条目 |
| `docs/assets/zeroplayer-icon.svg`、`zeroplayer-icon-dark.svg`、`zeroplayer-icon.png`、`zeroplayer-launcher.png`、`zeroplayer-launcher-dark.png`、`README.md` | 更新双模式矢量原稿、512px 预览图与自适配顶部徽标 |
| `docs/changes/0042-cinema-prism-launcher-icon.md`、`docs/README.md` | 新增本次变更记录并登记索引 |

## 执行验证记录

### 执行环境

- Windows x64；Android Studio JBR（JDK 21）；Android SDK Platform 37 / Build-Tools 36.0.0；Node.js `v26.13.1`；本机发行签名配置 `keystore.properties`（未入库）。

### 验证命令

```powershell
node tools/render-launcher-icon.cjs
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat --offline --console=plain '-Pandroid.builder.sdkDownload=false' testDebugUnitTest lintDebug :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease
apksigner.bat verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk
aapt2.exe dump badging app/build/outputs/apk/release/app-release.apk
aapt2.exe dump resources app/build/outputs/apk/release/app-release.apk
```

### 实际输出

- **Gradle 构建与测试**：`BUILD SUCCESSFUL in 34s`（1,271 项任务：60 执行、4 缓存、1,207 最新）。
- **JVM 单元测试**：32 份 JUnit XML 共 **187 项，185 通过、2 跳过（Windows 符号链接条件）、0 失败、0 错误**。
- **全模块静态检查（`lintDebug`）**：14 个模块合计 **0 error、14 warning**（与 `0039` 基线完全一致，无新增警告）。
- **正式 Release APK**：`app/build/outputs/apk/release/app-release.apk`，体积 **45,114,517 字节**，SHA-256 `c9051b410655f7ef7e8db69a66c952135c67634d46023ad4d67ea446af8ef455`。
- **签名与包身份门禁**：`apksigner` 校验通过（`Verifies`，v2 签名，唯一签名者 `CN=ZeroPlayer, O=ZeroPlayer, C=CN`，证书 SHA-256 `d18d02ab458741b3b9cda763ff8c7771988cd6378681ac7777e8b71d0e1358cb`）；`aapt2 dump badging` 确认 `com.privateplayer.media`、`versionCode='10401'`、`versionName='1.4.1'`、`native-code: 'arm64-v8a'`、无 `application-debuggable`。
- **编译资源核对**：`aapt2 dump resources` 确认 APK 内同时包含 `drawable/ic_launcher_background`（`()` 与 `(night)`）、`drawable/ic_launcher_foreground`（`()` 与 `(night)`）、`drawable/ic_launcher_monochrome` 及普通/圆形 `mipmap/ic_launcher*`。

### 验证结论与已知限制

- 结论：通过。浅色、夜间与单色原生矢量图标已正确编译打包进正式签名 Release APK，单元测试与全模块 Lint 无回归。
- 已知限制：本次未启动 Android 模拟器或连接真机执行 `LauncherIconInstrumentedTest` 设备实绘；同时 Android 各厂商桌面（Launcher）对 `drawable-night` 动态切暗色图标的缓存刷新策略存在差异，部分桌面在切换深浅模式后可能需重启桌面或重新拉取图标才即时变色，开启 Material You 主题图标时则优先使用 `ic_launcher_monochrome`。

## 后续验证建议

- 在真机或可丢弃模拟器安装本次 `app-release.apk`，分别检查浅色桌面、深色桌面及开启系统主题图标（Material You）下的图标显示效果；
- 如需正式对外创建 `v1.4.1` GitHub Release，待 `main` 分支 CI 通过后按[发行流水线](../architecture/release-pipeline.md)推送附注标签并补齐原生重链接材料草稿。
