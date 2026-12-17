# 0058：Wi-Fi 传输页七层架构与页面重做

- 状态：已执行
- 生效版本：`1.9.1`（`versionCode = 10901`）
- 影响范围：`web/upload/`、`data/src/main/assets/web-upload/`、`app/build.gradle.kts`
- 前置：`0056`。本文件替代其中「`src` 下 kernel、catalog、transfer、platform、page 五目录」这一层结构。不改写 `0056` 正文

## 背景

传输页已经是一个长期维护的离线页面，但目录仍按旧的五块职责摆放，页面可以直接引用浏览器存储和请求。按《通用前端七层架构执行规范》的严格端口注入档，入站界面不能绑死出站实现，边界要由脚本拦住。同时页面仍是 Mantine 双卡片，窄屏上发送和目录抢同一层视觉权重。

## 方案

- 仍是一个 Bun 项目、一次构建。源码改为 `app`、`pages`、`features`、`services`、`platform`、`entities`、`shared`。
- 目录规则在 `entities/catalog`，队列文案和百分比在 `entities/transfer`，容量与时间在 `entities/format`。这两条规则依赖 format，并写进门禁白名单。
- `features/files` 与 `features/uploads` 不互相引用，也不导入 `platform`。共用状态放在 `services/session`，端口由 `app/wire.ts` 注入 fetch、XHR 和 localStorage。
- 门禁换成 `scripts/check-arch.mjs`，覆盖 R1–R8，并带负例。`test` 和 `build` 先跑它。
- 页面去掉 Mantine。窄屏先看到保存位置和上传；宽屏左侧是发送区，右侧是手机目录。仪器测试依赖的节点、保存中不显示百分比、删除身份字符串都保持不变。

## 实施

- `web/upload/src/` 按七层重排；删除 `src/boundary`、`src/kernel`、`src/catalog`、`src/transfer`、`src/page`
- `web/upload/scripts/check-arch.mjs`、`scripts/check-arch.test.ts`
- `web/upload/package.json`、`tsconfig.json`、`vite.config.ts`、`bun.lock`；去掉 Mantine 与 PostCSS 预设
- `web/upload/ARCHITECTURE.md`
- `app/build.gradle.kts`、`AGENTS.md`
- `docs/CHANGELOG.md`、`docs/README.md`、`docs/architecture/feature-status.md`、`docs/architecture/storage-and-import.md`
- 构建产物写回 `data/src/main/assets/web-upload/`

## 执行验证记录

- 执行环境：Windows，Bun 1.4.5。工作目录 `web/upload`。浏览器为已连接的 Chrome。
- 验证命令与结果：
  - `bun install`：锁文件更新，移除 5 个包（Mantine 与 PostCSS 相关）。
  - `bun run test`：架构门禁通过，扫描 24 个源码文件，最大深度 3，违规 0。Vitest 8 个文件、34 个测试通过。其中包含 R1–R8 负例、宽松档只允许 `platform/index.ts`、以及原来的页面契约。
  - `bun run build`：`tsc --noEmit` 通过，Vite 7.3.8 构建成功。`dist/index.html` 1.46 kB，`app.js` 268.07 kB，`style.css` 10.79 kB。页面引用 `/app.js` 与 `/style.css`，产物已复制到 `data/src/main/assets/web-upload/`。
  - 浏览器：用本地接口替身打开 `http://127.0.0.1:5173/`。1280 宽为左发送、右目录；390×844 为先上传再目录。检查了已连接目录、待上传队列、「移除」不再和主按钮抢颜色、行内管理菜单、删除确认对话框，以及手动深色主题。控制台无 error / warn。断线时顶栏为「未连接」，目录区给出可刷新的失败说明。
- 已知限制：没有连接 Android 设备，所以没有跑 `WebUploadPageInstrumentedTest` 和 `WebDeletePageInstrumentedTest`。没有在第二台设备上做真实拖放和局域网传输。访问口令页仍是服务端 HTML。
