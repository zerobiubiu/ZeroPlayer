# 0063：影片预览进度条

- 状态：已执行
- 生效版本：`1.9.6`（`versionCode = 10906`）
- 影响范围：首页影片预览、搜索结果封面、详情页封面上的已读进度
- 前置：无协议变化

## 背景

封面底部用的是系统线性进度条：贴着下边，两端被圆角切掉，颜色是一块靛蓝，右下角时长还压在条上。在 112×63 的预览里，这条不像进度，像一条没对齐的边。

## 方案

进度改成封面内侧的细条。左右和底部都离开圆角，轨道是半透明黑，已读部分是琥珀，两端收成圆头。有时长时，时长标抬到细条上方，不再叠在一起。

## 实施

- `core/design/src/main/java/com/privateplayer/core/design/components/MediaComponents.kt`
- `app/build.gradle.kts`、`docs/CHANGELOG.md`、`docs/README.md`

## 执行验证记录

- 执行环境：Windows。`JAVA_HOME` 指向 Android Studio JBR。
- 验证命令与结果：`:core:design:compileReleaseKotlin` 与 `:app:assembleRelease` 成功。产物 `app/build/outputs/apk/release/app-release.apk`，31,756,163 字节，2026-12-17 20:03。`aapt2 dump badging`：`versionName=1.9.6`，`versionCode=10906`。
- 已知限制：没有在真机上看浅色封面和深色封面上的对比。
