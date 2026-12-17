# 0053：全链路减法、质感与手感打磨（1.8.0）

- 状态：已执行
- 生效版本：`1.8.0`（`versionCode = 10800`）
- 影响范围：`app`、`domain`、`core/design`、`core/playback`、`feature/home`、`feature/detail`、`feature/importer`、`feature/player`、`feature/settings`

## 背景

v1.6.0 至 v1.7.1 连续高频叠加了大量功能，但缺乏从真实观影与日常理片视角出发的整体减法与质感收束：

1. 首页默认进入纯文字紧凑列表、缩略图仅 `72×40dp` 且满屏 `0%` 噪音胶囊，视觉偏向“系统文件管理器”而非私人影院；
2. 首页单行操作入口割裂（行尾无菜单按钮、自定义左滑仅露 3 项、重命名/导出/分享需长按再横滑溢出底栏）、排序下拉塞入 12 项、低频「设置」在 Compact 下常驻占去 50% 底栏；
3. 播放页「更多」塞入 10 项（含重复锁屏）且全量用全高 `ModalBottomSheet` 遮死横屏画面，导致调色、逐帧、A-B 设点全在盲调；弹窗关闭时 `onDispose` 反向 `show(systemBars())` 触发系统栏闪烁；
4. 倍速 224dp 极坐标雷达扇面观感欠佳、按下未满 400ms 滑动即被吞掉、滑选试播文案误标为「临时倍速」、展开时暴毙停绘控制层；横向 Seek 峰值速度锁死且无法上滑取消、控制栏展开时单击硬等 300ms、亮度滑到底反手切系统自动亮度刺眼突亮；
5. 详情页四卡重复复读且将绝对路径放顶栏首位、设置页存在空壳二级页与 5 处弹键盘手敲数字且字幕盲调无预览、Wi-Fi 面板把上传进度压在最底端、回收站单击无反应且满屏红字按钮；
6. 存在多项隐蔽体验与性能暗雷：退出搜索留“幽灵过滤”、目录滚动记忆漏 `currentDirectory` key、切本地目录必闪全屏加载圈、主线程同步磁盘 `stat()/lastModified()`、起播串行阻塞建队列与读封面、起播归零与首帧字幕闪现、回 1× 后 2.5 秒中途拆 `af` 声音微断、睡眠定时每秒全屏重组、`controlsVisible` 放进 `speedControl` 的 `remember` key、以及 `ActivePlaybackSession` 旁路导致秒退播放页丢失描边/阴影/硬解设置。

## 方案与实施

### 1. 首页质感与动线重塑（#1、#2、#6、#7）

- **默认影片预览与去噪**：`domain/model/Settings.kt` 与 `HomeViewModel.kt` 默认切换为 `HomeViewMode.THUMBNAIL`；`videoProgressPercent` 对未播/未知时长返回 `null`，`FileTreeRow.kt` 彻底去除右侧 `0%` 与重复进度胶囊，缩略图放大至 `112×63dp`（16:9），拉大 `titleSmall` / `bodySmall.tabular()` 排版层次；文件夹与文件混排时以 `SectionHeader` 轻量分组。
- **`MediaComponents.kt` 与 `States.kt`**：新增 `compact` 与 `thumbnailStamp` 参数，消除组合期主线程 `File.lastModified()`，启用 Coil `crossfade(180)`，修正小图占位图标尺寸（`22.dp`）、同心内圆角与角标避让进度条；`ErrorState` 原因文案降权为 `onSurfaceVariant`。
- **动线与导航收口**：Compact 宽度在 `PrivatePlayerRoot.kt` 移除 2-Tab `NavigationBar`，首页顶栏右上角新增设置入口、`SettingsHubScreen` 新增返回按钮；`FileTreeRow.kt` 移除自定义左滑抽屉，行尾新增克制 `⋮` 按钮统一收口单行操作；`SelectionActionBar` 瘦身为批量移动与删除；顶栏拆出独立视图一键切换，排序改用底部单选 `ActionSheet`。
- **隐蔽漏洞与边角接缝**：`HomeViewModel` 在退出搜索/切目录时复位 `searchType` / `searchScope`，取消非首载切目录清屏闪菊花，缩略图 `stat` 与时间戳下沉至 `ioDispatcher`；`HomeScreen` 补全 `remember(state.currentDirectory, ...)` 恢复目录滚动记忆，顶栏滚动色与面包屑/筛选条同步，补足 `AnimatedVisibility` 与底部 `WindowInsets`；`PrivatePlayerRoot` 修复浅色冷启动黑闪与 `AppLockGate` 硬编码颜色，`FileTransferViewModel` 区分 `isError` 使正常导出改走非阻塞 `Snackbar`。

### 2. 播放器扇形倍速质感精修、横屏沉浸面板与手势跟手度（#3、#4）

