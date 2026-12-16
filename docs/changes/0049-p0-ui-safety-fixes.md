# 0049：第 1 批 P0 UI 止血与数据安全修复

- 状态：已执行
- 影响范围：`:app`、`:core:design`、`:data`、`:feature:home`、`:feature:detail`、`:feature:player`
- 关联基线：`v1.6.2`（本批随三批总规划分批提交，最终统一升版 `1.7.0`）

## 一、背景

代码级审查发现一批直接影响视觉可读性、播放器沉浸体验与不可逆数据安全的 P0 缺陷：

1. 回收站设为「立即永久删除」时，首页单删、左滑删与批量删除均跳过二次确认，存在直接误删整目录的不可逆风险；
2. Web UI `/api/delete` 绕过回收站直接永久删除，且 `/auth` 缺少口令暴力破解限流与空格容错；
3. 存储统计与清理只处理旧 `cache/temporary/`，未覆盖 `files/import-staging/`、`files/web-uploads/`，且与 `cache/subtitles-utf8/` 统计口径不一致；
4. 播放器字幕浮层与顶栏叠字、字幕外观下拉框破坏全屏沉浸式、底栏主播放键左偏 20dp、快进快退图标硬编码 `10`、顶栏琥珀点错绑“更多”、手势引导层横屏溢出与触摸穿透、PiP 状态图标不刷新、锁屏不拦键盘快捷键、关闭长按加速仍吞单击；
5. 浅色模式下应用锁屏配色错位、详情页收藏心形对比度仅 1.63:1、缩略图进度条在暗画面上偏暗；首页左滑在文件夹/非视频上露出“视频详情”、缩略图视图三重进度重复且全局搜索重复心形与时长、过期提示仍写“点更多”。

## 二、方案与实施

### 1. 数据安全与存储口径（`:data`、`:feature:home`）
- [HomeScreen.kt](../../feature/home/src/main/java/com/privateplayer/feature/home/HomeScreen.kt)：新增 `deleteNeedsConfirmation(retention)`，当 `TrashRetention.IMMEDIATE` 时单删/左滑/批量删统一弹出 `DeleteDialog` / 批量 `ConfirmDialog(destructive = true)`。
- [WebUploadServiceController.kt](../../data/src/main/java/com/privateplayer/data/webupload/WebUploadServiceController.kt)、[WebUploadRequestHandler.kt](../../data/src/main/java/com/privateplayer/data/webupload/WebUploadRequestHandler.kt)、[HttpResponseSupport.kt](../../data/src/main/java/com/privateplayer/data/webupload/HttpResponseSupport.kt)：
  - `/api/delete` 注入 `TrashRepository`、`SettingsRepository`、`PlaybackStopper`，删除前停止受影响播放，非立即删除策略时移入回收站；
  - `/auth` 清洗口令空格，按客户端 IP 限制连续失败 5 次锁定 60 秒并返回 `429 Too Many Requests`；`/api/config` 下发 `pinRequired`。
- [OtherRepositories.kt](../../data/src/main/java/com/privateplayer/data/repository/OtherRepositories.kt)、[ImportStaging.kt](../../data/src/main/java/com/privateplayer/data/importer/ImportStaging.kt)、[WebUploadJournal.kt](../../data/src/main/java/com/privateplayer/data/webupload/WebUploadJournal.kt)：
  - `StorageUsage.thumbnailBytes` 纳入 `subtitleUtf8CacheRoot`，与 `clearThumbnailCache()` 口径对齐；
  - `StorageUsage.temporaryBytes` 与 `clearTemporaryFiles()` 覆盖 `temporaryRoot`、`importStagingRoot`、`webUploadsRoot`，同时保护活跃导入任务与在途网页上传文件。

