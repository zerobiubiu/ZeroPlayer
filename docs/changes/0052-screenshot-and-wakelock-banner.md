# 0052 截屏与后台预览分开，并去掉唤醒锁误报

- 状态：已执行
- 生效版本：1.7.1（`versionCode = 10701`）
- 影响范围：隐私设置、窗口防窥、播放服务唤醒锁、播放页错误条
- 前置变更：[0045 整体与现代 UI/UX 设计优化](0045-modern-design-optimization.md)

## 一、背景

隐私页原先只有一个开关「禁止截屏与隐藏后台预览」，实现是给窗口加上 `FLAG_SECURE`。这个系统标志同时挡住截屏、录屏、投屏和最近任务缩略图，无法只藏预览而仍允许截屏。

播放页红底错误条的文案来自 `app_service_wakelock_failed`（「无法保持后台播放：%1$s」）。播放中需要 CPU 唤醒锁；暂停、播完或状态切换时，`collectLatest` 会取消上一轮续期循环。`delay` 抛出的 `CancellationException` 是 `RuntimeException` 的子类，被失败分支接住后显示成红条。播放器并没有因此主动暂停。

## 二、方案与实施

- **两个开关**：`PrivacyPreferences.blockScreenshots` 控制 `FLAG_SECURE`；`hideRecentsPreview` 只隐藏最近任务画面。默认都关闭。旧键 `privacy_secure_screen=true` 且尚未写入新键时，两项都视为开启，之后可以单独关闭。
- **只隐藏预览**：Android 13 及以上调用 `Activity.setRecentsScreenshotEnabled(false)`，前台不加 `FLAG_SECURE`。Android 12 及以下在 `ON_PAUSE` 时临时加上该标志，`ON_RESUME` 去掉；画中画期间不加，避免浮窗被遮黑。禁止截屏时标志保持开启，预览开关显示为开且不可改，说明由系统一并隐藏。
- **红条**：`wakeLockFailureDetail` 对取消异常返回空，服务重新抛出，不调用 `reportError`。真正的唤醒锁运行时失败仍显示原红条。

## 三、主要改动文件

- `domain/src/main/java/com/privateplayer/domain/model/Settings.kt`
- `domain/src/main/java/com/privateplayer/domain/repository/Repositories.kt`
- `core/datastore/src/main/java/com/privateplayer/core/datastore/PreferencesSettingsRepository.kt`
- `core/datastore/src/test/java/com/privateplayer/core/datastore/PreferencesSettingsRepositoryTest.kt`
- `feature/settings/src/main/java/com/privateplayer/feature/settings/SettingsScreen.kt`
- `feature/settings/src/main/java/com/privateplayer/feature/settings/SettingsViewModel.kt`
- `feature/settings/src/main/res/values/strings.xml`
- `core/design/src/main/java/com/privateplayer/core/design/components/Dialogs.kt`
- `app/src/main/java/com/privateplayer/media/ScreenPrivacy.kt`
- `app/src/main/java/com/privateplayer/media/PrivatePlayerRoot.kt`
- `app/src/main/java/com/privateplayer/media/playback/PlayerMediaSessionService.kt`
- `app/src/test/java/com/privateplayer/media/ScreenPrivacyWindowTest.kt`
- `app/src/test/java/com/privateplayer/media/playback/PlaybackWakeLockPolicyTest.kt`
- `app/build.gradle.kts`

## 四、执行验证记录

- 执行环境：Windows 10（10.0.26300），Android Studio JBR OpenJDK 25.0.4。
- 验证命令：`./gradlew testDebugUnitTest lintDebug :app:assembleDebug --console=plain`（`JAVA_HOME` 指向 Android Studio JBR）。去掉一处恒真空检查后补跑 `:app:compileDebugKotlin`。
- 实际结果：全量命令 `BUILD SUCCESSFUL in 1m 23s`（731 actionable tasks：41 executed、690 up-to-date）。`ScreenPrivacyWindowTest` 3 项、`PlaybackWakeLockPolicyTest` 2 项、`PreferencesSettingsRepositoryTest` 3 项失败数均为 0。补编译 `BUILD SUCCESSFUL in 14s`，无警告。
- 已知限制：Android 12 及以下没有独立的最近任务截图接口，只隐藏预览依赖离开前台时的临时 `FLAG_SECURE`，个别系统若在 `onPause` 之前就截了缩略图，最近任务仍可能闪到一帧画面。禁止截屏时，系统仍会同时隐藏预览，这是 `FLAG_SECURE` 的行为。红条若写成「无法启动前台播放服务」或「系统不允许启动前台播放服务」，则是前台服务启动失败，那条路径会真正暂停，不在本次修复内。未在真机上点按暂停和最近任务预览。
