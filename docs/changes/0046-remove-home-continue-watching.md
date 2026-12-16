# 0046 移除首页顶部「继续观看」条带

- 状态：已执行
- 生效版本：1.6.1（`versionCode = 10601`）
- 影响范围：`feature/home`、`domain`、`data`、`core:database`、`docs`
- 前置变更：[0045 整体与现代 UI/UX 设计优化](0045-modern-design-optimization.md)

## 一、背景

v1.6.0 在首页根目录顶部按播放进度展示最多 3 条「继续观看」卡片。实际使用中用户要求首页不要在最上方显示该区域，进入首页应直接看到当前目录内容。播放进度断点续播与首页列表内的进度百分比继续保留，不受影响。

## 二、方案与实施

- **首页界面**：移除 `ContinueWatchingStrip`、`ContinueWatchingCard` 及其列表头项、空态判断、横向懒加载与进度条依赖；根目录直接展示文件列表或空态。
- **首页状态与 ViewModel**：删除 `ContinueWatchingItem`、`HomeUiState.continueWatching`、`continueWatchingFlow`、`removeContinueWatching` 及对应合并参数。
- **数据层接口**：移除 `MediaRepository.observeContinueWatching` / `clearContinueWatching`、`MediaDao` 对应查询与 `MediaRepositoryImpl` 实现，避免保留不再使用的接口；`clearAllPlaybackProgress`、播放记录、断点续播与文件列表进度展示保持不变。
- **文案与测试**：删除 4 条仅用于继续观看的字符串资源；更新首页单元测试与仪器化测试替身，移除继续观看查询覆盖。

## 三、主要改动文件

- `feature/home/src/main/java/com/privateplayer/feature/home/{HomeScreen,HomeViewModel}.kt`
- `feature/home/src/main/res/values/strings.xml`
- `feature/home/src/test/java/com/privateplayer/feature/home/HomeViewModelTest.kt`
- `domain/src/main/java/com/privateplayer/domain/repository/Repositories.kt`
- `data/src/main/java/com/privateplayer/data/repository/MediaRepositoryImpl.kt`
- `core/database/src/main/java/com/privateplayer/core/database/dao/MediaDao.kt`
- `app/src/androidTest/java/com/privateplayer/media/{AndroidTestFakes,DetailSettingsInstrumentedTest,FileMenuAndDetailActionsInstrumentedTest}.kt`
- `feature/detail/src/test/java/com/privateplayer/feature/detail/MediaDetailViewModelTest.kt`
- `app/build.gradle.kts`、`docs/CHANGELOG.md`、`docs/README.md`、`docs/architecture/{overview,feature-status}.md`、`docs/design-optimization/{README.md,overall-design-proposal.md}`

## 四、执行验证记录

- 执行环境：Windows 10（10.0.26300），JDK 17（Android Studio JBR），Android Platform 37，Build-Tools 36.0.0。
- 验证命令：`./gradlew testDebugUnitTest lintDebug :app:assembleDebug :app:compileDebugAndroidTestKotlin :app:assembleRelease --console=plain`（`JAVA_HOME` 指向 Android Studio JBR）。
- 实际结果：`BUILD SUCCESSFUL in 2m 22s`（1252 actionable tasks：383 executed、21 from cache、848 up-to-date）；单元测试、Lint、Debug/Release 构建与仪器化测试编译全部通过；历史 `HomeViewModelTest` 中继续观看断言移除后通过。
- 已知限制与后续验证建议：设备级测试仍受无设备/模拟器限制；首页真机滚动与空态需在设备验收时确认。
