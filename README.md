<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/zeroplayer-launcher-dark.png">
    <img src="docs/assets/zeroplayer-launcher.png" width="132" height="132" alt="ZeroPlayer 启动图标：分光棱镜，三瓣旋转折光围出中央零点暗腔，浅色为冷月薰衣草瓷底、夜间为黑曜暗底">
  </picture>
</p>

<h1 align="center">ZeroPlayer</h1>

<p align="center">Android 私有影音管理与专业播放器：文件全部留在应用私有存储，播放由 libmpv 完成。</p>

<p align="center">
  <a href="https://github.com/zerobiubiu/ZeroPlayer/releases/latest"><img alt="最新版本" src="https://img.shields.io/github/v/release/zerobiubiu/ZeroPlayer?display_name=tag"></a>
  <a href="https://github.com/zerobiubiu/ZeroPlayer/actions/workflows/ci.yml"><img alt="CI" src="https://github.com/zerobiubiu/ZeroPlayer/actions/workflows/ci.yml/badge.svg"></a>
  <a href="LICENSE"><img alt="许可证" src="https://img.shields.io/badge/license-GPL--3.0--only-blue"></a>
  <img alt="Android" src="https://img.shields.io/badge/Android-8.0%2B%20%7C%20arm64-3DDC84">
</p>

## 简介

ZeroPlayer 是一款单机 Android 播放器：不扫描系统媒体库、不申请媒体权限、不做网络媒体库。用户通过系统文件选择器或局域网网页把文件复制进应用私有目录，首页以文件树管理这些文件，点击即用 libmpv 播放。

- 显示名称 ZeroPlayer；应用 ID 保持 `com.privateplayer.media`，不因更名迁移私有数据。
- 容量按 1024 进制计算并显示为 `KiB`、`MiB`、`GiB`、`TiB`。
- 只打包 `arm64-v8a` 原生库，只支持 ARM64 设备。
- 默认允许截屏，也不隐藏最近任务预览；两项在“隐私与安全”页分开开关。应用锁默认关闭。删除默认进入私有回收站，可立即撤销。

## 功能

| 模块 | 能力 |
|---|---|
| 首页 | 私有文件树；紧凑列表与影片缩略图双视图；7 种持久化排序；当前目录/全局搜索及全部、视频、未看完、已收藏筛选；底部多选操作栏与文件行横向轻滑快捷操作 |
| 导入 | SAF、系统分享及网页上传；流式续传、空间与重复检查；Wi-Fi 面板展示二维码与可选单次 6 位访问口令；导入任务底部面板支持全部/仅失败切换与重试全部失败项 |
| 播放 | libmpv 解码渲染；独立影院暗色主题域；三区双击、滑动调节、进度防误拖气泡、0.25–8× 单手倍速、音轨与字幕、画面比例、断点策略、睡眠定时和自动下一文件 |
| 播放增强 | 锁屏态拇指区解锁；屏幕方向默认跟随视频比例并可手动锁定；系统画中画（快退/播放暂停/快进）；首次手势引导；外接物理键盘快捷键 |
| 系统集成 | Media3 媒体会话、通知栏与锁屏控制、后台播放、画中画、可选隐藏锁屏通知片名；文件管理器“打开方式”、系统分享 |
| 文件与回收站 | 重命名、移动、删除、详情、导出到系统目录、系统分享；删除默认移入私有回收站并支持 5 秒撤销；7/14/30 天或立即永久删除策略；非低电量时每日周期清理与手动清空 |
| 隐私与安全 | 禁止截屏与隐藏最近任务预览分开开关。禁止截屏使用 `FLAG_SECURE`；只隐藏预览时 Android 13 及以上不拦截截屏。系统生物识别/设备凭据应用锁（离开即锁、30 秒、1 分钟、5 分钟冷却）；锁屏通知隐藏片名；Wi-Fi 单次访问口令 |
| 设置 | 观看（播放、字幕、手势与控制）、文件（文件导入、存储与清理、回收站）、应用（外观、关于、隐私与安全）三组八页；字幕外观全局保存，字幕延时按视频记忆 |
| 多形态适配 | `WindowSizeClass` 响应式布局：Compact 底部导航，Medium/Expanded 左侧导航轨，Expanded 首页与设置列表-详情双栏；播放页隐藏导航轨并铺满窗口；共享轴转场与预测性返回 |

双击画面左、右两侧可快退或快进，双击中央可播放或暂停；拖动可预览进度，拖动中向上滑可取消本次跳转。播放器控件由 Compose 绘制，字幕由 libmpv 渲染，字幕外观、延时与 ASS 作者排版见[播放与字幕](docs/changes/0026-player-subtitles-and-navigation.md)。1.6.0 的整体体验升级、回收站、隐私安全、二维码/访问口令与自适应布局见[整体与现代 UI/UX 设计优化](docs/changes/0045-modern-design-optimization.md)。