- **升级左下角单手扇形倍速表为「分光棱镜 · 影院精密拨盘」（保留全部 13 档倍数与单手操盘）**：`SpeedFanSurface.kt` 改用带左下圆润倒角的四分之一扇盘轮廓、双层暗场外投影、弧顶镜面高光描边、极克制渐隐分隔与 16 段外缘精密表盘微刻度；中心 `1×` 升级为饱满大圆角旋钮；引入分光棱镜语义色带（慢放冰蓝 / 基准纯白 / 常规加速冷靛紫 / 极速琥珀金），滑选时点亮径向光晕与外弧圆头指示弧；`PlayerSpeedMenu.kt` 改为左下原点 Spring 弹性展开、焦点档弹性微放大并让非焦点档柔和退让，已选档配 3.5dp 棱镜微点；`SpeedFanBubble.kt` 与 `PlayerTemporarySpeedHud.kt` 同步呼应棱镜色胶囊、投影与指示点；`PlayerScreen.kt` 用 `animateFloatAsState` 柔和淡隐控制栏，`PlayerSpeedControl.kt` 修复按下未满长按阈值即滑动被吞。
- **横屏右侧半透明抽屉与非盲调悬浮面板**：`Dialogs.kt` 删除 `ImmersiveSheetWindowEffect` `onDispose` 中的 `show(systemBars())` 消除关弹窗系统栏闪现；`PlayerAdvancedSheets.kt` 新增 `PlayerAdaptiveSheet`（横屏/宽屏贴右 `340dp` 半透明暗色玻璃抽屉并支持二级返回「更多」）及 `PlayerFloatingToolPanel`，将「画面与色彩（含逐帧）」「A-B 区间循环」升级为无全屏黑幕的半透明悬浮条；`PlayerScreen.kt` 删掉「更多」重复锁屏项，重构 `PlaybackQueueSheet` 去除外层嵌套滚动冲突并固定上下集操作行与紧凑播放模式芯片；`PlayerOverlays.kt` 统一横向预览条强调色、显示上滑取消提示并优化大字号拖动气泡偏移。
- **核心手势升级**：`SeekGestureCalculation.kt` 新增 `IncrementalSeekTracker` 实现瞬时增量连续平滑倍率（慢划即回 1× 精细微调）与 44dp 上滑取消；`PlayerGestures.kt` 将长按阈值降至 280ms、控制栏展开时单击零延迟隐藏、双指捏合接近 100% 温和吸附归零；`PlayerScreen.kt` 接通全部新手势、长按触发即短震动、亮度最低锁 `0.01f` 不再突切自动亮度。

### 3. 起播加速、重组治理与持久化收口（#6、#7）

- **引擎与会话层**：`PlaybackEngine.kt` 的 `PlaybackSource` 新增 `durationHintMs`、`preferredSubtitleTrackId`、`disableInitialSubtitle`；`MpvPlaybackEngine.kt` 在 `LOADING` 预填已知进度与时长，在 `onFileLoadedLocked` 解暂停前预选/关闭字幕，移除回 1× 后 2.5 秒中途拆 `af` 滤镜（改为暂停/切源时静默卸载），并对 `setHardwareDecoderMode` 判重；`PlaybackSession.kt` 将同目录建队列与通知封面读取异步化移出起播关键路径，为进度增量统计补充并发锁。
- **重组隔离与双轨写入收口**：`PlayerViewModel.kt` 将睡眠定时倒计时秒数剥离出 `chromeState` 并暴露独立 `sleepTimerState`；`PlayerScreen.kt` 从 `speedControl` 的 `remember` key 移除 `controlsVisible`、缓存 `aspectLabels`、删除 `drawWithContent` 闪切并对音量/亮度 IPC 判重；移除 `ActivePlaybackSession` 临时旁路，将描边、阴影与硬解模式持久化全部纳入 `PlaybackCoordinator` 应用级写入通道。

### 4. 外围页面精简（#5）

- **视频详情页**：删除 Hero 无字黑渐变，将重复的文件/视频/音频卡合并为单张紧凑去重的「媒体规格」卡，将 `FileInfoSheet` 收进顶栏「更多」菜单并修正导入时间标签。
- **设置页与回收站**：`SettingsScreen.kt` 将 1 项「外观」内联至一级页、2 项「文件导入」并入「存储与文件」，用 `PresetChipsSettingRow` 与统一滑块替代全部 5 处弹键盘手敲数字，在字幕设置顶部新增深底实时样式预览区；`TrashScreen.kt` 收起每行常驻红字双按钮，改为影片徽章识别 + 单击/菜单弹出操作单。
- **Wi-Fi 与导入任务**：`WifiImportSheet.kt` 移除底部重复全局导入开关，运行态将上传进度列表置顶、压缩风险提示为紧凑条；`TransferDialogs.kt` 将导入任务行卡片化并修齐筛选栏；同步更新 `CopyResourceGateTest.kt` 共享资源门禁断言。

## 改动文件清单

