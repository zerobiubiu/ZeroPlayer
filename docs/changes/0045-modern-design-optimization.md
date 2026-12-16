# 0045 整体与现代 UI/UX 设计优化

- 状态：已执行
- 生效版本：1.6.0（`versionCode = 10600`）
- 影响范围：`:app`、`:core:design`、`:core:database`、`:core:datastore`、`:core:storage`、`:domain`、`:data`、`:feature:home`、`:feature:detail`、`:feature:importer`、`:feature:player`、`:feature:settings`
- 方案依据：[overall-design-proposal.md](../design-optimization/overall-design-proposal.md)

## 一、背景

v1.5.1 的私有文件树与 libmpv 播放底座已经稳定，但存在六类体验断层：浅色应用主题下播放弹层眩光与局部对比度不足；首页单视图、缺少续播入口与全局搜索，单项操作需回到屏幕顶部；播放器缺少锁屏拇指区解锁、智能方向、PiP、防误拖和键盘支持；删除即时永久销毁，误删无退路；缺少防截屏、应用锁和 Wi-Fi 访问口令等可选隐私防线；平板/折叠屏仍为手机单栏布局。

本变更按方案四阶段（P0 视觉收口、P1 高频体验、P2 隐私与容错、P3 自适应与验证）一次性落地，所有新增能力默认值保持克制，不恢复系统媒体库权限，不替换 `libplayer.so`，不引入 ExoPlayer。

## 二、方案与实施

### 1. P0 视觉、交互基础与设置模型

- **主题与令牌**：新增播放器独立暗色域（`PrivatePlayerTheme(darkTheme = true)`）、影院琥珀 `PrismAmber` 与 `#F2BF48` 收藏/非默认状态色；提高 `LockedIndicator` 到 72% 黑曜石底与 12sp 文本；`MediaThumbnail` 收藏徽标改为 `#F2BF48` on 60% 黑底，满足图形 3:1 与静态提示 7:1；统一 `PlayerTokens.Accent` 为靛紫 `#8E7DFF`；`TextStyle.tabular()` 用于计时、百分比、大小等动态数字。
- **组件与页面收口**：统一 `DisplaySettings` 卡片容器、详情/设置/播放器布局间距与底栏留白；修复播放页因 `LocalConfiguration` 变更重置倍速扇面状态；Home 动态 `contentPadding` 避开导入任务 FAB；Home 搜索/筛选/多选状态通过 `SavedStateHandle` 与 `rememberSaveable` 保存，配置变更不丢失。
- **设置模型与持久化**：领域设置新增 `HomeViewMode`、`PlayerOrientationMode.AUTO`、离开播放页行为（后台听音/自动 PiP/自动暂停）、应用锁超时、回收站保留策略、防截屏、锁屏隐藏片名、首次手势引导标记；DataStore 继续通过既有串行写队列即时落库。

### 2. P1 首页、详情与播放器体验

- **首页**：根目录非搜索非多选态且存在 2%–95% 进度视频时显示最多 3 条「继续观看」，可点击续播或从续播列表移除；顶栏排序面板可切换紧凑列表与影片缩略图（72×40、16:9 圆角与时长角标）；长按进入多选后底部上下文操作栏替代底部导航（详情、重命名、移动、导出/分享、删除），文件行支持横向轻滑露出高频动作；搜索栏提供「当前目录/全部文件」范围与「全部/视频/未看完/已收藏」类型筛选，全局结果带相对路径副标题。
- **详情页**：片名行新增 48dp 收藏按钮（空心/琥珀实心），补齐未识别参数占位文字样式，底部留白改为 `Spacing.xxl + navigationBarsPadding()`；删除成功后支持 Snackbar 撤销。
- **播放器**：`PlayerScreen` 外层暗色主题隔离；锁屏态单击画面唤出左下拇指区解锁胶囊（3 秒淡出）；新增「跟随视频比例」默认屏幕方向并保留本次手动旋转锁定；进度条拖动显示上浮时间码与位移气泡，上滑超过阈值取消并回弹；睡眠定时/非默认比例/字幕延时非零时对应按钮显示琥珀提示点；`supportsPictureInPicture` + 真实宽高比 PiP 参数 + 快退/播放暂停/快进 `RemoteAction`；首次一次性手势轻引导并可在设置中重看；物理键盘支持 Space/Enter、方向键、M、F、Esc。
- **共享转场**：二级页面恢复淡入+水平位移共享轴过渡，并实现预测性返回的缩放淡出过渡；播放器路由保持短淡入淡出。

