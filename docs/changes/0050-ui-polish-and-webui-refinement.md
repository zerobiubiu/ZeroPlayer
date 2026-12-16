# 0050：第 2 批设计系统收敛与全页 / Web UI 质感打磨

- 状态：已执行
- 影响范围：`:app`、`:core:design`、`:core:datastore`、`:core:playback`、`:domain`、`:data`、`:feature:{home,detail,importer,player,settings}`
- 关联基线：承接 [0049](0049-p0-ui-safety-fixes.md)

## 一、背景

在第 1 批清零 P0 故障后，围绕 Refactoring UI 八项诊断中尚未满分的 4 个维度（视觉层级、尺度一致、对比度、浮层秩序）以及全应用平板双栏、回收站、播放器微交互与 Web UI 的细节短板进行系统收口。

## 二、方案与实施

### 1. 设计系统底座与根导航壳层（`:core:design`、`:domain`、`:core:datastore`、`:app`）
- [Bars.kt](../../core/design/src/main/java/com/privateplayer/core/design/components/Bars.kt)：`AppTopBar` 接入 `scrollBehavior`，`InfoRow` 值列补 `.tabular()` 并对齐间距刻度。
- [States.kt](../../core/design/src/main/java/com/privateplayer/core/design/components/States.kt)、[Dialogs.kt](../../core/design/src/main/java/com/privateplayer/core/design/components/Dialogs.kt)、[SettingValueRow.kt](../../core/design/src/main/java/com/privateplayer/core/design/components/SettingValueRow.kt)、[SubtitleAppearanceControls.kt](../../core/design/src/main/java/com/privateplayer/core/design/components/SubtitleAppearanceControls.kt)、[MediaComponents.kt](../../core/design/src/main/java/com/privateplayer/core/design/components/MediaComponents.kt)：收敛非标 `dp`/圆角，`ErrorState` 重试升格 `FilledTonalButton`，统一 `SwitchRow`/`SettingValueRow` 垂直内边距，补全动态数字 `.tabular()`。
- [Settings.kt](../../domain/src/main/java/com/privateplayer/domain/model/Settings.kt)、[Repositories.kt](../../domain/src/main/java/com/privateplayer/domain/repository/Repositories.kt)、[PreferencesSettingsRepository.kt](../../core/datastore/src/main/java/com/privateplayer/core/datastore/PreferencesSettingsRepository.kt)：新增持久化 `PlayMode` 与 `wifiRequirePin` 偏好。
- [PrivatePlayerRoot.kt](../../app/src/main/java/com/privateplayer/media/PrivatePlayerRoot.kt)：导航栏/导航轨补齐 `Filled`/`Outlined` 选中态图标与分割线；Expanded 双栏导入任务入口迁移至左侧 `NavigationRail` 底部不再遮挡右栏详情；双栏设置传入 `selectedSection`。

### 2. 首页与视频详情页精修（`:feature:home`、`:feature:detail`）
- [HomeScreen.kt](../../feature/home/src/main/java/com/privateplayer/feature/home/HomeScreen.kt)、[FileTreeRow.kt](../../feature/home/src/main/java/com/privateplayer/feature/home/FileTreeRow.kt)：接入 `pinnedScrollBehavior()`、搜索框自动聚焦、过滤条分组竖线与全局搜索筛选对齐、顶栏「新建文件夹」收进「+」菜单释放标题宽度、无障碍自适应撤销时长、全局搜索尊重双栏、视频行展示收藏标记。
- [MediaDetailScreen.kt](../../feature/detail/src/main/java/com/privateplayer/feature/detail/MediaDetailScreen.kt)：接入 `pinnedScrollBehavior()`、加载态居中、双栏切项回顶与缺数据空态、封面限宽 `498dp` 保真 16:9 + 整卡可点 + 底部渐变 + 时长角标 + 「继续播放」/文件缺失禁用态、关键规格摘要条与四组 `surfaceContainerLow` 卡片、`FileInfoSheet` 左对齐可选路径与注脚降权、外挂字幕齐整行高与去尾分割线。

### 3. 设置与回收站精修（`:feature:settings`）
- [SettingsScreen.kt](../../feature/settings/src/main/java/com/privateplayer/feature/settings/SettingsScreen.kt)、[SettingsInputs.kt](../../feature/settings/src/main/java/com/privateplayer/feature/settings/SettingsInputs.kt)：双栏左侧目录选中态高亮、切换分区回顶与 `navigationBarsPadding()`、补齐文件导入副文、应用锁关闭时禁用重新锁定下拉、存储与清理按风险分级（回收站导航行 / 0 B 禁清 / 清除播放历史红色危险样式）、小数位限制 ≤2 位与 `liveRegion` 播报、许可弹窗加载态。
- [TrashScreen.kt](../../feature/settings/src/main/java/com/privateplayer/feature/settings/TrashScreen.kt)、[TrashViewModel.kt](../../feature/settings/src/main/java/com/privateplayer/feature/settings/TrashViewModel.kt)：展示每项剩余保留天数与空态策略提示、顶栏「清空回收站」红色危险态、操作中顶部细进度条、长按多选批量还原与批量彻底删除、长文件名 `Ellipsis`、按类型区分图标、无障碍标签与底部导航栏安全区。

