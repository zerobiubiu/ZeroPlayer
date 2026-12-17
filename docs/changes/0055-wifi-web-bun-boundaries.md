# 0055：Wi-Fi 传输页改用 Bun，并按职责拆开

- 状态：已执行
- 生效版本：`1.8.0`（`versionCode = 10800`）。这次只改源码组织和包管理器，页面行为不变，不另升版本
- 影响范围：`web/upload/`
- 前置：`0054` 的页面行为、离线打包和仪器测试契约仍然有效。本文件替代 `0054` 里「用 npm 安装和构建」这一条，不改写 `0054` 正文

## 背景

`0054` 把页面收成 Vite、React、TypeScript 和 Mantine，源码仍堆在一个 `src/` 里：容量格式、目录身份、传输文案、浏览器存储和界面在同一处修改。继续加功能时，改排序容易碰到上传进度。包管理用的是 npm。

结构按《软件项目结构与架构设计统一规范》处理。这个页面是单个离线前端，级别定为 L1：按职责切边界，保留共享原语和浏览器能力的分界，不引入聚合、Outbox 或完整四层。

## 方案

- 包管理器改为 Bun 1.4.5。锁文件是 `web/upload/bun.lock`。不再提交 `package-lock.json`。
- workspace 五个单元：`packages/kernel`、`packages/catalog`、`packages/transfer`、`packages/platform`、`apps/page`。跨包只能依赖对方的包入口。允许的边写在 `tools/boundary/rules.ts`，并由负例测试卡住。
- 目录身份、排序、删除确认和移动限制只在 catalog。任务文案和传输百分比只在 transfer。容量与时间格式只在 kernel。localStorage、查询串和 JSON 在 platform。页面负责装配和 Mantine 界面。
- `fetch` 与 `XMLHttpRequest` 仍留在页面编排里。只有这一条通道，不为它提前做端口。
- 构建产物不变：仍是 APK 内的 `index.html`、`app.js`、`style.css`，运行时不访问外网。

## 实施

- `web/upload/package.json`、`bun.lock`、`ARCHITECTURE.md`
- `web/upload/packages/kernel/`、`catalog/`、`transfer/`、`platform/`
- `web/upload/apps/page/`
- `web/upload/tools/boundary/`、`web/upload/tools/aliases.ts`
- `.gitignore`：忽略 workspace 内全部 `node_modules` 和 `dist`
- `.github/workflows/ci.yml`：增加 Wi-Fi 传输页作业
- `docs/architecture/feature-status.md`、`docs/architecture/storage-and-import.md`、`docs/architecture/release-pipeline.md`、`docs/CHANGELOG.md`、`docs/README.md`、`AGENTS.md`

重新构建：

```text
cd web/upload
bun install
bun run test
bun run build
```

## 执行验证记录

- 执行环境：Windows，Bun 1.4.5。工作目录 `web/upload`。
- 验证命令与结果：
  - `bun install`：安装 181 个包，写入 `bun.lock`。
  - `bun run test`：边界检查通过（16 个源码文件）；Vitest 6 个文件、25 个测试通过。覆盖容量格式、目录身份与删除/移动文案、传输百分比、浏览器查询串和存储、页面上传契约，以及 R3/R4/R5/R7/R8 负例。
  - `bun run build`：`tsc --noEmit` 通过，Vite 7.3.8 构建成功。`index.html` 引用 `/app.js` 与 `/style.css`，没有内联脚本。`app.js` 约 339.62 KB，`style.css` 约 208.32 KB。产物已复制到 `data/src/main/assets/web-upload/`。平台包测试补上之后又跑了一次 `tsc --noEmit`，通过；这次没有改页面源码，没有重打资源。
- 验证结论：依赖方向、目录身份、删除确认文案、传输百分比和页面契约在本机测试中成立，构建结果仍是三份离线资源。
- 已知限制：没有连接 Android 设备，所以没有跑 `WebUploadPageInstrumentedTest` 和 `WebDeletePageInstrumentedTest`。访问口令页仍是服务端 HTML。CI 作业要等这次改动进入远端后才会实际跑到。