### 3. P2 隐私、回收站与 Wi-Fi 传输

- **三层隐私防线**：
  - L1：`FLAG_SECURE` 动态跟随「禁止截屏与隐藏后台预览」设置，默认关闭，设置页提供一键开启引导。
  - L2：引入 `androidx.biometric`，启用后冷启动或后台超过冷却时间返回（离开即锁/30 秒/1 分钟/5 分钟）先显示黑曜石暗色遮罩，再经系统生物识别或设备凭据解锁；设置加载前同样显示黑曜石底避免闪露；后台播放会话不被应用锁中断。
  - L3：Media3 通知支持隐藏片名；存储与清理页新增「仅清除全部播放进度与续播记录」二次确认动作；Wi-Fi 服务支持可选单次 6 位数字访问口令。
- **私有回收站**：Room v4 新增 `trash_entries` 表（含迁移 3→4 与 schema 4.json）；删除先原子移动到 `files/.trash/<id>/` 并在事务内同步移除/保留媒体记录与字幕关联（停播保护沿用既有规则），返回 Snackbar 5 秒撤销；支持 7/14/30 天或删除后立即永久清理策略；`TrashCleanupWorker` 在低电量约束下每日周期清理；回收站页展示占用、还原、彻底删除与二次确认清空；导入/Wi-Fi 空间不足时提供「清空回收站释放空间」入口。
- **Wi-Fi 与导入任务**：`WifiImportSheet` 首推地址展示高对比度浅底动态二维码（内置纯 Kotlin QR 编码，无外部依赖）；开启口令后生成内存态 6 位 PIN，浏览器输入后换取 HttpOnly 临时 Session Cookie，停服即失效；未认证请求返回 401；红色明文风险提示保留。导入任务从限高 `AlertDialog` 升级为 `ModalBottomSheet`，支持全部/仅失败筛选与重试全部失败项。

### 4. P3 多形态适配与无障碍

- 引入 `material3-window-size-class`，按 `WindowWidthSizeClass` 切换：Compact 底部导航；Medium/Expanded 左侧 `NavigationRail`，Medium 内容限宽 720dp；Expanded 首页为 42%/58% 文件树-详情双栏，设置为 36%/64% 目录-子页双栏。
- 新增/调整控件均提供中文资源名与 `contentDescription`/`stateDescription`；关键触控目标保持至少 48dp；颜色状态配合图标/文字；文案继续遵守 `0035` 密度规范与 `CopyResourceGateTest` 资源门禁。

## 三、主要改动文件

- 工程与配置：`gradle/libs.versions.toml`、`app/build.gradle.kts`、`app/src/main/AndroidManifest.xml`
- 应用入口与系统集成：`app/src/main/java/com/privateplayer/media/{PrivatePlayerApplication,PrivatePlayerRoot,AppViewModel,MainActivity,Routes,TransferDialogs}.kt`、`app/src/main/java/com/privateplayer/media/playback/PlayerMediaSessionService.kt`
- 数据与领域：`core/database/**`（`TrashEntryEntity`、`TrashEntryDao`、数据库 v4 迁移）、`core/datastore/**`、`core/storage/PrivateStorage.kt`、`domain/src/main/java/com/privateplayer/domain/{model,repository}/**`、`data/src/main/java/com/privateplayer/data/{repository,di,trash,webupload}/**`
- 设计与业务界面：`core/design/**`、`feature/home/**`、`feature/detail/**`、`feature/player/**`（含 `PlayerPip.kt`）、`feature/importer/**`（含 `QrCode.kt`）、`feature/settings/**`（含 `TrashScreen.kt`、`TrashViewModel.kt`）
- 测试与文档：各模块单元测试、`app/src/androidTest/**`（含真实 Room + PrivateStorage 的 `TrashRepositoryInstrumentedTest` 与共享替身）、`docs/` 相关索引、架构、功能现状与设计优化专题文档

