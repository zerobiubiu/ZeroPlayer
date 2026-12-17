# 0064：首页已读进度

- 状态：已执行
- 生效版本：`1.9.7`（`versionCode = 10907`）
- 影响范围：首页影片预览行和紧凑列表行的已读进度
- 前置：`0063` 把进度画在封面上，那是播放位置的样子。本记录把它放回文件行。
- 替代：首页上以本记录为准；`0063` 的封面细条不再使用

## 背景

首页要看的是这部片子已经看到哪里，不是播放器的进度条。影片预览把这条进度画在封面底边，看起来像正在播放。紧凑列表则是一条铺满整行的系统进度条，两端和轨道样式都发虚。

## 方案

已读进度只出现在文件名下方。轨道固定 96dp、高 4dp，圆头，已读部分用主色，右侧写百分比。未播放和已看完的行不显示。封面只留时长，不再叠进度。

## 实施

- `feature/home/src/main/java/com/privateplayer/feature/home/FileTreeRow.kt`
- `feature/home/src/main/res/values/strings.xml`
- `core/design/.../MediaComponents.kt` 恢复封面进度的原绘制，首页行不再把进度传给封面
- `app/build.gradle.kts`、`docs/CHANGELOG.md`、`docs/README.md`

## 执行验证记录

- 执行环境：Windows。`JAVA_HOME` 指向 Android Studio JBR。
- 验证命令与结果：`:feature:home:compileDebugKotlin` 与 `:app:assembleRelease` 成功。产物 `app/build/outputs/apk/release/app-release.apk`，31,756,575 字节，2026-12-17 20:09。`aapt2 dump badging`：`versionName=1.9.7`，`versionCode=10907`。
- 已知限制：没有在真机上打开首页看这一行。
