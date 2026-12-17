# 0057：影院沉浸体验与首页文件夹叠卡封面（1.9.0）

- **状态**：已执行
- **影响范围**：`feature/player`、`feature/home`、`core/database`、`domain`、`data`、`app`
- **前置文档**：[0053-ux-polish-and-refinement.md](0053-ux-polish-and-refinement.md)
- **生效版本**：1.9.0（`versionCode = 10900`）

## 一、背景

完成 1.8.0 减法与扇形倍速质感升级后，播放器与首页仍存在五处可显著拉升影院级体验的断点：
1. 字幕主面板横屏仍走全宽底部 `ModalBottomSheet`，与「更多」等已统一为右侧半透抽屉的面板割裂；「更多」抽屉内高频功能（夜间护眼、切画幅、截图、A-B 循环）需要长距离纵向找条目。
2. 双击左/右快退快进仍以居中文字胶囊挡住画面中央人脸，亮/音量 HUD 偏宽大；双指放大画面后单指拖动仍触发进退/亮音量，无法直接平移查看画面细节。
3. 底部进度条由 6+ 个 `Box` 叠放，高频进度更新易触发布局开销，且拖动时缺少章节磁吸反馈与关键帧缩略预览。
4. 首页文件夹行只展示静态图标，即使目录内已有多个已生成缩略图的视频，视觉上也像空白文件夹。
5. 深夜关灯观影需要分别手调系统亮度、视频色彩与字幕刺眼度，缺少一键开关且离页自动复原的会话级「夜间护眼」预设。

## 二、方案

1. **字幕抽屉统一与「更多」顶部 4 格快捷磁贴**：
   - 将 `SubtitleSheet` 接入 `PlayerAdaptiveSheet`（横屏右侧 `340dp` 半透明暗色玻璃抽屉），将 `PlayerSubtitleDelayPanel` 与 `PlayerSubtitleAppearancePanel` 表面材质统一为 `Obsidian 88%` + `1dp LockBorder` + `Radius.card`。
   - 「更多」抽屉顶部置入 4 格等宽圆角磨砂快捷磁贴（夜间护眼、循环切画幅、截图、A-B 循环），下方列表去重并保持顶层 `moreSheetActions` 签名兼容。
2. **影院光感手势反馈与放大态单指平移**：
   - 新增 `DoubleTapRippleOverlay`，左/右双击在边缘绘制 280ms 径向微光波纹与 3 枚依次渐亮推进箭头及累计秒数，不遮挡中央画面。
   - `PlayerMeterHud` 瘦身为顶部紧凑黑曜石毛玻璃细光柱胶囊（亮度琥珀金 `PlayerTokens.Warning`，音量冷靛紫 `PlayerTokens.Accent`），以 `contentDescription` 保留完整无障碍语义。
   - `DragMode` 新增 `PAN`：当 `!state.locked && state.videoTransform.zoom > 0.02f` 时，单指拖拽直接调用 `applyPinchToTransform(..., zoomFactor = 1f, ...)` 平移画面。
3. **单 `Canvas` 微光丝线进度条、章节磁吸与关键帧预览**：
   - 将 `PlayerSeekSlider` 收拢为单 `Canvas` Draw 阶段绘制（常态 `3dp` 丝线→拖动 `6dp` 微光轨道 + 棱镜外晕游标 + 缓冲/A-B/章节刻度）。
   - 新增 `snapFractionToChapter` 纯函数，在章节刻度 `±1.5%` 阈值内温和磁吸、点亮刻度为琥珀金并触发 `CLOCK_TICK` 触觉反馈。
   - 新增 `VideoFramePreviewer`（最低优先级单线程、`OPTION_CLOSEST_SYNC`、140ms 节流、24 槽按秒 LRU、随 `DisposableEffect(mediaFilePath)` 释放，异常或不支持编码静默降级 `null`），在 `SeekScrubBubble` 顶部以 16:9 呈现缩略帧。
4. **首页「文件夹胶片叠卡封面」**：
   - 在 `MediaDao` 新增基于 `path >= :prefix AND path < :prefixEnd` B-Tree 范围索引的 `listSubtreePreviewRows` 查询，零磁盘递归扫描。
   - `MediaRepositoryImpl.listDirectFolderPreviews` 单次聚合直接子文件夹视频数量、总大小与最近 2 张去重缩略图；`HomeViewModel` 在 IO 线程解析封面文件与 `lastModified()`；`FileTreeRow` 渲染 `FolderCoverStack` 错层胶片叠卡封面与 `%1$d 个视频 · %2$s` 副标题（空文件夹维持简洁图标）。
5. **一键「夜间护眼」观影预设**：
   - 在 `PlaybackSession` 新增会话级 `nightModeEnabled` 状态（不写 DataStore），通过纯函数 `applyNightModeColor`（亮度 `-12` / 对比度 `-8` / 饱和度 `-10`）与 `applyNightModeSubtitle`（纯白字色柔化）实时叠加，手调色彩时尊重用户新值；页面层开启时温和封顶窗口亮度至 `0.35f`，关闭或离页精确复原。

