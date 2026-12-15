# 0044 Wi-Fi 导入 Web UI 视觉与交互升级

- 状态：已执行
- 生效版本：1.5.1（`versionCode = 10501`）
- 影响范围：`data/src/main/assets/web-upload/{index.html,style.css,app.js}`、`data/src/main/java/com/privateplayer/data/webupload/WebUploadRequestHandler.kt`、`app/build.gradle.kts`

## 一、背景

原有 Wi-Fi 文件传输网页采用平铺两栏加分隔线的简陋表单布局，缺少品牌辨识度、文件类型视觉区分、目录内检索与排序、实时上传速率与手机剩余空间提示；行内「管理」使用原生折叠纵向撑开整行造成布局抖动，操作完成也缺少直观的视觉反馈。

## 二、方案与实施

### 1. 品牌与深浅双主题设计系统
- 顶部采用粘性磨砂导航栏，嵌入 ZeroPlayer「分光棱镜」原生 SVG 标志及同源内联 SVG Favicon（消除 `/favicon.ico` 404）；浅色为冷瓷紫灰底 + 纯白卡片 + 轻阴影，暗色按明度分层并采用深灰表面避免纯黑眩光。
- 新增右上角浅色/深色主题手动切换按钮（持久化至 `localStorage`，默认跟随系统 `prefers-color-scheme`）与手机可用空间胶囊。

### 2. 双栏卡片工作台与交互增强
- **上传工作台（左侧粘性卡片）**：
  - 目标路径展示升级为带图标路径卡片；拖放区增加清晰视觉层次并新增**全窗口文件拖放覆盖层**（拖文件进入页面任意区域即可松手加入队列）。
  - 传输队列卡片新增语义状态药丸与自定义原生 `<progress>` 样式（保留全部既有 DOM/ARIA 契约）；上传中在 `.progress-label` 实时附加传输速率（如 `传输进度 42% · 18.5 MiB/s`）；HTTP 明文无鉴权风险提示升级为带图标的柔和琥珀警示条。
- **手机文件管理（右侧卡片）**：
  - 新增当前目录条目计数、**目录内即时搜索框**（带一键清除，切目录自动清空）与 **5 种排序方式**（名称升降、最新修改、文件大小升降，文件夹始终置顶并持久化记忆）。
  - 按类型区分柔和色底 SVG 图标（文件夹、视频、字幕、音频、图片、普通文件），直观识别媒体与字幕。
  - `<details class="entry-management">` 升级为绝对定位浮动弹出菜单，支持同屏互斥展开、点击外部或按 `Escape` 自动收起，不再纵向撑开文件行；删除操作使用柔和警示红。
- **即时反馈与弹窗**：新增右下角非侵入式 Toast 通知；`<dialog>` 增加柔和背景模糊遮罩与入场动效（遵守 `prefers-reduced-motion`），目录移动选择器为返回上级和子文件夹添加图标。

### 3. 后端向后兼容增强
- `WebUploadRequestHandler.kt` 的 `GET /api/config` 附加 `freeBytes`（前端在字段缺失时自动隐藏空间胶囊，不破坏既有单测和 WebView 夹具）；`entryJson` 为非目录条目附加 `isVideo` 标识。
- 严格保留 `WebUploadPageInstrumentedTest` 依赖的全部选择器、状态名、进度条属性与操作按钮文案契约。

## 三、改动文件清单

- `data/src/main/assets/web-upload/index.html`
- `data/src/main/assets/web-upload/style.css`
- `data/src/main/assets/web-upload/app.js`
- `data/src/main/java/com/privateplayer/data/webupload/WebUploadRequestHandler.kt`
- `app/build.gradle.kts`（默认版本升级至 `1.5.1` / `10501`）

## 四、执行验证记录

- **执行环境**：Windows，Node.js、Chrome DevTools MCP（无头本地预览）、Android Studio JBR 17+，AGP 9.5.1 / KSP 2.3.14。
- **验证命令与手段**：
  1. `node --check data/src/main/assets/web-upload/app.js`：语法检查通过，0 报错。
  2. 本地 Mock HTTP 服务 + `chrome-devtools` MCP 实景渲染验证：
     - 桌面浅色（`1280×820`）、桌面深色（切换 `#theme-toggle`）、移动端窄屏（`390×844`）三组整页截图复核，布局层级、对比度、图标、浮动菜单、搜索排序同行对齐均正常。
     - 脚本实测点击空白关闭浮动菜单（剩余打开菜单数 `0`）、搜索过滤（`7 -> 2 -> 7`）、按大小降序排序（文件夹置顶）、上传至 `completed` / `已保存` 且进度条隐藏。
     - 控制台检查：`list_console_messages` 返回 `<no console messages found>`（0 Error / 0 404）。
  3. `.\gradlew.bat testDebugUnitTest lintDebug :app:assembleDebug :app:compileDebugAndroidTestKotlin`：
     - `BUILD SUCCESSFUL in 2m 10s`（738 tasks），全部单元测试（211 个用例）、14 模块 `lintDebug`、Debug APK 打包与 `androidTest` 编译均通过。
- **验证结论**：通过。
- **已知限制与后续建议**：
  - 未在实体 Android 设备上运行 `WebUploadPageInstrumentedTest`（需可丢弃设备/模拟器并带 `-PallowDestructiveConnectedTests=true`），建议后续在真实局域网多浏览器（Safari / Edge / Chrome 桌面与手机端）核对大文件上传速率显示与移动端触控体验。