### 2. 播放器 P0 浮层与交互修复（`:feature:player`、`:core:design`）
- [SettingValueRow.kt](../../core/design/src/main/java/com/privateplayer/core/design/components/SettingValueRow.kt)、[SubtitleAppearanceControls.kt](../../core/design/src/main/java/com/privateplayer/core/design/components/SubtitleAppearanceControls.kt)、[PlayerSubtitleSheet.kt](../../feature/player/src/main/java/com/privateplayer/feature/player/PlayerSubtitleSheet.kt)：`SettingsDropdownRow` 支持 `enabled` 与 `immersive`，播放器字幕外观面板以沉浸式 `ActionSheet` 打开选项，不再拉出系统栏。
- [PlayerScreen.kt](../../feature/player/src/main/java/com/privateplayer/feature/player/PlayerScreen.kt)、[PlayerOverlays.kt](../../feature/player/src/main/java/com/privateplayer/feature/player/PlayerOverlays.kt)、[PlayerGestures.kt](../../feature/player/src/main/java/com/privateplayer/feature/player/PlayerGestures.kt)：
  - 顶部字幕浮层展开时隐藏 `PlayerTopBar`；
  - 底栏单行态改用 `Box` 三区锚定确保主播放键严格水平居中；
  - 快进/快退图标随 `seekStepSeconds` 动态映射（5/10/30 秒与通用图标）；
  - 顶栏字幕按钮新增 `hasSubtitleState` 琥珀状态点，从“更多”按钮移除误绑的 `subtitleDelayMs`；
  - `GestureGuideOverlay` 补齐 `safeDrawing`、`verticalScroll` 与遮罩点击拦截；
  - PiP 模式监听播放状态刷新 `PictureInPictureParams`；锁屏拦截键盘按键并唤出解锁提示；`playerGestures` 新增 `longPressEnabled`，关闭长按加速时不吞单击。

### 3. 浅色对比度与首页列表去重（`:app`、`:core:design`、`:feature:detail`、`:feature:home`）
- [PrivatePlayerRoot.kt](../../app/src/main/java/com/privateplayer/media/PrivatePlayerRoot.kt)：`AppLockGate` 包裹在 `PrivatePlayerTheme(darkTheme = true)` 中。
- [MediaDetailScreen.kt](../../feature/detail/src/main/java/com/privateplayer/feature/detail/MediaDetailScreen.kt)、[HomeScreen.kt](../../feature/home/src/main/java/com/privateplayer/feature/home/HomeScreen.kt)：收藏心形改用 `MaterialTheme.colorScheme.tertiary`；全局搜索结果移除缩略图重复心形与正文重复时长。
- [MediaComponents.kt](../../core/design/src/main/java/com/privateplayer/core/design/components/MediaComponents.kt)：缩略图内进度条使用高对比 `PrismIndigo` + 深底轨。
- [FileTreeRow.kt](../../feature/home/src/main/java/com/privateplayer/feature/home/FileTreeRow.kt)、[strings.xml](../../feature/home/src/main/res/values/strings.xml)：左滑仅视频露出「详情」、槽宽 56dp 且列表多行左滑互斥收起；缩略图视图正文行不再重复时长与第二条进度条；修正过期文案 `home_unsupported_file`。

## 三、新增/更新测试

- `data/src/test/java/com/privateplayer/data/webupload/WebDeleteFlowTest.kt`
- `data/src/test/java/com/privateplayer/data/webupload/WebAuthProtectionTest.kt`
- `data/src/test/java/com/privateplayer/data/webupload/HttpResponseSupportTest.kt`
- `data/src/test/java/com/privateplayer/data/repository/StorageUsageCleanupTest.kt`
- `feature/home/src/test/java/com/privateplayer/feature/home/HomeSwipeActionTest.kt`
- `feature/player/src/test/java/com/privateplayer/feature/player/PlayerGesturesTest.kt`

## 四、执行验证记录

- **执行环境**：Windows，JDK 21（`C:\Program Files\Android\openjdk\jdk-21.0.8`），Android SDK Platform 37 / Build-Tools 36.0.0。
- **验证命令**：
  1. `.\gradlew.bat testDebugUnitTest lintDebug :app:assembleDebug --continue`
  2. `.\gradlew.bat :data:testDebugUnitTest :app:testDebugUnitTest lintDebug :app:assembleDebug`
- **实际输出**：
  - 全模块编译、根任务 `lintDebug`、`:app:assembleDebug` 及所有改动模块与 `CopyResourceGateTest` 单元测试全部通过（`BUILD SUCCESSFUL`）。
  - 仅既有未改动的 `:core:datastore:testDebugUnitTest` 在 Windows JVM 上因 AndroidX DataStore `File.renameTo` 覆盖已存在文件限制报 `IOException: File rename failed`（Linux CI 不复现）。
- **验证结论**：通过（第 1 批改动全部通过编译、单测、文案门禁、根 Lint 与 Debug APK 打包）。
- **已知限制**：PiP 实机刷新、真机浅色对比度与手势触感仍需后续真机回归验证。
