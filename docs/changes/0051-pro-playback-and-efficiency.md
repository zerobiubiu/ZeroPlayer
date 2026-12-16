# 0051：第 3 批 libmpv 专业播放能力与管理效率补强（1.7.0）

- 状态：已执行
- 影响范围：`:app`、`:domain`、`:core:{datastore,design,playback,storage}`、`:data`、`:feature:{home,importer,player,settings}`
- 生效版本：`1.7.0`（`versionCode = 10700`；聚合 [0049](0049-p0-ui-safety-fixes.md)、[0050](0050-ui-polish-and-webui-refinement.md) 与本批变更）

## 一、背景

在不重建第三方静态链接产物 `libplayer.so`、不升 Room 数据库版本的前提下，通过扩展 `PlaybackEngine` 接口契约释放随包 `libmpv` 的原生专业播放能力，并同步补强本地文件夹递归导入、断点续传大文件 I/O 效率与首页排序维度。

## 二、方案与实施

### 1. `PlaybackEngine` 契约与 `libmpv` 引擎扩展（`:domain`、`:core:datastore`、`:core:playback`）
- [Settings.kt](../../domain/src/main/java/com/privateplayer/domain/model/Settings.kt)、[PreferencesSettingsRepository.kt](../../core/datastore/src/main/java/com/privateplayer/core/datastore/PreferencesSettingsRepository.kt)：新增 `HardwareDecoderMode`（自动 / 硬件直通 / 硬件拷贝 / 软解）、字幕描边宽度 `outlineWidth`（0–6）与阴影开关 `shadowEnabled`，以及首页排序 `DURATION_DESC` / `DURATION_ASC` / `LAST_PLAYED_DESC`。
- [PlaybackEngine.kt](../../core/playback/src/main/java/com/privateplayer/core/playback/PlaybackEngine.kt)、[MpvPlaybackEngine.kt](../../core/playback/src/main/java/com/privateplayer/core/playback/mpv/MpvPlaybackEngine.kt)、[MpvSubtitleStyle.kt](../../core/playback/src/main/java/com/privateplayer/core/playback/mpv/MpvSubtitleStyle.kt)：
  - 运行时 `hwdec` 切换、`volume-max=200` 软件响度增益（0%–200%）与 `audio-delay` 音频同步（±5s）；
  - 扩展 `diagnostics()` 实时读取 FPS、丢帧数、像素格式、码率、宽高及音频声道/采样率；
  - 观察 `chapter-list` 暴露 `chapters: StateFlow<List<MediaChapter>>`；观察 `secondary-sid` 与 `demux-channel-count` 支持双字幕与声道元数据；
  - 接入 `video-zoom`/`video-pan-x/y`/`video-rotate`/`vf=hflip`、`brightness`/`contrast`/`saturation`、`deinterlace`、`ab-loop-a/b`、`frame-step`/`frame-back-step`、`screenshot-to-file`；
  - 字幕样式增加 `sub-border-size` 与 `sub-shadow-offset`。

### 2. 播放器专业交互与高级面板（`:core:design`、`:feature:player`、`:feature:settings`）
- [FocusPlaybackEngine.kt](../../feature/player/src/main/java/com/privateplayer/feature/player/FocusPlaybackEngine.kt)、[PlaybackSession.kt](../../feature/player/src/main/java/com/privateplayer/feature/player/PlaybackSession.kt)、[PlayerViewModel.kt](../../feature/player/src/main/java/com/privateplayer/feature/player/PlayerViewModel.kt)：完整承接全部新能力并管理会话生命周期与截图写入相册（API 29+ `MediaStore` / API 26–28 外部图片目录）。
- [PlayerGestures.kt](../../feature/player/src/main/java/com/privateplayer/feature/player/PlayerGestures.kt)、[PlayerScreen.kt](../../feature/player/src/main/java/com/privateplayer/feature/player/PlayerScreen.kt)、[PlayerOverlays.kt](../../feature/player/src/main/java/com/privateplayer/feature/player/PlayerOverlays.kt)、[PlayerSubtitleSheet.kt](../../feature/player/src/main/java/com/privateplayer/feature/player/PlayerSubtitleSheet.kt)、[PlayerAdvancedSheets.kt](../../feature/player/src/main/java/com/privateplayer/feature/player/PlayerAdvancedSheets.kt)：
  - 双指捏合无级缩放与放大态平移，放大后提供一键「重置画面」胶囊；
  - 进度条展示章节刻度点、拖动气泡显示所属章节名，并高亮 A-B 区间与标记点；
  - 字幕面板补齐轨道语言/编码标签、双字幕（副字幕）选择及描边/阴影实时调节；
  - 音频面板整合音轨声道/语言、音频延迟微调与 50%–200% 软件响度增益；
  - 「更多」菜单收纳章节列表、解码模式、画面变换与色彩/去隔行/逐帧步进、A-B 循环、无损截图与媒体/解码信息 Stats 浮层，全部弹窗均保持沉浸式并纳入 `Escape`/PiP 收口。
