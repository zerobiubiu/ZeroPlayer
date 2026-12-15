# 0043 全链路播放器优化与 1.5.0 功能增强

- 状态：已执行
- 生效版本：1.5.0（`versionCode = 10500`）
- 影响范围：`core/playback`、`core/storage`、`core/database`、`core/datastore`、`core/design`、`domain`、`data`、`feature/player`、`feature/home`、`feature/detail`、`feature/settings`、`feature/importer`、`app`、构建配置与测试套件
- 不改动：`core/playback/src/main/jniLibs/arm64-v8a/libplayer.so`（第三方静态链接产物保持原样）

## 一、背景

基于全仓库静态审计与用户明确提出的核心增强需求，本轮对 ZeroPlayer 进行一次系统性优化与成熟化升级，涵盖播放内核性能与系统会话合规、播放器交互重组与字幕可控性、大目录与导入/Wi-Fi 传输链路、首页排序与百分比进度展示，以及构建产物裁剪、KSP 升级与测试补齐。

## 二、方案与实施摘要

### 1. 播放引擎、Media3 与会话并发
- **消除 `libmpv` JNI 回调回查风暴**：在 `MpvPlaybackEngine` 中保留 JNI 属性回调值并批量消费（单批最多 64 条），进度类属性按 200ms 节流增量更新，避免每次 `time-pos` 触发多次同步 `getProperty*`；按需挂载 `scaletempo2` 变速滤镜（常速延时卸载）；收紧移动端缓存上限（`demuxer-max-bytes=32MiB`、`demuxer-max-back-bytes=16MiB`）；新增 `seekTo(positionMs, exact)`（支持关键帧快速跳转）与 `addExternalSubtitle(absolutePath, select)`。
- **Media3 系统会话补齐与减噪**：`MpvMedia3Player` 对纯播放进度推进按 500ms 节流 `invalidateState()`，状态/倍速/暂停校正直通；接入 `COMMAND_SEEK_BACK`、`COMMAND_SEEK_FORWARD`、`COMMAND_SEEK_TO_NEXT`、`COMMAND_SEEK_TO_PREVIOUS`；`SessionMedia` 修正 `ByteArray?` 封面结构相等性；`PlayerMediaSessionService` 切换为单色矢量通知图标（`ic_notification_playback.xml`）并将 `WakeLock` 改为按播放需求续期循环。
- **音频焦点与耳机拔出保护**：`FocusPlaybackEngine` 动态注册/反注册 `ACTION_AUDIO_BECOMING_NOISY`（拔耳机/蓝牙断开自动暂停）；短暂失焦且计划恢复时保持前台服务在线，避免 Android 12+/15+ 后台重拉前台服务异常；将 `delegate.play()`/`pause()` 移出对象锁。
- **会话并发与循环模式修复**：`PlaybackCoordinator.stopForFileOperation` 等待释放栅栏；`selectSubtitleTrack` 走串行字幕写入队列；`queueSwitchInFlight` 改为 `AtomicBoolean`；`observeEngine` 绕过纯播放进度锁竞争并对暂停进度写入做 350ms 防抖；修复 `REPEAT_ALL`/`SHUFFLE` 的 `hasNext`/`playNext`/`playPrevious` 与片尾回绕逻辑。

### 2. 倍速剩余时间、外部字幕增强与播放体验完善
- **倍速剩余时间**：在 `PlayerOverlays.kt` 实现 `calculateRemainingDurationMs(durationMs, positionMs, speed, ended)`，进度条右侧显示按当前实际播放倍速折算后的剩余时长（例如剩余 10 分钟在 2× 下显示 `05:00`，片尾仍不显示负号）。
- **外部字幕格式与编码增强**：新增纯 JVM `SubtitleEncoding.kt` 自动探测并转码 UTF-8 BOM、UTF-16LE/BE、GB18030、Big5、Shift_JIS、Windows-1252 为 UTF-8（绕过 `libplayer.so` 未编入 `iconv` 的限制，二进制 `.sub` 原样保留）；`PrivateStorage` 扩展支持 `srt/ass/ssa/vtt/sub/sbv/lrc/smi/sami/ttml/sup/idx`；`FileTreeRepositoryImpl.matchingSubtitles` 支持中英双语常见后缀及 `Subs`/`Subtitles`/`字幕` 子目录匹配；播放器字幕面板新增“导入字幕”直接挂载当前播放会话。
- **字幕调节可控性与实时预览**：新增顶部半透明 `PlayerSubtitleDelayPanel`（`-1000/-500/-步长/+步长/+500/+1000 ms` 精细微调与一键归零）；`PlayerSubtitleAppearancePanel` 升级为顶部半透明实时预览面板，支持拖动字号/位置滑块即时生效、细调 `- / +` 按钮、与延迟面板互切及“全部重置”。
- **成熟播放器高频能力与性能防抖**：在播放器“更多”面板新增定时关闭（关闭 / 播完本集 / 15/30/60 分钟）；设置页新增“拖动优先关键帧”开关；`PlayerViewModel` 拆分 `chromeState`（清零 `positionMs`/`bufferedMs`）与独立 `progressState`，避免播放进度高频驱动整个控制栏重组；修复屏幕亮度离开恢复、`FLAG_KEEP_SCREEN_ON` 仅在播放/加载时开启、锁定提示 3 秒自动淡出、拖动或弹窗时暂停 4 秒自动隐藏、四边系统手势安全区保护，并缓存顶部/底部渐变 `Brush`。