左下角的[单手倍速扇面](docs/changes/0038-compact-speed-fan.md)支持轻点选档，也可按住滑选。原地松手不改速；主动滑到任一档会立即试播，松手选定，滑回 **1×** 方块也一样。滑出扇区才撤销试播、恢复原速。紧凑的半透明扇区会随滑动方向调整换档边界，指尖旁的键帽显示候选档，画面上半部显示实际试播倍速。长按视频画面仍只临时加速。

## 截图

| 文件树 | 单手倍速（横屏） | 设置 | 系统媒体控制 |
|---|---|---|---|
| ![首页](docs/assets/app-home.png) | ![按住试播 2.5× 时，指尖旁的键帽与画面上方的倍速提示同屏显示](docs/ui-ux-audit/implementation/evidence/speed-fan-control-1.4.0.png) | ![设置](docs/assets/app-settings.png) | ![控制中心](docs/assets/media3-system-controls.png) |

播放器图来自 1.4.0 的设备验证；其余图片为既有版本示例。各版变化见[更新记录](docs/CHANGELOG.md)。

## 安装

打开本仓库的 [GitHub 正式发行页](https://github.com/zerobiubiu/ZeroPlayer/releases/latest)，在 **Assets** 中下载 `ZeroPlayer-<版本>-arm64-v8a.apk`，在手机上点开安装。

如需校验，同时下载 `ZeroPlayer-<版本>-arm64-v8a.apk.sha256`，将两份文件放在同一目录，在电脑上运行 `sha256sum -c 校验文件名`（使用下载的完整文件名）。显示 `OK` 表示 APK 与发行页提供的摘要一致。

- 需要 Android 8.0（API 26）以上、ARM64 设备；不支持 32 位 ARM 或无 ARM64 转译的 x86 模拟器。
- 正式 APK 使用项目固定的[发行签名](docs/architecture/release-pipeline.md#产物与校验)，可覆盖升级；本地调试包不是正式发行包。
- 播放器内已静态链接 libmpv、FFmpeg 等库，安装后无需额外下载解码器。
- 修改或重新链接原生库的开发者可在同一版本下载 `ZeroPlayer-<版本>-native-relink-arm64-v8a.tar.xz` 及其 `.sha256`；日常安装无需这两项。GitHub 自动生成的源码 ZIP 不含完整的原生材料。

## 构建

需要 JDK 17+、Android SDK Platform 37 与 Build-Tools 36.0.0（`local.properties` 指向本机 SDK）。

```bash
./gradlew :app:assembleDebug          # 调试包
./gradlew testDebugUnitTest lintDebug # 单元测试与静态检查
./gradlew :app:assembleRelease        # 发行包（无签名材料时使用调试签名）
```

本地构建发行包时，在仓库根目录放置 `keystore.properties`（已在 `.gitignore` 中排除）：

```properties
storeFile=/absolute/path/release.jks
storePassword=******
keyAlias=zeroplayer
keyPassword=******
```

也可以改用环境变量 `ZEROPLAYER_STORE_FILE`、`ZEROPLAYER_STORE_PASSWORD`、`ZEROPLAYER_KEY_ALIAS`、`ZEROPLAYER_KEY_PASSWORD`。

工具链：Gradle 9.6.0、AGP 9.5.1（内置 Kotlin 2.2.10）、KSP 2.3.14、compileSdk/targetSdk 37、minSdk 26。

**设备测试警告：**`connected*AndroidTest` 在本机实测会在结束后卸载被测应用、清空私有媒体。工程默认拦截该任务，只有确认使用可丢弃模拟器时才加 `-PallowDestructiveConnectedTests=true`。

原生播放库已随仓库提供；若需从源码重建，见 `tools/mpv-static/build.sh`，需要 Linux/WSL2、Android NDK r29 及脚本列出的依赖。源码版本与 SHA-256 固定在 `tools/mpv-static/sources.tsv`。

## 发布流程

1. 核对 [`app/build.gradle.kts`](app/build.gradle.kts) 的版本与[更新记录](docs/CHANGELOG.md)，确认签名材料未被 Git 跟踪；
2. 推送 `main` 并等 CI 通过，再对同一提交单独推送 `vX.Y.Z` 附注标签。[Release 工作流](.github/workflows/release.yml)验签并核对包身份，只把 APK 与摘要放入草稿；
3. 将该库对应的已验证原生材料及摘要放入同一草稿，在**该标签**上手动运行 Release。只有四项均通过复核才正式公开。

`versionCode = major × 10000 + minor × 100 + patch`，因此版本号必须严格递增。推送 `main` 或发起拉取请求会触发 `ci.yml` 的测试、Lint 与调试包构建。完整说明见 [发布流水线](docs/architecture/release-pipeline.md)。

## 工程结构

```text
app/                  唯一 Activity、系统 Intent、NavHost、MediaSessionService、应用锁与响应式外壳
core/common/          调度器、格式化、文件名规则、应用级协程作用域
core/design/          Material 3 主题、间距、组件、媒体卡片
core/database/        Room 实体/DAO/数据库（含回收站表与 v4 迁移）
core/datastore/       偏好设置仓库
core/storage/         私有存储、流式复制、元数据探测、缩略图、SAF
core/playback/        播放引擎、libmpv、Surface、SimpleBasePlayer 系统适配
domain/               模型、仓库接口、用例
data/                 文件树与数据仓库、导入 Worker、回收站与清理 Worker、局域网文件服务
feature/home|detail|importer|player|settings
tools/mpv-static/     libmpv 构建脚本、JNI 与来源清单
docs/                 架构、决策、排查、变更记录
```

依赖规则：`feature → core/domain`，`data → core*/domain`；UI 不直接接触数据库、文件系统或 MPV。

## 存储布局

```text
files/media/              首页和网页共享的私有文件树
files/.trash/<id>/payload 私有回收站条目（单文件/文件夹原子移动）
files/subtitles/<id>/     旧版或详情页单独导入的字幕副本
files/import-staging/     本机选择或分享文件的持久导入暂存
files/web-uploads/        网页上传暂存与接收恢复记录
files/import-commits/     提交身份日志（dev/ino、长度与目标路径）
cache/thumbnails/         缩略图（可清理）
databases/media.db        Room（含 trash_entries 回收站条目）
```

外部来源始终只读，取消、放弃导入及删除应用中的副本都不修改原文件。手机和网页删除均会复核此前选中的对象；回收站还原会重建原父目录并保留媒体进度、字幕关联，永久删除时才清理媒体记录与专属资源。同目录字幕和详情页单独导入的私有副本取舍不同，见[私有文件树与导入](docs/architecture/storage-and-import.md)。

## Wi-Fi 文件服务

1. 在首页目标目录点「+」→「通过 Wi-Fi 导入」→「启动服务」。Android 17 及以上需允许局域网访问。
2. 在同一局域网的设备上，扫描手机面板上的二维码，或打开列出的对应地址（`http://手机IP:8765/`）。网页可切换目录、选择或拖放多个文件上传；队列显示「已保存」才表示文件已进入手机目录。也支持下载、新建文件夹、重命名、移动和删除。
3. 面板可开启「访问口令（单次生效）」：服务启动时生成 6 位数字 PIN，浏览器需先输入口令才能换取 HttpOnly 临时会话 Cookie；服务停止后口令与会话立即失效。
4. 同时连接 Wi-Fi、以太网或可识别的热点时，面板只列出实际启动成功的地址。服务始终使用明文 HTTP；访问口令只防止同网段未授权顺手访问，**不提供传输加密**，能连接到地址或监听的设备仍可读写、删除或嗅探。仅在可信网络使用，用完后在面板或通知栏停止。

[导入失败时](docs/changes/0037-import-failure-recovery.md)，如果网页上传的暂存文件已丢失，请在网页重新选择原文件并上传；旧任务不能重试，也没有暂存可下载。如果只是目标文件夹不可用，按原路径恢复文件夹后，重试原任务即可。空间不足且回收站非空时，任务面板会提供清空回收站的入口。

## 已知限制

- 已在 Android 17 x86_64 模拟器的 ARM64 转译环境完成基础播放回归；实体 ARM 设备、低版本系统、硬件解码、系统画中画、生物识别与二维码扫码仍需真机验证，模拟器结果不等于真机表现。
- 手势、编码、字幕类型与设备组合仍按测试矩阵逐步补充；应用锁、字体缩放 200% 与平板/折叠屏双栏需在设备验收时复核。
- 文件树按目录直接列出，超大目录尚未分页。
- 局域网服务为明文 HTTP；即使启用 6 位访问口令也不具备传输加密，不应在公共或不可信网络使用。
- 设备级仪器化测试会卸载应用并清空私有数据；部分既有仪器化用例的交互断言仍待按 1.6.x 新流程在真机/模拟器更新，需要真实仓储验证时参见 `app/src/androidTest`。

## 许可证

本项目以 [GNU General Public License v3.0 only](LICENSE) 发布。

安装包静态链接 libmpv、FFmpeg、libplacebo、libass 等第三方组件。发行页的原生材料包为开发者提供对应源码、原版构建配置、JNI 对象、静态库、许可与替换重链接说明，详见[第三方声明](THIRD_PARTY_NOTICES.md)和[原生分发说明](tools/mpv-static/NOTICE.txt)。
