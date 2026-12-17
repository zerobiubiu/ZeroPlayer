# 文档中心

本目录是项目文档的唯一入口：索引、规范、要求都在这里。

## 一、文档索引

版本变更：[CHANGELOG.md](CHANGELOG.md)。当前版本：**1.9.8**（`versionCode = 10908`）。

### architecture/（现状文档，随系统演进更新）

| 文档 | 内容 |
|---|---|
| [overview.md](architecture/overview.md) | 工程架构：模块划分、依赖方向、数据流、导航结构 |
| [storage-and-import.md](architecture/storage-and-import.md) | 私有存储布局、流式导入、断点续传、WorkManager 恢复、失败语义 |
| [playback-abstraction.md](architecture/playback-abstraction.md) | 播放引擎抽象、libmpv 适配、生命周期、打包与能力边界 |
| [mpv-integration-feasibility.md](architecture/mpv-integration-feasibility.md) | MPV / libmpv 集成可行性验证报告（含证据与结论） |
| [feature-status.md](architecture/feature-status.md) | 功能完成度、已知限制、下一阶段清单 |
| [release-pipeline.md](architecture/release-pipeline.md) | 版本规则、标签触发发行、签名密钥管理与产物校验 |

### decisions/（架构决策记录）

| 编号 | 决策 |
|---|---|
| [0001](decisions/0001-modular-compose-architecture.md) | 多模块 + Compose + Hilt + Room + DataStore 的工程形态 |
| [0002](decisions/0002-logical-folders.md) | 旧逻辑文件夹方案；已由 [0006](decisions/0006-private-file-tree.md) 替代 |
| [0003](decisions/0003-mock-playback-first.md) | 先完成引擎抽象与 Mock，再验证 libmpv 后接入 |
| [0004](decisions/0004-import-resume-with-workmanager.md) | 导入任务持久化 + WorkManager 恢复 + 字节级续传 |
| [0005](decisions/0005-toolchain-agp9-builtin-kotlin.md) | 工具链：AGP 9.5 / 内置 Kotlin / KSP 2.3 / compileSdk 37 |
| [0006](decisions/0006-private-file-tree.md) | 私有文件树取代逻辑归档；保留旧数据 |

### changes/（不可变变更记录，定稿后不重写）

