# Wi-Fi 传输页架构

- **档位**：严格端口注入。`features` 与 `pages` 不得以任何形式导入 `platform`。出站能力由 `app` 装配后注入。
- **文档入口**：仓库文档从 `docs/README.md` 进入。本文件只服务 `web/upload/`。
- **包管理**：一个 Bun 项目。`bun install`、`bun run check:arch`、`bun run test`、`bun run build`。Gradle 不运行 Bun。`bun test` 是 Bun 自带测试器，不会跑这套 Vitest。

这是打进 APK 的一个离线页面。七层用来固定依赖方向，不引入聚合或 Outbox。`services` 只保留一份会话：目录和上传两个能力都读它。单消费方的用例不另开 service。

## 层

rank 越小越稳定。依赖只能指向同层白名单或更低的层。

| rank | 层 | 这里放什么 | 切片 |
| :--- | :--- | :--- | :--- |
| 6 | `app` | 组合根。创建会话并注入浏览器实现 | `main.tsx`、`app/` |
| 5 | `pages` | 页面壳：顶栏、拖放、对话框，把两个能力排在一起 | `pages/transfer` |
| 4 | `features` | 一项可独立看到的能力。同层不互引 | `features/files`、`features/uploads` |
| 3 | `services` | 被上述两个能力共用的会话状态和端口 | `services/session` |
| 2 | `platform` | fetch、上传 XHR、localStorage。单切片，只从 `platform/index.ts` 进入 | `platform/` |
| 1 | `entities` | 纯规则。同层边必须写在门禁白名单 | `format`、`catalog`、`transfer` |
| 0 | `shared` | 无业务词的查询串、JSON、延时 | `shared/lib` |

`shared` 内部若再增加子目录，顺序只能是 `styles → types → lib → hooks → ui`，依赖指向更靠前的一侧。

已登记的同层边：

- `entities`: `catalog->format`、`transfer->format`
- `services`: 无

## 边界 R1–R8

门禁是 `scripts/check-arch.mjs`。它只看静态 `import` / `export … from`。测试文件不进入生产依赖图。动态 `import()` 不在检查范围内。

| ID | 规则 |
| :--- | :--- |
| R1 | `src` 下只允许上表的层目录，以及归入 `app` 的根级文件 |
| R2 | 依赖只能指向更低或相同的 rank。严格档另禁止 `features` / `pages` 导入 `platform` |
| R3 | `features`、`pages` 同层不互引。`shared` 子层不能逆向 |
| R4 | 跨切片只能进对方的 `index.ts`，禁止 `export *` |
| R5 | 依赖图无环 |
| R6 | 相对 `src` 的路径段数（含文件名）不超过 5 |
| R7 | 相对路径最多一层 `../`，禁止 `../../` |
| R8 | `entities` / `services` 的同层依赖必须写在白名单里 |

负例在 `scripts/check-arch.test.ts`。`bun run test` 和 `bun run build` 都会先跑门禁。

## 看哪里

```text
用例 → src/main.tsx 或 pages/transfer
    → services/session/store.ts
    → entities/catalog 或 entities/transfer
    → platform 只出现在 app/wire.ts
    → 规则单测在对应切片；整页行为看 pages/transfer/contract.test.tsx
```

跨切片使用 `@/`，指向对方的 `index.ts`。例如 `@/entities/catalog`、`@/platform`。

## 变更场景

| 模拟需求 | 改哪里 | 不必改 |
| :--- | :--- | :--- |
| 容量进位或「正在保存」文案 | `entities/format` 或 `entities/transfer` | 页面布局 |
| 增加一种排序 | `entities/catalog` 的 `SORT_OPTIONS` | 上传队列 |
| 替换 localStorage、fetch 或 XHR | `platform`，由 `app/wire.ts` 注入 | 目录规则、队列规则 |
| 调整发送区或目录区的外观 | `pages/transfer/bench.css` 与对应 feature | 身份字符串、任务文案 |
| 增加第二个会用到会话的页面 | 新的 `pages` 切片，继续注入同一会话 | 让两个 feature 互相 import |

## 页面契约

仪器测试和 `contract.test.tsx` 仍读取这些节点：`#file-input`、`#start-uploads`、`#queue-list > li` 的 `data-state`、原生 `<progress>`、`#action-dialog`、`#files-list` 里的 `<details>`，以及「重新上传 / 移除 / 重试保存 / 下载已接收文件」。`RUNNING` 显示「正在保存」且不带百分比。删除请求仍提交原来的 `device` / `inode` 字符串。

页面运行时不请求脚本、字体或 CDN。构建会拒绝内联脚本和外链字体。

## 构建

```text
cd web/upload
bun install
bun run test
bun run build
```

`bun run build` 把 `index.html`、`app.js`、`style.css` 写入 `data/src/main/assets/web-upload/`。只改源码、不构建，APK 里的页面不会变。
