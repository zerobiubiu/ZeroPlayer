# 0054：Wi-Fi 传输页改为 Vite + React + Mantine

- 状态：已执行
- 生效版本：`1.8.0`（`versionCode = 10800`，与工作区里尚未发布的 1.8.0 同一版；相对已提交的 `1.7.1` 已升过一次，这里不再单独升到 `1.8.1`）
- 影响范围：`web/upload/`、`data/src/main/assets/web-upload/`、网页响应的内容安全策略
- 前置：`0044` 的页面行为与仪器测试契约仍然有效；本文件替代其中「不引入前端构建」这一条，不改写 `0044` 正文

## 背景

Wi-Fi 传输页原来是手写的 `index.html`、`style.css` 和 `app.js`。页面已经同时承担上传队列、保存进度、目录管理和删除确认，继续在一个脚本里改 DOM 容易把进度语义和删除身份弄错。页面可以改用 Vite、React、TypeScript 和 Mantine，交互状态放在一处，控件由组件库提供。

约束没有变：页面打进 APK，手机上的服务只提供本机文件；浏览器运行时不能请求脚本、字体或 CDN。上传进度、保存进度、单项重试和删除时提交的设备号/inode 字符串也不能变。

## 方案

- 源码放在 `web/upload/`。`npm run build` 产出单个 `app.js`、单个 `style.css` 和 `index.html`，并复制到 `data/src/main/assets/web-upload/`。Gradle 仍只打包这三份文件，不在打包时运行 Node。
- 上传、目录、对话框和队列的状态放在 `UploadStore`。纯函数（容量、排序、列表校验、路径文案）放在 `model.ts`，可以由 Vitest 直接断言。
- 布局、搜索框、排序、提示、徽章和主题按钮使用 Mantine。仪器测试仍要读到的节点保持原样：`#file-input`、`#start-uploads`、`#queue-list > li` 的 `data-state`、原生 `<progress>`、`#action-dialog`、`#files-list` 里的 `<details>`，以及「重新上传 / 移除 / 重试保存 / 下载已接收文件」这些按钮文案。
- 保存中的进度条继续不写百分比。传输百分比只出现在文件还在发送时。`RUNNING` 显示「正在保存」，`COMPLETED` 才显示「已保存」。
- 删除仍使用点开对话框时拿到的 `device` 和 `inode` 字符串，不把 JSON 数字转回字符串。
- 访问口令页仍由服务直接返回 HTML。未通过口令时，除 `POST /auth` 和口令页本身外都是 401，浏览器拿不到脚本。口令错误、锁定 60 秒这些状态因此不依赖前端是否加载成功。
- 内容安全策略仍禁止内联脚本和外联资源。Mantine 会写入 CSS 变量和一小段 `<style>`，所以 `style-src` 增加 `'unsafe-inline'`，`img-src` 允许页面内嵌的棱镜图标。`script-src` 仍只有 `'self'`。
- 轮询进行中若又有新任务入队，下一轮立刻查询，不再先空等 2 秒。已经在查的任务仍按 2 秒间隔更新。

## 实施

- `web/upload/`：Vite、React、TypeScript、Mantine 工程，含 `package-lock.json`
- `data/src/main/assets/web-upload/index.html`
- `data/src/main/assets/web-upload/app.js`
- `data/src/main/assets/web-upload/style.css`
- `data/src/main/java/com/privateplayer/data/webupload/HttpResponseSupport.kt`：页面 CSP
- `.gitignore`：忽略 `web/upload/node_modules/` 与 `web/upload/dist/`
- `docs/architecture/feature-status.md`、`docs/architecture/storage-and-import.md`、`docs/CHANGELOG.md`、`docs/README.md`

重新构建：

```text
cd web/upload
npm install
npm test
npm run build
```

`npm run build` 会把三份产物写回 `data/src/main/assets/web-upload/`。只改源码、不跑构建，APK 里的页面不会变。

## 执行验证记录

- 执行环境：Windows，Node `v26.15.0`，npm `11.21.3`。工作目录 `web/upload`。
- 验证命令与结果：
  - `npm test`：Vitest `2` 个文件、`8` 个测试通过（容量与列表校验、上传重试范围、保存进度不显示百分比、暂存丢失后的按钮、删除身份字符串）。
  - `npm run build`：`tsc --noEmit` 通过，Vite `7.3.8` 构建成功。复制进资源目录后的大小为 `index.html` 1458 字节、`app.js` 338309 字节、`style.css` 208080 字节。产物引用 `/app.js` 与 `/style.css`，没有内联脚本，也没有 Google Fonts、unpkg、cdnjs 或 jsDelivr 地址。
- 验证结论：页面契约和离线打包在本机测试与构建中成立。随后用带同一条内容安全策略的本地预览打开构建结果：控制台没有报错；浅色、深色和 390 宽手机宽度都能完成「打开管理菜单 → 删除确认 → 取消」；文件行有文件夹、视频、字幕图标；按钮最小高度 44px。
- 已知限制：本机没有连接的 Android 设备，所以没有跑 `WebUploadPageInstrumentedTest` 和 `WebDeletePageInstrumentedTest`。拖放和真机局域网上的加载速度还没看。访问口令页仍是服务端 HTML，没有改成 React。
