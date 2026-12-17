# 0065：首页已读进度细线

- 状态：已执行
- 生效版本：`1.9.8`（`versionCode = 10908`）
- 影响范围：首页影片行的已读进度
- 前置：`0064`
- 替代：替换 `0064` 的 96dp 短条

## 背景

96dp 的短灰条和右侧百分比是分开的。看到 1% 时，紫色只剩一个点，灰条却很长，行高也被多撑出一截。

## 方案

时长和大小仍在一行，百分比靠这一行的右侧，各行的数字对齐。进度改成紧贴这行、铺满文字宽度的 2dp 细线：轨道用轮廓色，已读部分用正文色，圆头。未播放和已看完的行不显示。

## 实施

- `feature/home/src/main/java/com/privateplayer/feature/home/FileTreeRow.kt`
- `app/build.gradle.kts`、`docs/CHANGELOG.md`、`docs/README.md`

## 执行验证记录

- 执行环境：Windows。`JAVA_HOME` 指向 Android Studio JBR。
- 验证命令与结果：`:feature:home:compileDebugKotlin` 与 `:app:assembleRelease` 成功。产物 `app/build/outputs/apk/release/app-release.apk`，31,756,575 字节，2026-12-17 20:14。`aapt2 dump badging`：`versionName=1.9.8`，`versionCode=10908`。
- 已知限制：没有在真机上再看首页列表。
