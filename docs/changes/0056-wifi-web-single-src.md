# 0056：Wi-Fi 传输页收成一个 src

- 状态：已执行
- 生效版本：`1.8.0`（`versionCode = 10800`）。页面行为不变，不另升版本
- 影响范围：`web/upload/`
- 前置：`0055`。本文件替代其中「五个 workspace 包、`apps/`、`packages/`、`tools/`」这一层目录。目录规则、传输规则、共享格式和浏览器能力仍然分开。不改写 `0055` 正文

## 背景

`0055` 把一个页面拆成五个 workspace 包，再用 `apps`、`packages`、`tools` 分组。包导出边界能挡住错误引用，但这一个离线页面因此看起来像三个子项目。规则本身只需要 `src` 下的目录。

## 方案

- 仍是一个 Bun 项目、一份 `package.json`、一次构建。
- 源码放在 `src/kernel`、`src/catalog`、`src/transfer`、`src/platform`、`src/page`。`src/main.tsx` 只接入页面。
- 跨目录只能 `import … from "../目录名"`，也就是该目录的 `index.ts`。检查脚本改到 `src/boundary/`，规则编号不变。
- 构建命令仍是 `bun run test` 和 `bun run build`。产物仍是 APK 内的三份离线文件。

## 实施

- 删除 `web/upload/apps/`、`web/upload/packages/`、`web/upload/tools/`
- `web/upload/src/` 改为上述目录
- `web/upload/package.json`、`vite.config.ts`、`tsconfig.json`、`index.html`、`ARCHITECTURE.md`
- `docs/architecture/feature-status.md`、`docs/architecture/storage-and-import.md`、`docs/CHANGELOG.md`、`docs/README.md`

## 执行验证记录

- 执行环境：Windows，Bun 1.4.5。工作目录 `web/upload`。
- 验证命令与结果：
  - `bun install`：去掉 workspace 后锁文件更新，移除 5 个包记录。
  - `bun run test`：边界检查通过，扫描 14 个源码文件；Vitest 6 个文件、25 个测试通过。
  - `bun run build`：`tsc --noEmit` 通过，Vite 7.3.8 构建成功。`dist/index.html` 1.46 KB，`app.js` 339.62 KB，`style.css` 208.32 KB，已复制到 `data/src/main/assets/web-upload/`。页面引用 `/app.js` 与 `/style.css`。
- 已知限制：没有连接 Android 设备，所以没有跑 `WebUploadPageInstrumentedTest` 和 `WebDeletePageInstrumentedTest`。访问口令页仍是服务端 HTML。