## 三、实施（改动文件清单）

- **播放抽屉与更多快捷磁贴**：
  - `feature/player/src/main/java/com/privateplayer/feature/player/PlayerSubtitleSheet.kt`
  - `feature/player/src/main/java/com/privateplayer/feature/player/PlayerAdvancedSheets.kt`
  - `feature/player/src/main/java/com/privateplayer/feature/player/PlayerScreen.kt`
  - `feature/player/src/main/res/values/strings.xml`
- **影院手势反馈、单 Canvas 进度条、章节磁吸与关键帧预览**：
  - `feature/player/src/main/java/com/privateplayer/feature/player/PlayerTokens.kt`
  - `feature/player/src/main/java/com/privateplayer/feature/player/PlayerOverlays.kt`
  - `feature/player/src/main/java/com/privateplayer/feature/player/VideoFramePreviewer.kt`（新增）
  - `feature/player/src/test/java/com/privateplayer/feature/player/SeekChapterSnapTest.kt`（新增）
- **夜间护眼会话状态机与路径透出**：
  - `feature/player/src/main/java/com/privateplayer/feature/player/PlaybackSession.kt`
  - `feature/player/src/main/java/com/privateplayer/feature/player/PlaybackCoordinator.kt`
  - `feature/player/src/main/java/com/privateplayer/feature/player/PlayerViewModel.kt`
  - `feature/player/src/test/java/com/privateplayer/feature/player/NightModePolicyTest.kt`（新增）
- **首页文件夹胶片叠卡封面**：
  - `core/database/src/main/java/com/privateplayer/core/database/dao/MediaDao.kt`
  - `domain/src/main/java/com/privateplayer/domain/repository/Repositories.kt`
  - `data/src/main/java/com/privateplayer/data/repository/MediaRepositoryImpl.kt`
  - `feature/home/src/main/java/com/privateplayer/feature/home/HomeViewModel.kt`
  - `feature/home/src/main/java/com/privateplayer/feature/home/FileTreeRow.kt`
  - `feature/home/src/main/java/com/privateplayer/feature/home/HomeScreen.kt`
  - `feature/home/src/main/res/values/strings.xml`
  - `feature/home/src/test/java/com/privateplayer/feature/home/HomeViewModelTest.kt`
- **版本与文档**：
  - `app/build.gradle.kts`（升级至 `1.9.0` / `10900`）
  - `docs/README.md`、`docs/CHANGELOG.md`、`docs/architecture/feature-status.md`

## 四、执行验证记录

- **执行环境**：Windows + PowerShell，`JAVA_HOME = C:\Program Files\Android\Android Studio\jbr`（JDK 17+），Android SDK Platform 37 / Build-Tools 36.0.0，本机存在 `keystore.properties` 正式发行签名配置。
- **验证命令**：
  ```powershell
  $env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
  ./gradlew testDebugUnitTest lintDebug :app:compileDebugAndroidTestKotlin :app:assembleRelease --console=plain
  ```
- **实际输出**：
  - `BUILD SUCCESSFUL in 2m 49s`（1194 actionable tasks: 254 executed, 31 from cache, 909 up-to-date），全模块单元测试（含 `NightModePolicyTest`、`SeekChapterSnapTest`、`HomeViewModelTest`、`CopyResourceGateTest`）、全模块 `lintDebug`、`:app:compileDebugAndroidTestKotlin`、R8 混淆压缩与 `:app:assembleRelease` 全部通过。
  - 正式发行签名产物：`app/build/outputs/apk/release/app-release.apk`（31,845,439 字节 / 30.37 MiB）。
- **验证结论**：通过（JVM 单元测试、文案门禁、静态 Lint、仪器化测试编译及 Release 发行包均无报错）。
- **已知限制**：尚未在实体 ARM64 真机上跑设备实测；`MediaMetadataRetriever` 在不同厂商设备与特殊封装（如 MKV/HEVC 10bit）上的取帧速度与降级表现、章节磁吸震动手感、夜间护眼观感与放大态单指平移跟手度需真机体验确认。

## 五、后续验证建议

1. 真机安装 `app/build/outputs/apk/release/app-release.apk`，重点体验：
   - 横屏打开字幕与「更多」抽屉，检查顶部 4 格磁贴点击手感与横竖屏切换；
   - 播放带章节的 MP4/MKV 视频，拖动底部微光丝线进度条确认关键帧缩略图流畅度、不支持编码静默降级与章节磁吸震动；
   - 双击左/右边缘微光波纹、双指放大后单指平移画面，以及暗室开启/关闭「夜间护眼」后的亮度与色彩复原；
   - 在含多子文件夹且已有视频缩略图的目录验证首页胶片叠卡封面与空文件夹对比效果。