### 3. 存储、数据库、大目录、导入与 Wi-Fi 传输
- **SQL 范围索引与去全局锁**：`MediaDao` 新增 `findDirectChildrenRange`/`observeDirectChildrenRange`/`findInTreeRange`/`findUnfinishedImportsInTreeRange`（利用前缀范围走索引）与批量操作；`FileTreeRepositoryImpl.observeDirectory` 将磁盘 `lstat` 快照与 Room 媒体进度流解耦，播放进度变化不再触发目录重扫或 `mediaTreeMutex` 争锁；目录移动改用单条前缀 `UPDATE`；媒体探测与物理删除（含引用计数孤立缩略图清理）移出全局互斥锁；`StorageRepositoryImpl` 剥离全局锁并提供 O(1) `observeFreeBytes()`，清理缩略图缓存同步清理 UTF-8 字幕缓存与 Coil 内存缓存（经 `ImageMemoryCacheCleaner` 解耦注入）。
- **导入稳定性与 IO 优化**：`ImportCopier` 将 `fd.sync()`（64 MiB / 10 秒 + 结束刷盘）与进度回调（500ms）解耦，首段校验缓冲提升至 1 MiB；`MediaProbe.probeWithThumbnail` 合并单次 `MediaMetadataRetriever` 探测并原子重命名缩略图；`ImportWorkScheduler`/`ImportWorker` 移除低电量阻断、为 `setForeground` 增加安全降级、用 `Semaphore(2)` 限制并发、每任务独立通知槽并在 `.ready` 后释放 SAF 持久权限；冷启动对账恢复网页提交日志并清理 7 天前已完结任务。
- **Wi-Fi 网页传输优化**：服务端 `LocalHttpProtocol`/`HttpResponseSupport`/`WebUploadRequestHandler`/`WebUploadListeners` 新增 `HEAD` 与单段 `Range`（`206`/`416`）支持、`GET /api/files?type=directory`、`GET /api/uploads/batch?ids=...`、线程池扩容至 `4/12/32` 且满载返回 `503 Retry-After: 2`、`uploading` 实例隔离；前端 `app.js` 复用 `Intl.DateTimeFormat`、200 条分批渲染“显示更多”、合并批量轮询 + 400ms 目录刷新防抖，并在传输期间启用 `beforeunload` 离开提醒。

### 4. 首页排序/百分比进度与全站 UI/UX 及泄漏修复
- **首页增强**：新增持久化 7 档排序（名称升降、修改时间升降、大小升降、播放进度降序，文件夹始终置顶）、目录内搜索栏、视频行直接展示轻量进度条与百分比标签（`0%`–`100%`）；多选模式支持失效条目自动剔除、全选/取消全选切换与多文件夹批量移动子树排除；独立面包屑栏脱离 64dp `TopAppBar`；按目录保存滚动位置并补齐 `LazyColumn` `key`/`contentType`。
- **全站 UI/UX、性能与内存泄漏**：
  - `SettingsWriteQueue` 新增 `close()` 并在 `SettingsViewModel.onCleared()` 中调用，彻底修复应用级协程永久泄漏；`SettingsInputs` 允许失败重试且长按倍速行随开关置灰；关于页开源许可改为后台协程加载。
  - `MediaDetailViewModel` 改为单路径查询（不再全扫父目录），缩略图与文件信息上游去重；详情页限制宽屏最大宽度 `720.dp` 与封面高度 `280.dp`，进度条内嵌于 `MediaThumbnail`，系统文件选择器捕获 `ActivityNotFoundException`。
  - `ImportViewModel` 移除重复对账与全目录 `observeUsage()` 订阅，暴露 `freeBytes`/`hasActionableTasks`/`hasActiveWork` 轻量状态流；`PrivatePlayerRoot` 拆分 `ImportTasksFab` 与 `ImportTasksDialogHost`，隔离导入进度对根 `NavHost` 的高频重组，并仅订阅 `AppViewModel.themeMode`。
  - `MainActivity` 动态驱动 `OnBackPressedCallback.isEnabled`，空闲时恢复 Android 14+ 预测性返回手势，并将 `POST_NOTIFICATIONS` 权限改为首次触发导入/Wi-Fi/外部打开时按需申请；`ExternalOpenStore` 改为 IO 调度挂起读写；`PrivatePlayerApplication` 关闭 Coil 冗余 128 MiB 磁盘缓存；`PrivatePlayerRoot` 在非播放页按深浅主题同步系统栏图标明暗。

