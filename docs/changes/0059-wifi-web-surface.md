# 0059：收紧 Wi-Fi 传输页版面

- 状态：已执行
- 生效版本：`1.9.2`（`versionCode = 10902`）
- 影响范围：`web/upload/src/pages/transfer/`、`web/upload/src/features/files/`、`web/upload/src/features/uploads/`、`data/src/main/assets/web-upload/`
- 前置：`0058`。不改七层边界，不改上传、保存进度和删除身份契约

## 背景

`0058` 的页面用深色发送区和浅色目录并置，再加虚线框、圆角胶囊和彩色图标底。这些零件各自完整，接缝和空白对不齐，看起来像还没设计完。

## 方案

- 两栏共用一个底色。顶栏、栏标题和每一行用同一条分隔线通到栏边，竖线只分栏，不再分两种材料。
- 控件只保留一种圆角和一种高度。主按钮是实心，次按钮是线框，行内操作是文字。图标不再铺彩色底。
- 提示从色块改成分隔线下面的一段说明。短暂反馈贴在顶栏下面，不再盖住搜索框。
- 窄屏仍先上传再看目录。宽屏仍是左发送、右目录。

## 实施

- `web/upload/src/pages/transfer/bench.css`
- `web/upload/src/pages/transfer/TransferPage.tsx`
- `web/upload/src/features/files/FilesColumn.tsx`
- `web/upload/src/features/uploads/UploadColumn.tsx`
- `app/build.gradle.kts`、`docs/CHANGELOG.md`、`docs/README.md`

## 执行验证记录

- 执行环境：Windows，Bun 1.4.5。工作目录 `web/upload`。浏览器为已连接的 Chrome。
- 验证命令与结果：
  - `bun run test`：架构门禁通过，24 个源文件，最大深度 3，违规 0。Vitest 8 个文件、34 个测试通过。
  - `bun run build`：`tsc --noEmit` 通过，Vite 7.3.8 构建成功。`index.html` 1.46 kB，`app.js` 268.26 kB，`style.css` 12.83 kB，已复制到 `data/src/main/assets/web-upload/`。
  - 浏览器：1280 宽确认两栏同一底色、标题线和文件行线对齐；390×844 确认先上传、队列、目录行和深色主题。顶栏提示不再盖住搜索框。控制台无 error / warn。
- 已知限制：没有连接 Android 设备，没有跑仪器测试，也没有在第二台设备上做真实拖放。
