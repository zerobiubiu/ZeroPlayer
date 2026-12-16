# 0047 横屏播放隐藏左侧导航轨并铺满画面

- 状态：已执行
- 生效版本：1.6.2（`versionCode = 10602`）
- 影响范围：`:app`（根导航响应式外壳）、`docs`

## 一、背景

v1.6.0 接入 `WindowSizeClass` 后，非 Compact 宽度（横屏手机、折叠屏、平板）会在根布局左侧固定显示 `NavigationRail`。进入播放页时该导航轨仍然保留，导致横屏观看时左侧出现一条占用宽度的不相关栏，视频无法铺满整个播放窗口。

## 二、方案与实施

- `PrivatePlayerRoot` 的左侧 `NavigationRail` 显示条件从 `!compact` 改为 `!compact && !isPlayerRoute`。
- 播放页路由（`Routes.PLAYER`）下不渲染导航轨；`Scaffold` 底部导航与 FAB 原本就不在播放页显示，根内容区域自然占满整个窗口，播放器维持独立暗色主题域与既有系统栏处理。
- 首页、设置等一级页面及其他二级页面的导航轨行为不变。

## 三、主要改动文件

- `app/src/main/java/com/privateplayer/media/PrivatePlayerRoot.kt`
- `app/build.gradle.kts`
- `docs/CHANGELOG.md`、`docs/README.md`、`docs/architecture/{overview,feature-status}.md`

## 四、执行验证记录

- 执行环境：Windows 10（10.0.26300），JDK 17（Android Studio JBR），Android Platform 37，Build-Tools 36.0.0。
- 验证命令：`./gradlew testDebugUnitTest lintDebug :app:assembleDebug :app:compileDebugAndroidTestKotlin :app:assembleRelease --console=plain`（`JAVA_HOME` 指向 Android Studio JBR）。
- 实际结果：`BUILD SUCCESSFUL in 1m 45s`（1252 actionable tasks：58 executed、1194 up-to-date）；单元测试、Lint、Debug/Release 构建与仪器化测试编译全部通过；Release APK 为 `versionName=1.6.2`、`versionCode=10602`，`apksigner` v2 校验通过，证书 `CN=ZeroPlayer, O=ZeroPlayer, C=CN`。
- 已知限制：当前无设备/模拟器，横屏播放页实际铺满与系统栏/异形屏留白需在真机或可丢弃模拟器上复核。