### 4. 播放器微交互、无障碍与队列收口（`:feature:player`、`:core:playback`）
- [PlayerTokens.kt](../../feature/player/src/main/java/com/privateplayer/feature/player/PlayerTokens.kt)、[PlayerOverlays.kt](../../feature/player/src/main/java/com/privateplayer/feature/player/PlayerOverlays.kt)、[PlayerScreen.kt](../../feature/player/src/main/java/com/privateplayer/feature/player/PlayerScreen.kt)、[PlayerGestures.kt](../../feature/player/src/main/java/com/privateplayer/feature/player/PlayerGestures.kt)、[PlayerSubtitleSheet.kt](../../feature/player/src/main/java/com/privateplayer/feature/player/PlayerSubtitleSheet.kt)、[PlayerViewModel.kt](../../feature/player/src/main/java/com/privateplayer/feature/player/PlayerViewModel.kt)：多段高对比渐变遮罩与轻文字阴影、三层缓冲进度条与拖动放大、按钮交互重置 4 秒自动隐藏、进度条上滑取消阈值 44dp 且可逆、双击连续累加、图形化亮/音量 HUD 与自动亮度恢复、双加载圈去重、`SelectionRow`/重播热区 ≥48dp、`QueueActionButton` 禁用态、接入 `PlayMode.icon` 与队列面板关闭逻辑修正、TalkBack `stateDescription`/`liveRegion` 与弹窗关闭焦点恢复。
- [PlaybackSession.kt](../../feature/player/src/main/java/com/privateplayer/feature/player/PlaybackSession.kt)、[FocusPlaybackEngine.kt](../../feature/player/src/main/java/com/privateplayer/feature/player/FocusPlaybackEngine.kt)、[MpvMedia3Player.kt](../../core/playback/src/main/java/com/privateplayer/core/playback/session/MpvMedia3Player.kt)：`PlayMode` 持久化并与 `autoPlayNext` 解耦冲突；Media3 仅在队列存在上下集时声明切集命令。

### 5. Wi-Fi 面板与 Web UI 精修（`:feature:importer`、`:data`）
- [QrCode.kt](../../feature/importer/src/main/java/com/privateplayer/feature/importer/QrCode.kt)、[WifiImportSheet.kt](../../feature/importer/src/main/java/com/privateplayer/feature/importer/WifiImportSheet.kt)、[ImportViewModel.kt](../../feature/importer/src/main/java/com/privateplayer/feature/importer/ImportViewModel.kt)：二维码 ≥4 模块静区 + 浅色边框 + 异常降级 + 多 IP 切换标注；修复口令开关双重缩进、支持口令一键复制与偏好持久化、主按钮全宽、风险提示按口令态降噪。
- [index.html](../../data/src/main/assets/web-upload/index.html)、[style.css](../../data/src/main/assets/web-upload/style.css)、[app.js](../../data/src/main/assets/web-upload/app.js)、[WebUploadRequestHandler.kt](../../data/src/main/java/com/privateplayer/data/webupload/WebUploadRequestHandler.kt)：读取 `pinRequired` 动态修正底部安全提示；统一 `/auth` 深浅主题令牌与品牌视觉；修复 `--text-tertiary` 双主题 WCAG AA 对比度（>5.4:1）；桌面上传区独立滚动、行菜单临底向上翻转；窄屏保留空间与工具栏换行、粗指针触控 ≥44px；高对比焦点框、主题切换播报与 `Escape` 焦点归还；上传/删除后刷新可用空间与 `401` 自动回登录页。

## 三、新增/更新测试

- `core/playback/src/test/java/com/privateplayer/core/playback/session/MpvMedia3PlayerCommandsTest.kt`
- `feature/player/src/test/java/com/privateplayer/feature/player/PlaybackModePolicyTest.kt`
- `feature/player/src/test/java/com/privateplayer/feature/player/PlayerGesturesTest.kt`
- `feature/settings/src/test/java/com/privateplayer/feature/settings/TrashRetentionTest.kt`
- `feature/settings/src/test/java/com/privateplayer/feature/settings/TrashViewModelTest.kt`
- `feature/settings/src/test/java/com/privateplayer/feature/settings/SettingNumberTest.kt`
- `feature/importer/src/test/java/com/privateplayer/feature/importer/ImportViewModelTest.kt`
- `data/src/test/java/com/privateplayer/data/webupload/WebAuthProtectionTest.kt`

## 四、执行验证记录

- **执行环境**：Windows，JDK 21（`C:\Program Files\Android\openjdk\jdk-21.0.8`），Android SDK Platform 37 / Build-Tools 36.0.0。
- **验证命令**：
  1. `.\gradlew.bat testDebugUnitTest lintDebug :app:assembleDebug --continue`
  2. `.\gradlew.bat :core:playback:testDebugUnitTest :feature:player:testDebugUnitTest :app:testDebugUnitTest lintDebug :app:assembleDebug`
- **实际输出**：所有业务模块单测（含 `CopyResourceGateTest`）、全仓根 `lintDebug` 与 `:app:assembleDebug` 全部通过（`BUILD SUCCESSFUL`）。仅既有 `:core:datastore:testDebugUnitTest` 受 Windows `File.renameTo` 平台限制。
- **验证结论**：通过。
- **已知限制**：平板双栏、回收站手势、Web UI 移动端响应式与亮画面视频遮罩对比度需真机/实机浏览器进一步目视验收。
