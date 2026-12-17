# 0060：传输队列按保存过程显示

- 状态：已执行
- 生效版本：`1.9.3`（`versionCode = 10903`）
- 影响范围：`web/upload` 的会话状态、上传队列和目录排序
- 前置：`0059`。不改上传协议，不改保存中不显示百分比的契约

## 背景

手机已经收下文件并开始保存时，队列仍写「已接收，正在查询保存状态」。这句话描述的是浏览器在问状态，不是手机在做什么。摘要只写「3 个文件」，看不出有几个正在保存。当前目录已经写在「保存到」里，每一行又重复「目标：根目录」，长文件名被挤成省略号。排序用系统下拉层，打开后盖住文件列表。

## 方案

- 手机返回任务号后，该行进入「正在保存」，进度条保持不定状态。随后的查询只把状态更新成手机返回的「等待保存 / 正在保存 / 已保存」。
- 字节发送结束、保存还在进行时，提示「文件已传到手机，正在保存。」不再说本次传输已经结束。
- 摘要分别计数待上传、正在传输、正在保存、需要处理和已保存。
- 目标文件夹与当前目录相同时不重复显示。队列文件名最多两行。发送栏加宽到 28rem。
- 排序改成页内菜单。查询失败先重试两次，仍失败才标成未知并停下来。
- 接收成功后刷新一次当前目录，保存结束再刷新一次。

## 实施

- `web/upload/src/services/session/store.ts`
- `web/upload/src/features/uploads/UploadColumn.tsx`
- `web/upload/src/features/files/FilesColumn.tsx`
- `web/upload/src/pages/transfer/bench.css`
- `app/build.gradle.kts`、`docs/CHANGELOG.md`、`docs/README.md`

## 执行验证记录

- 执行环境：Windows，Bun 1.4.5。工作目录 `web/upload`。
- 验证命令与结果：
  - `bun run test`：架构门禁通过，24 个源文件，最大深度 3，违规 0。Vitest 8 个文件、34 个测试通过。保存中仍显示「正在保存」且不出现百分比。
  - `JAVA_HOME` 指向 Android Studio JBR，`:app:assembleRelease` 成功。产物 `app/build/outputs/apk/release/app-release.apk`，31,797,463 字节，2026-12-17 19:21。`aapt2 dump badging`：`com.privateplayer.media`，`versionName=1.9.3`，`versionCode=10903`，`native-code=arm64-v8a`，无 debuggable。`apksigner verify --print-certs`：CN=ZeroPlayer，SHA-256 `d18d02ab458741b3b9cda763ff8c7771988cd6378681ac7777e8b71d0e1358cb`。包内 `assets/web-upload/app.js`（268,909 字节）含「正在保存」「文件已传到手机，正在保存。」「个正在保存」「files-sort」，不含「正在查询保存状态」。
- 已知限制：手机上已安装的仍是上一包里的页面，需要安装这个 APK 才会换掉。没有在设备上重跑仪器测试，也没有用多 GB 文件实测保存轮询。