### 5. 构建裁剪、KSP 升级与测试补齐
- **Release R8 与资源裁剪**：新增 `core/playback/consumer-rules.pro` 与更新 `app/proguard-rules.pro` 显式保护 `dev.jdtech.mpv.MPVLib` 全部 JNI 签名与 Room 实现类；在 `app/build.gradle.kts` `release` 构建类型开启 `isMinifyEnabled = true` 与 `isShrinkResources = true`，并将签名属性读取改造为 Configuration-Cache 安全的 `providers.fileContents`/`environmentVariable`。
- **KSP 2.3.14 升级与全模块 Hilt 门禁**：`gradle/libs.versions.toml` 升级 KSP `2.3.13 -> 2.3.14`；根 `build.gradle.kts` 将 Hilt `KeyModule`/`BindsModule` 产物门禁覆盖到全部 6 个含 `@HiltViewModel` 的模块（`:feature:home`/`:detail`/`:importer`/`:player`/`:settings` 及 `:app`），并统一开启 `-Xannotation-default-target=param-property` 消除全仓库 `KT-73255` 告警。
- **依赖与告警清理**：5 个 `feature` 模块将 `compose.ui.tooling` 收口为 `debugImplementation`，清理 `domain` 无用的 Hilt/KSP 插件及各 `feature` 未使用的 `coil.compose`/`navigation.compose`；移除版本目录未使用的 `compose-material3-window-size`/`coil-video`；合并 `mipmap-anydpi-v26` 至 `mipmap-anydpi`；迁移 `hiltViewModel` 新包与 `AutoMirrored` 图标。
- **单元测试补齐**：新增 `SubtitleEncodingTest`、`RemainingDurationCalculationTest`、`PreferencesSettingsRepositoryTest`、`MediaDetailViewModelTest`、`ImportViewModelTest`、`ExternalIntentViewModelTest`，并扩充 `HomeViewModelTest`、`SettingsWriteQueueTest`、`FileTreePathsTest`、`HttpResponseSupportTest`。

## 三、主要改动文件清单

- 构建与规则：`build.gradle.kts`、`gradle/libs.versions.toml`、`app/build.gradle.kts`、`app/proguard-rules.pro`、`core/playback/build.gradle.kts`、`core/playback/consumer-rules.pro`、`core/storage/build.gradle.kts`、`core/datastore/build.gradle.kts`、`domain/build.gradle.kts`、`feature/{home,detail,importer,player,settings}/build.gradle.kts`
- 播放与会话：`core/playback/.../PlaybackEngine.kt`、`MpvPlaybackEngine.kt`、`MpvMedia3Player.kt`、`SessionMedia.kt`；`feature/player/.../FocusPlaybackEngine.kt`、`PlaybackCoordinator.kt`、`PlaybackSession.kt`、`PlayerViewModel.kt`、`PlayerScreen.kt`、`PlayerOverlays.kt`、`PlayerSubtitleSheet.kt`、`PlayerGestures.kt`、`strings.xml`；`app/.../PlayerMediaSessionService.kt`、`ic_notification_playback.xml`
- 存储、数据库、导入与 Wi-Fi：`core/storage/.../SubtitleEncoding.kt`、`PrivateStorage.kt`、`StorageBindings.kt`、`ImportCopier.kt`、`MediaProbe.kt`、`SafDocuments.kt`；`core/database/.../MediaDao.kt`、`PlaybackDaos.kt`、`ImportTaskDao.kt`；`data/.../FileTreeRepositoryImpl.kt`、`OtherRepositories.kt`、`ImportRepositoryImpl.kt`、`ImportWorkScheduler.kt`、`ImportWorker.kt`、`webupload/*.kt`、`assets/web-upload/app.js`
- 领域、配置、设计系统与页面：`domain/.../Settings.kt`、`Repositories.kt`、`strings.xml`；`core/datastore/.../PreferencesSettingsRepository.kt`；`core/design/.../Bars.kt`、`FileActionMenu.kt`、`MediaComponents.kt`、`SettingValueRow.kt`、`SubtitleAppearanceControls.kt`、`strings.xml`；`feature/home/.../HomeViewModel.kt`、`HomeScreen.kt`、`FileTreeRow.kt`、`strings.xml`；`feature/detail/.../MediaDetailViewModel.kt`、`MediaDetailScreen.kt`、`strings.xml`；`feature/settings/.../SettingsWriteQueue.kt`、`SettingsViewModel.kt`、`SettingsInputs.kt`、`SettingsScreen.kt`、`strings.xml`；`feature/importer/.../ImportViewModel.kt`、`WifiImportSheet.kt`；`app/.../AppViewModel.kt`、`PrivatePlayerApplication.kt`、`ExternalOpenStore.kt`、`ExternalIntentViewModel.kt`、`MainActivity.kt`、`PrivatePlayerRoot.kt`、`TransferDialogs.kt`、`PlaybackStopperModule.kt`、`mipmap-anydpi/`
- 测试：`core/storage/.../SubtitleEncodingTest.kt`、`core/datastore/.../PreferencesSettingsRepositoryTest.kt`、`data/.../FileTreePathsTest.kt`、`HttpResponseSupportTest.kt`、`feature/player/.../RemainingDurationCalculationTest.kt`、`feature/home/.../HomeViewModelTest.kt`、`feature/detail/.../MediaDetailViewModelTest.kt`、`feature/importer/.../ImportViewModelTest.kt`、`feature/settings/.../SettingsWriteQueueTest.kt`、`app/.../ExternalIntentViewModelTest.kt`、`app/src/androidTest/.../FileMenuAndDetailActionsInstrumentedTest.kt`