| 编号 | 变更 |
|---|---|
| [0001](changes/0001-initial-implementation.md) | 第一阶段实现：工程、设计系统、核心页面、数据层、导入链路、播放抽象、MPV 验证页 |
| [0002](changes/0002-web-upload-and-settings.md) | 局域网网页上传、静态资源打包及设置页选择与数值输入 |
| [0003](changes/0003-libmpv-playback.md) | libmpv 接入、ZeroPlayer 更名与图标、容量单位修正及验证 |
| [0004](changes/0004-arm64-only.md) | ARM64 单架构打包、体积变化及兼容性验证 |
| [0005](changes/0005-file-tree-transfer.md) | 私有文件树、任意文件传输、系统分享和播放器交互 |
| [0006](changes/0006-media3-session.md) | Media3 系统会话、后台播放与 libmpv 单实例生命周期，含系统控制中心和锁屏实景证据 |
| [0007](changes/0007-open-source-release.md) | 开源发布：新图标、GPL-3.0、标签驱动的 CI/CD 发行流水线与仓库配置 |
| [0008](changes/0008-player-ui-and-settings.md) | 关闭播放页即结束播放、字幕记忆、播放页重排与异形屏、速度自适应滑动、设置二级页面 |
| [0009](changes/0009-instrumentation-test-compile-fix.md) | 修复 B-01 仪器化测试编译：设置二级页测试、字幕接口替身、服务启动器构造 |
| [0010](changes/0010-media-session-test-contract.md) | 更新 MediaSessionLifecycle 测试契约：关闭停服、重开新会话、断点与 playCount |
| [0011](changes/0011-settings-immediate-save.md) | 设置保存模型统一为即时生效：删除逐行“保存”按钮、非法值不落库、写入串行保序 |
| [0012](changes/0012-player-panels.md) | 播放器面板语义与沉浸式：单选/动作/导航/状态区分、面板窗口隐藏系统栏、移除技术行 |
| [0013](changes/0013-player-entries-queue.md) | 播放器入口归位与真实播放队列：顶栏比例/旋转分离、播放队列渲染与受控跳转 |
| [0014](changes/0014-ui-menu-and-detail-actions.md) | 菜单分组与详情页文件操作：信息/传输/管理/危险分组、详情更多菜单五项操作、播放安全停止 |
| [0015](changes/0015-copy-layer-terminology-wifi-risk.md) | 术语统一、模块文案资源层与门禁、Wi-Fi 无鉴权风险独立警示块（阶段 1E：F-10/F-14/F-09） |
| [0016](changes/0016-landscape-verification.md) | 横屏渲染验证：F-27 模拟器不复现，以证据关闭并标注真机残余风险（阶段 1F） |
| [0017](changes/0017-settings-ia-numeric-forms.md) | 设置一级按任务重组为 5 入口、数值紧凑行+编辑对话框、范围提示按需显示（阶段 2A：F-18/F-26/F-29） |
| [0018](changes/0018-home-header-rows-move-path.md) | 首页标题/面包屑去重并入统一顶栏、目录行单行、移动路径根目录文案（阶段 2B：F-01/F-24/F-30/F-23/F-04） |
| [0019](changes/0019-detail-info-grouping-bitrate.md) | 详情信息四组分组、探测轨道移入文件信息、码率 Mbps 换算、chips 去重（阶段 2C：F-25/F-06/F-07/F-15） |
| [0020](changes/0020-about-import-notices-error-state.md) | 关于页技术信息归位+开源许可入口、导入通知列表化与可行动失败、错误态标题与返回上级（阶段 2D：F-08/F-12/F-39） |
| [0021](changes/0021-component-convergence.md) | 开关单目标、播放器 Token、触控 ≥48dp、死组件清理（阶段 2E：F-33/F-34/F-36/F-31，F-32 核验） |
| [0022](changes/0022-wifi-permission-copy-feedback.md) | Wi-Fi 权限拒绝去设置恢复、复制地址全版本统一反馈（阶段 2F：F-13/F-40） |
| [0023](changes/0023-multi-select-batch.md) | 文件树长按多选与批量删除/移动、逐项部分失败结果（阶段 2G：F-41） |
| [0024](changes/0024-copy-details-icon-radius.md) | 空状态/不支持提示/标点/行菜单噪声/图标圆角规则（阶段 3：F-02/F-03/F-05/F-11/F-28/F-35） |
| [0025](changes/0025-private-file-and-import-integrity.md) | 按所选对象删除、本机放弃导入、已提交删除清理字幕与字幕原子发布 |
| [0026](changes/0026-player-subtitles-and-navigation.md) | 播放手势/反馈/倍速、字幕外观与每片延时、断点策略、设置与根导航；1.1.0 公共验收及历史证据边界 |
| [0027](changes/0027-observed-duration-and-resume.md) | 未探测到时长的视频在保存进度时补齐实测时长；真实 libmpv 中途续播、片尾重开及 Room 边界验证 |
| [0028](changes/0028-speed-picker-and-launcher-icon.md) | 左下倍速按钮、轻点选速与按住滑选；新版自适应启动图标及设备验证 |
| [0029](changes/0029-home-material-file-icons.md) | 首页文件按文件名、扩展名与当前主题显示 Material Icon Theme 图标；选中态保持原有操作 |
| [0030](changes/0030-wifi-upload-and-interfaces.md) | Wi-Fi 传输的手机面板、浏览器文件管理和多局域网 IPv4 地址监听 |
| [0031](changes/0031-web-upload-retry-scope.md) | 网页上传的单项重试与批量边界；真实 HTTP、私有文件树和 Room 对照 |
| [0032](changes/0032-web-upload-save-progress.md) | 网页上传区分发送字节与手机保存状态；打包资源的 WebView 进度回归 |
| [0033](changes/0033-settings-navigation-hilt-bindings.md) | 修复底部「设置」入口闪退；Hilt 绑定的构建约束、覆盖安装与真实导航回归 |
| [0034](changes/0034-speed-fan-live-preview.md) | 左下四分之一扇面、按住真实试播与跨档震动；精确原速恢复及实机证据 |
| [0035](changes/0035-ui-copy-density-audit.md) | 全项目文案密度规范与逐页留删台账；独立风险、错误和无障碍信息保留 |
| [0036](changes/0036-launcher-vector.md) | 原 SVG 启动图标改用原生矢量；普通/圆形与单色层在同一系统遮罩下对照 |
| [0037](changes/0037-import-failure-recovery.md) | 导入失败的原因、恢复操作及设备验证 |
| [0038](changes/0038-compact-speed-fan.md) | 单手倍速扇面、主动滑回 1×、指尖键帽与实时倍速反馈；轨迹和设备证据 |
| [0039](changes/0039-official-release-verification.md) | 正式发行门禁：缺少签名配置即停止，核对唯一证书、实际包名与版本、ARM64 和可调试属性 |
| [0040](changes/0040-session-command-release.md) | 媒体会话关闭：未执行的命令先清理倍速票据再通知取消，区分正常切源与关闭丢弃 |
| [0041](changes/0041-draft-native-relink.md) | 正式发行改为草稿与终审两步；提供原生对应源码、静态库、JNI 对象及可重链接材料 |
| [0042](changes/0042-cinema-prism-launcher-icon.md) | 启动图标更换为「分光棱镜」原生矢量，支持浅色冷月瓷底与夜间黑曜暗底及单色主题层 |
| [0043](changes/0043-comprehensive-player-optimization.md) | 1.5.0 全链路优化：播放内核与 Media3、倍速剩余时间、增强外部字幕与实时调节、定时关闭、首页排序/搜索/进度百分比、存储与 Wi-Fi 优化、R8 裁剪及 KSP 2.3.14 升级 |
| [0044](changes/0044-wifi-web-ui-redesign.md) | 1.5.1 Wi-Fi 导入 Web UI 重设计：分光棱镜品牌、深浅手动主题、文件类型图标、搜索与排序、浮动管理菜单、全窗口拖放、上传速率与可用空间展示 |
| [0045](changes/0045-modern-design-optimization.md) | 1.6.0 整体与 UI/UX 现代化：暗色播放域与播放操控、首页续播/双视图/底部操作栏/全局搜索、回收站与撤销、隐私与安全、Wi-Fi 二维码与访问口令、自适应双栏与共享轴转场 |
| [0046](changes/0046-remove-home-continue-watching.md) | 1.6.1 移除首页顶部「继续观看」条带及相关数据接口，直接展示当前目录列表 |
| [0047](changes/0047-landscape-player-fullscreen.md) | 1.6.2 横屏/非 Compact 宽度下播放页隐藏左侧导航轨，视频铺满窗口 |
| [0048](changes/0048-web-listener-test-port-release.md) | 稳定 Web 上传监听端口释放测试：Linux 关闭连接短暂 `FIN_WAIT_2` 时等待端口释放后重试绑定 |
| [0049](changes/0049-p0-ui-safety-fixes.md) | 第 1 批 P0 UI 止血与数据安全修复：立即删除确认、Web 回收站与口令限流、存储口径、播放器浮层/居中/PiP/锁屏、浅色对比度与首页去重 |
| [0050](changes/0050-ui-polish-and-webui-refinement.md) | 第 2 批设计系统收敛与全页 / Web UI 质感打磨：滚动顶栏、双栏选中态、详情卡片、回收站剩余天数与批量操作、播放器微交互与队列、Wi-Fi 与 Web UI 对比度与交互 |
| [0051](changes/0051-pro-playback-and-efficiency.md) | 第 3 批 libmpv 专业播放能力与管理效率补强（1.7.0）：硬/软解切换与 Stats、捏合缩放/旋转/色彩、音频延迟与增益、章节、A-B 循环、双字幕、逐帧/截图、SAF 文件夹导入与 O(1) 续传校验 |
| [0052](changes/0052-screenshot-and-wakelock-banner.md) | 1.7.1 截屏与隐藏最近任务预览分开；暂停或播完时不再把唤醒锁协程取消误报成无法保持后台播放 |
| [0053](changes/0053-ux-polish-and-refinement.md) | 1.8.0 全链路减法、质感与手感打磨：首页封面/动线收口/去底栏、左下扇形倍速质感精修、横屏半透抽屉与非盲调悬浮面板、瞬时增量手势、起播加速与重组治理、外围页面精简 |
| [0054](changes/0054-wifi-web-vite-mantine.md) | Wi-Fi 传输页改为 Vite + React + TypeScript + Mantine 构建，产物仍离线打进 APK |
| [0055](changes/0055-wifi-web-bun-boundaries.md) | Wi-Fi 传输页改用 Bun workspace，按目录、传输、平台和页面拆开 |
| [0056](changes/0056-wifi-web-single-src.md) | Wi-Fi 传输页收成一个 Bun 项目，规则仍在 `src` 下分目录 |
| [0057](changes/0057-cinema-ux-and-folder-covers.md) | 1.9.0 影院沉浸体验与首页文件夹叠卡封面：字幕抽屉统一与更多 4 格磁贴、双击微光波纹/细光柱胶囊/放大平移、单 Canvas 丝线进度条/章节磁吸/关键帧预览、文件夹胶片叠卡封面、一键夜间护眼 |
| [0058](changes/0058-wifi-web-seven-layer.md) | 1.9.1 Wi-Fi 传输页按七层严格端口注入重组，并重做浏览器页面 |
| [0059](changes/0059-wifi-web-surface.md) | 1.9.2 收紧 Wi-Fi 传输页的版面：同一底色、通栏分隔线和统一控件 |
| [0060](changes/0060-wifi-web-queue-logic.md) | 1.9.3 传输页在接收后直接进入保存状态，队列摘要分开计数，排序改用页内菜单 |
| [0061](changes/0061-wifi-import-simplify.md) | 1.9.4 Wi-Fi 导入去掉访问口令、二维码和重复提示，面板只保留启动与地址 |
| [0062](changes/0062-wifi-address-copy-row.md) | 1.9.5 Wi-Fi 地址与「复制地址」回到同一行 |
| [0063](changes/0063-home-preview-progress.md) | 1.9.6 曾把首页已读进度画进封面；由 [0064](changes/0064-home-watched-progress.md) 改回行内 |
| [0064](changes/0064-home-watched-progress.md) | 1.9.7 首页已读进度改为文件行内的短进度和百分比；短条样式由 [0065](changes/0065-home-watched-track.md) 替换 |
| [0065](changes/0065-home-watched-track.md) | 1.9.8 首页已读进度改为时长行下的通栏细线，百分比靠右 |

