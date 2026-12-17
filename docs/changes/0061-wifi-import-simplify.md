# 0061：Wi-Fi 导入收束

- 状态：已执行
- 生效版本：`1.9.4`（`versionCode = 10904`）
- 影响范围：手机 Wi-Fi 导入面板、局域网服务鉴权、浏览器传输页底部提示
- 前置：`0060`。不改上传、保存和删除协议

## 背景

打开 Wi-Fi 导入后，启动按钮前面叠着口令开关、风险说明和一段使用说明。服务跑起来后又出现口令卡片、二维码和「当前二维码」说明，地址被挤到下面。用户不需要访问口令，也不用手机扫码。网页底部再重复一遍明文传输提示。

## 方案

- 面板未启动时只显示保存位置、可用空间和「启动服务」。局域网权限被拒绝后才出现去设置的说明。
- 服务运行后，停止按钮留在原位，下面是各网卡地址和复制。本次上传只在真有记录时出现。
- 去掉访问口令：不再生成口令、不再返回登录页、不再下发 `pinRequired`。旧的口令偏好不再读取。
- 去掉二维码和 zxing。网页去掉底部安全提示。通知改成「正在通过局域网收发文件」。

## 实施

- `feature/importer` 的 `WifiImportSheet.kt`、`strings.xml`；删除 `QrCode.kt`
- `domain` 的 `WebUploadController`、`ImportPreferences`
- `data` 的请求处理、服务控制器、前台通知
- `core/datastore` 不再读写 `import_wifi_require_pin`
- `web/upload` 的会话状态、上传栏和样式
- `app/build.gradle.kts`、`README.md`、现状文档

## 执行验证记录

- 执行环境：Windows。工作目录为仓库根与 `web/upload`。
- 验证命令与结果：
  - `web/upload` 下 `bun run test`：架构门禁通过，24 个源文件，最大深度 3，违规 0。Vitest 8 个文件、34 个测试通过。
  - `bun run build`：`app.js` 268.42 kB，`style.css` 13.51 kB，已写入 `data/src/main/assets/web-upload/`。产物不含「无需登录」。
  - `JAVA_HOME` 指向 Android Studio JBR。`:feature:importer:testDebugUnitTest`、`:core:datastore:testDebugUnitTest`、`:data:testDebugUnitTest --tests com.privateplayer.data.webupload.WebAuthProtectionTest` 与 `:app:compileDebugAndroidTestKotlin` 成功。
  - `:app:assembleRelease` 成功。产物 `app/build/outputs/apk/release/app-release.apk`，31,756,163 字节，2026-12-17 19:47。`aapt2 dump badging`：`versionName=1.9.4`，`versionCode=10904`，`native-code=arm64-v8a`。
- 已知限制：没有在设备上重跑仪器测试，也没有用第二台设备打开地址确认。明文 HTTP 的风险仍在，只是不再写在面板和网页底部。手机上已安装的仍是旧包，需要安装这个 APK。