## 四、执行验证记录

- **执行环境**：Windows，JDK 为 Android Studio JBR 17+（`C:\Program Files\Android\Android Studio\jbr`），AGP 9.5.1 / Kotlin 2.2.10 / KSP 2.3.14 / compileSdk 37 / Build-Tools 36.0.0。
- **验证命令**（正常并行模式，未传 `--no-parallel`）：
  ```powershell
  .\gradlew.bat testDebugUnitTest lintDebug :app:assembleDebug :app:assembleRelease :app:compileDebugAndroidTestKotlin
  ```
- **实际输出**：
  - 整体构建：`BUILD SUCCESSFUL in 1m 14s`（1252 tasks），KSP 2.3.14 在默认并行构建下通过全部 6 个 `@HiltViewModel` 模块的注册产物门禁。
  - 单元测试：38 个测试套件，**211 / 211 通过**（0 失败、0 跳过；优化前基线为 34 套件 / 189 用例），含 `CopyResourceGateTest` 文案门禁通过。
  - 静态检查（14 个模块 `lintDebug` + `:app:lintVitalRelease`）：**0 Error**；原有的 `UsableSpace` 与 `mipmap-anydpi-v26` `ObsoleteSdkInt` 警告已消除。
  - `androidTest` 编译：`:app:compileDebugAndroidTestKotlin` 通过。
  - 安装包体积与 R8 映射：
    - `app-debug.apk`：50.53 MB（52,986,041 字节）
    - `app-release.apk`：29.38 MB（30,805,645 字节），较优化前未混淆 Release（45.11 MB）减少 **15.73 MB（约 34.9%）**。
    - `app/build/outputs/mapping/release/mapping.txt` 确认 `dev.jdtech.mpv.MPVLib` 及其内部类（`Companion`/`EventObserver`/`LogObserver`/`MpvEvent` 等）原样保留。
  - 第三方二进制核验：`git status --short core/playback/src/main/jniLibs/arm64-v8a/libplayer.so` 为空（零改动）。
- **验证结论**：通过（JVM 单元测试、全模块 Lint、并行 KSP 2.3.14 + Hilt 门禁、Debug/R8 Release 打包与仪器化测试编译全部通过）。
- **已知限制与后续真机验证建议**：
  1. 本次未连接 ARM64 真机执行设备回归，也未运行破坏性 `connected*AndroidTest`。
  2. 后续在真机上重点回归：R8 Release 包实际启动/播放/设置与导入全链路；硬件解码（MediaCodec）与 `scaletempo2` 按需挂卸载听感及功耗；拔耳机/断开蓝牙（`ACTION_AUDIO_BECOMING_NOISY`）和短暂来电音频焦点恢复；顶部半透明字幕面板在横竖屏异形屏下的遮挡与交互手感；GB18030/UTF-16/Big5 字幕转码显示效果；千级文件大目录滑动流畅度与 Wi-Fi 网页 `Range` 预览下载。
  3. 说明：AGP 9.5 在单进程并行执行 `:app:lintAnalyzeDebugUnitTest` 与 `:app:lintAnalyzeDebugAndroidTest` 时偶发 K2 FIR Analysis Session 内部异常，串行重跑 `:app:lintDebug` 与后续增量运行均 0 错误通过；属 AGP 9.5 工具链偶发竞态，非业务代码缺陷。