- 应用与导航：`app/build.gradle.kts`、`app/src/main/java/com/privateplayer/media/PrivatePlayerRoot.kt`、`app/src/main/java/com/privateplayer/media/FileTransferViewModel.kt`、`app/src/main/java/com/privateplayer/media/TransferDialogs.kt`、`app/src/test/java/com/privateplayer/media/copy/CopyResourceGateTest.kt`、`app/src/androidTest/java/com/privateplayer/media/SettingsNavigationInstrumentedTest.kt`
- 领域与设计：`domain/src/main/java/com/privateplayer/domain/model/Settings.kt`、`core/design/src/main/java/com/privateplayer/core/design/components/{Dialogs,MediaComponents,States}.kt`、`core/datastore/src/test/java/com/privateplayer/core/datastore/PreferencesSettingsRepositoryTest.kt`
- 播放引擎：`core/playback/src/main/java/com/privateplayer/core/playback/PlaybackEngine.kt`、`core/playback/src/main/java/com/privateplayer/core/playback/mpv/MpvPlaybackEngine.kt`、`core/playback/src/test/java/com/privateplayer/core/playback/PlaybackSourceDefaultsTest.kt`
- 首页与详情：`feature/home/src/main/java/com/privateplayer/feature/home/{FileTreeRow,HomeScreen,HomeViewModel}.kt`、`feature/home/src/main/res/values/strings.xml`、`feature/home/src/test/java/com/privateplayer/feature/home/{HomeSwipeActionTest,HomeViewModelTest}.kt`、`feature/detail/src/main/java/com/privateplayer/feature/detail/MediaDetailScreen.kt`、`feature/detail/src/main/res/values/strings.xml`
- 播放器：`feature/player/src/main/java/com/privateplayer/feature/player/{PlaybackCoordinator,PlaybackSession,PlayerAdvancedSheets,PlayerGestures,PlayerOverlays,PlayerScreen,PlayerSpeedControl,PlayerSpeedMenu,PlayerTemporarySpeedHud,PlayerViewModel,SeekGestureCalculation,SpeedFanBubble,SpeedFanSurface}.kt`、`feature/player/src/main/res/values/strings.xml`、`feature/player/src/test/java/com/privateplayer/feature/player/{PinchZoomAndAbLoopTest,SeekGestureCalculationTest}.kt`
- 设置与导入：`feature/settings/src/main/java/com/privateplayer/feature/settings/{SettingsInputs,SettingsScreen,TrashScreen}.kt`、`feature/settings/src/main/res/values/strings.xml`、`feature/settings/src/test/java/com/privateplayer/feature/settings/SettingsSectionRoutingTest.kt`、`feature/importer/src/main/java/com/privateplayer/feature/importer/WifiImportSheet.kt`、`feature/importer/src/main/res/values/strings.xml`
- 文档：`docs/README.md`、`docs/CHANGELOG.md`、`docs/architecture/feature-status.md`、`docs/changes/0053-ux-polish-and-refinement.md`

## 执行验证记录

- 执行环境：Windows 本机，JDK `C:\Program Files\Android\Android Studio\jbr`，Android SDK Platform 37 / Build-Tools 36.0.0（本机有 `keystore.properties` 发行签名；无在线真机/模拟器）。
- 验证命令 1：
  ```powershell
  $env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
  ./gradlew testDebugUnitTest lintDebug :app:compileDebugAndroidTestKotlin --console=plain
  ```
  - 实际输出：`BUILD SUCCESSFUL in 1m 46s`（680 actionable tasks；全模块单元测试、全模块 Lint、`CopyResourceGateTest` 门禁及 `androidTest` Kotlin 编译全部通过）。
- 验证命令 2（升级 `1.8.0` / `10800` 后最终验证与发行包构建）：
  ```powershell
  $env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
  ./gradlew testDebugUnitTest lintDebug :app:assembleRelease --console=plain
  ```
  - 实际输出：`BUILD SUCCESSFUL in 2m 13s`（1187 actionable tasks；恢复左下扇形倍速并完成视觉精修后，R8 混淆与资源裁剪、`lintVitalRelease`、全量单测与 `lintDebug` 全部通过）。
  - 产出发行包：`app/build/outputs/apk/release/app-release.apk`（`30.35 MB`，本机 `keystore.properties` 正式签名）。
- 验证结论：代码编译、全量单元测试、文案/术语门禁、全模块静态检查与 Release 打包全部通过。
- 已知限制与残余风险：当前环境无在线 ARM64 真机或模拟器，未执行设备级 UI 实机截图、横竖屏视觉与手势手感实测及 `connected*AndroidTest`，需安装 Release 包到真机体验复核。

## 后续验证建议

1. 在 ARM64 真机上实测：首页默认影片预览行滚屏流畅度、右上角设置与返回动线、行尾菜单；
2. 实测横竖屏下倍速暗色磨砂浮卡（轻点与按下即滑）、横屏右侧半透抽屉、调色/逐帧/A-B 非盲调悬浮面板、系统栏零闪烁；
3. 实测横向增量 Seek 慢划微调与上滑取消、亮度滑底防突亮、长按 280ms 震动、起播防归零与防字幕闪现及音频回 1× 平滑听感；
4. 在可丢弃模拟器上跑通更新后的仪器化 UI 测试。