### troubleshooting/（长期可复现的问题）

| 编号 | 问题 |
|---|---|
| [0001](troubleshooting/0001-agp9-builtin-kotlin-traps.md) | AGP 9 内置 Kotlin 与 KSP / 第三方依赖元数据冲突 |
| [0002](troubleshooting/0002-compose-surface-long-click.md) | Material3 `Surface(onClick)` 不支持长按，需 combinedClickable |
| [0003](troubleshooting/0003-workmanager-foreground-dataSync.md) | WorkManager 前台导入在 Android 14+ 需要 dataSync 服务类型 |
| [0004](troubleshooting/0004-module-level-lint-permissions.md) | 模块级 Lint 只看本模块清单，权限与服务类型需在库模块声明 |
| [0005](troubleshooting/0005-gesture-layer-blocks-buttons.md) | 全屏手势层盖住播放器按钮时，点击事件会被手势识别消费 |
| [0006](troubleshooting/0006-ksp-parallel-hilt-bindings.md) | 设置页 Hilt 漏注册：KSP 并行构建的上游线索与 2.3.14 验证建议 |

### ui-ux-audit/（UI/UX 审计与整改）

| 文档 | 内容 |
|---|---|
| [ui-ux-audit/README.md](ui-ux-audit/README.md) | 审计报告入口（41 项问题、11 页面、设计系统） |
| [ui-ux-audit/implementation/final-regression-report.md](ui-ux-audit/implementation/final-regression-report.md) | 阶段 4 完整回归与交付报告（41 项处置、门禁、残余风险） |
| [ui-ux-audit/implementation/execution-log.md](ui-ux-audit/implementation/execution-log.md) | 各阶段实施记录（0～4） |

