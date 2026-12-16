# 0048 稳定 Web 上传监听端口释放测试

- 状态：已执行
- 生效版本：无版本变更（仅测试稳定性修复，不改变已发布程序行为）
- 影响范围：`data/src/test/java/com/privateplayer/data/webupload/WebUploadListenersTest.kt`、`docs/README.md`

## 一、背景

GitHub Actions Linux 运行 `:data:testDebugUnitTest` 时，`WebUploadListenersTest.busyAddressIsSkippedAndAllFailuresDoNotRecoverOrAdvertise` 在 `assertCanBind(ethernet, port)` 偶发 `BindException: Address already in use`。监听器已关闭，但测试客户端读取 EOF 后立即关闭，Linux 内核中的已接受连接可能短暂处于 `FIN_WAIT_2`，端口尚未完全释放；Windows 本地时序不同，因此本地通过而 CI 失败。

## 二、方案与实施

- 将 `assertCanBind` 改为最多等待 5 秒、每 20ms 重试设置 `SO_REUSEADDR` 并绑定原地址/端口；若监听器仍占用端口，5 秒后抛出最后的 `BindException` 失败，不掩盖真实泄漏。
- 不改生产监听器实现；客户端与服务端关闭后的 TCP 状态回收由内核完成。

## 三、主要改动文件

- `data/src/test/java/com/privateplayer/data/webupload/WebUploadListenersTest.kt`
- `docs/changes/0048-web-listener-test-port-release.md`、`docs/README.md`

## 四、执行验证记录

- 执行环境：Windows 10（10.0.26300），JDK 17（Android Studio JBR）。
- 验证命令：`./gradlew :data:testDebugUnitTest --console=plain`（`JAVA_HOME` 指向 Android Studio JBR）。
- 实际结果：本地 Windows `BUILD SUCCESSFUL in 12s`；本次推送将触发 GitHub Actions `main` CI 在 Linux 上复跑同一测试集，以 Linux 结果确认修复。
- 已知限制：Windows 本地不会复现 Linux `FIN_WAIT_2` 时序，最终以 GitHub Actions 单元测试通过为准。