## 四、执行验证记录

- 执行环境：Windows 10（10.0.26300），JDK 17（Android Studio JBR），Android Platform 37，Build-Tools 36.0.0。
- 验证命令与实际输出：
  - `./gradlew testDebugUnitTest`：`BUILD SUCCESSFUL`（含新增/更新的设置、回收站、播放方向、Wi-Fi 口令、首页搜索/视图等单元测试）。
  - `./gradlew lintDebug :app:assembleDebug`：`BUILD SUCCESSFUL`，0 errors；既有 warnings 保留（版本更新提示、导出服务权限、ChromeOS ABI 等）。
  - `./gradlew :app:compileDebugAndroidTestKotlin`：`BUILD SUCCESSFUL`，仪器化测试构造与新增接口编译通过；新增 `TrashRepositoryInstrumentedTest` 覆盖单文件/目录移入与还原、目标重名拒绝覆盖、永久删除与过期清理，但当前环境无设备/模拟器，尚未执行设备用例。
- 静态与资源门禁：`CopyResourceGateTest` 随单元测试通过；Room schema `core/database/schemas/com.privateplayer.core.database.PrivatePlayerDatabase/4.json` 已生成。
- 验证结论：代码编译、单元测试、Lint 与 Debug APK 组装通过；方案中可由静态/单元测试覆盖的规则（回收站、口令鉴权、搜索筛选、方向决策、设置持久化等）已验证。
- 已知限制与残余风险：
  1. 未在实体 ARM64 设备或可丢弃模拟器上跑设备测试与逐页截图；浅色/深色播放弹层、锁屏解锁、生物识别、PiP、二维码扫码、回收站撤销与字体缩放 200% 仍需要真机/模拟器实测归档。
  2. 旧仪器化测试已恢复编译，但 `FileMenuAndDetailActionsInstrumentedTest` 中 `homeRowMenuShowsGroupedActionsAndDeleteOpensConfirm`、`selectionAndConfirmationNeverRebindAReplacementAtTheSamePath`、`detailDeleteConfirmsThenRemovesFileAndAutoBacks` 等用例仍断言本变更前的永久删除确认对话框和自动返回，`AndroidTestFakes.TestTrashRepository` 也仅是不移动文件的编译级替身；需要在设备验收时按回收站+撤销流程更新，或直接运行真实仓储用例 `TrashRepositoryInstrumentedTest`。
  3. 应用锁覆盖层保留内容树组合但以 `alpha=0` + `clearAndSetSemantics` 隐藏，锁定时会移除弹层窗口并拦截返回键；解锁后保留 NavHost、双栏选择与多选状态。该行为需真机验证首帧无闪露与系统返回/生物识别交互。
  4. 锁屏通知隐藏片名、MediaCodec 硬解、PiP 与线性马达手感依赖厂商系统行为，模拟器结果不代表真机。

## 五、后续验证建议

1. 在可丢弃 ARM64 设备/模拟器执行 `connectedDebugAndroidTest`（含 `TrashRepositoryInstrumentedTest`），并更新旧删除确认/设置页仪器化断言。
2. 对播放页在浅色与深色主题下截取弹层、锁屏态、字幕面板与旋转前后画面，复核无眩光、对比度与倍速扇面状态保持。
3. 实测图标库内置 QR 与 6 位 PIN 的浏览器扫码/登录/停服失效流程，以及 401 响应。
4. 验证回收站跨目录还原、原目录重建、字幕恢复、7/14/30 天清理与低电量周期任务。
5. 在 `fontScale = 2.0f`、TalkBack 与平板/折叠屏三档宽度下巡检文字裁剪、触控热区和双栏可用性。
