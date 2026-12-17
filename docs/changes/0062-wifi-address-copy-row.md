# 0062：地址与复制同一行

- 状态：已执行
- 生效版本：`1.9.5`（`versionCode = 10905`）
- 影响范围：手机 Wi-Fi 导入面板的地址行
- 前置：`0061`

## 背景

收束面板时，把「复制地址」放到了地址下面，单独占一行。地址和复制是同一次操作，应该在同一行。

## 方案

网络名称单独一行。地址和「复制地址」在下一行左右并排，按钮跟地址垂直居中。地址过长时只在左侧换行，复制按钮留在这一行的右侧。

## 实施

- `feature/importer/src/main/java/com/privateplayer/feature/importer/WifiImportSheet.kt`
- `app/build.gradle.kts`、`docs/CHANGELOG.md`、`docs/README.md`

## 执行验证记录

- 执行环境：Windows。`JAVA_HOME` 指向 Android Studio JBR。
- 验证命令与结果：`:feature:importer:compileDebugKotlin` 与 `:app:assembleRelease` 成功。产物 `app/build/outputs/apk/release/app-release.apk`，31,756,163 字节，2026-12-17 19:57。`aapt2 dump badging`：`versionName=1.9.5`，`versionCode=10905`。
- 已知限制：没有在设备上打开面板看这一行。