- [SubtitleAppearanceControls.kt](../../core/design/src/main/java/com/privateplayer/core/design/components/SubtitleAppearanceControls.kt)、[SettingsScreen.kt](../../feature/settings/src/main/java/com/privateplayer/feature/settings/SettingsScreen.kt)、[SettingsViewModel.kt](../../feature/settings/src/main/java/com/privateplayer/feature/settings/SettingsViewModel.kt)：设置页同步补充解码模式、默认播放模式与字幕描边/阴影项。

### 3. 导入效率、文件夹递归导入与新排序（`:core:storage`、`:data`、`:feature:{home,importer}`、`:app`）
- [ImportCopier.kt](../../core/storage/src/main/java/com/privateplayer/core/storage/ImportCopier.kt)、[SafDocuments.kt](../../core/storage/src/main/java/com/privateplayer/core/storage/SafDocuments.kt)：支持随机读取的来源在断点续传时采用头/中/尾各 64 KiB 抽样校验并 `FileChannel.position` 直跳断点（O(1) I/O），不支持随机读的流式来源自动回退原顺序校验；新增基于 `DocumentsContract` 的 `listTreeFiles` 递归枚举。
- [ImportRepositoryImpl.kt](../../data/src/main/java/com/privateplayer/data/repository/ImportRepositoryImpl.kt)、[FileTreeRepositoryImpl.kt](../../data/src/main/java/com/privateplayer/data/repository/FileTreeRepositoryImpl.kt)、[PrivatePlayerRoot.kt](../../app/src/main/java/com/privateplayer/media/PrivatePlayerRoot.kt)、[HomeScreen.kt](../../feature/home/src/main/java/com/privateplayer/feature/home/HomeScreen.kt)、[HomeViewModel.kt](../../feature/home/src/main/java/com/privateplayer/feature/home/HomeViewModel.kt)、[ImportViewModel.kt](../../feature/importer/src/main/java/com/privateplayer/feature/importer/ImportViewModel.kt)：打通 SAF `OpenDocumentTree` 文件夹递归导入（保留子目录结构），填充 `FileTreeEntry.lastPlayedAt` 并支持按时长/最近播放排序。

## 三、新增/更新测试

- `core/playback/src/test/java/com/privateplayer/core/playback/mpv/MpvEngineOptionsTest.kt`
- `core/storage/src/test/java/com/privateplayer/core/storage/ImportCopierFastResumeTest.kt`
- `feature/player/src/test/java/com/privateplayer/feature/player/PinchZoomAndAbLoopTest.kt`
- `feature/home/src/test/java/com/privateplayer/feature/home/HomeViewModelTest.kt`
- `core/datastore/src/test/java/com/privateplayer/core/datastore/PreferencesSettingsRepositoryTest.kt`（改用 `OkioStorage` 兼容 Windows/Linux 双平台并补齐 1.7.0 新增偏好断言）

## 四、执行验证记录

- **执行环境**：Windows，JDK 21（`C:\Program Files\Android\openjdk\jdk-21.0.8`），Android SDK Platform 37 / Build-Tools 36.0.0。
- **验证命令**：`.\gradlew.bat testDebugUnitTest lintDebug :app:assembleDebug`
- **实际输出**：全仓 14 个模块全部单元测试（含 `CopyResourceGateTest` 与 `:core:datastore:testDebugUnitTest`）、根任务 `lintDebug` 与 `:app:assembleDebug` 均以退出码 `0` 通过（`BUILD SUCCESSFUL`）。
- **验证结论**：通过。
- **已知限制**：以下真机行为仍需在实体 ARM64 设备上完成验收：运行时硬/软解切换、双指捏合缩放帧率、双字幕渲染、音频延迟与 >100% 响度增益听感、截图入相册权限与路径、SAF 大文件夹递归导入及蓝牙/锁屏媒控。