### design-optimization/（整体与 UI/UX 设计优化方案：v1.6.0 已执行）

| 文档 | 内容 |
|---|---|
| [design-optimization/README.md](design-optimization/README.md) | 设计优化专题目录入口与关联基线 |
| [design-optimization/overall-design-proposal.md](design-optimization/overall-design-proposal.md) | 现代化标准本地视频播放器整体与 UI/UX 设计优化方案（Material Design 3 × Apple HIG）；v1.6.1 起首页不显示继续观看，v1.6.2 起播放页横屏隐藏导航轨并铺满画面 |

## 二、文档规范

- 类型由目录体现：`architecture/` 现状、`decisions/` 决策、`changes/` 变更、`troubleshooting/` 排查。
- 编号只在目录内局部递增；现状文档使用固定文件名。
- 现状文档可更新；变更文档一旦定稿不再改写，后续变化另建文档。
- 每份文档头部写明状态与影响范围；涉及代码的给出路径。
- 源码改动必须随行写变更文档；新增文档回本索引登记。

## 三、要求

- 验证必须写清：执行环境、验证命令、实际结果、结论与残余风险。
- 文档与注释统一使用简体中文；上游代码/协议名称保留原文。
- 不把分析、日志、临时结论塞进 `AGENTS.md`；规则进 `AGENTS.md`，细节进 `docs/`。
