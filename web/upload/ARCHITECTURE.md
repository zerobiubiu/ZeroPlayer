# Wi-Fi 传输页架构

- **合规级别**：L1。这是打进 APK 的一个离线页面，不是中大型前端。完整四层、战术 DDD、聚合和 Outbox 不适用。
- **文档入口**：仓库文档仍从 `docs/README.md` 进入。本文件只服务 `web/upload/`。
- **包管理**：一个 Bun 项目。`bun install`、`bun run test`、`bun run build`。Gradle 不运行 Bun。`bun test` 是 Bun 自带测试器，不会跑这套 Vitest。

## 边界

全部源码在 `src/`。五个目录按变化原因分开，仍然是同一个项目、同一份 `package.json`、同一次构建。

```text
src/main.tsx ──► src/page ──► src/catalog ──► src/kernel
                    │              ▲
                    ├──► src/transfer ──┘
                    └──► src/platform
```

| 目录 | 为什么单独存在 | 其他目录怎么引用 |
| :--- | :--- | :--- |
| `src/kernel` | 容量与时间的格式只有一份 | `import … from "../kernel"` |
| `src/catalog` | 条目身份、排序、删除确认、移动限制一起变 | `import … from "../catalog"` |
| `src/transfer` | 队列状态、手机任务文案、传输百分比一起变 | `import … from "../transfer"` |
| `src/platform` | 浏览器存储、查询串、JSON、错误文案 | `import … from "../platform"` |
| `src/page` | 界面和上传编排。改布局不改规则 | 只由 `src/main.tsx` 接入 |

跨目录只能引用该目录的 `index.ts`，不能再点进里面的文件。目录内的文件用 `./` 互相引用。门禁在 `src/boundary/`，`bun run test` 和 `bun run build` 都会跑。它检查相对 import：跨目录方向（R3）、必须走 index（R4）、无环（R5）、最多向上一层（R7）、kernel / platform 不依赖业务目录（R8）。负例在 `src/boundary/rules.test.ts`。推送和拉取请求的 CI 会执行同一条 `bun run test` 和 `bun run build`。

## 看哪里

```text
用例 → src/main.tsx 或 src/page 里的界面事件
    → src/page/store.ts
    → src/catalog 或 src/transfer
    → src/kernel 或 src/platform
    → 该目录的 *.test.ts；整页行为看 src/page/contract.test.tsx
```

各目录的用例表在自己的 `MODULE.md`。

## 变更场景

| 模拟需求 | 改哪里 | 不必改 |
| :--- | :--- | :--- |
| 修改容量进位或「正在保存」文案 | `src/kernel` 的 `formatBytes`，或 `src/transfer` 的 `taskLabel` | 页面布局、目录排序 |
| 增加一种排序 | `src/catalog` 的 `SORT_OPTIONS` 与 `sortEntries`；页面控件直接渲染这份列表 | 传输队列 |
| 替换 localStorage 或查询串拼法 | `src/platform` | catalog、transfer |
| 给条目增加字段 | `src/catalog` 的 `FileEntry`；页面里读到该字段的地方 | 未使用该字段的传输进度 |
| 调整卡片、按钮或主题色 | `src/page` 的界面与 `styles.css` | 身份字符串、任务文案 |
| 增加一块与目录和上传无关的说明 | 只加在 `src/page`；若它自带规则，再新建 `src` 下的目录并写入门禁白名单 | 现有四个规则目录的内部 |

替换 HTTP 客户端仍要改 `src/page/store.ts` 的 `api` 和 `upload`。现在只有 fetch / XHR 这一条通道。出现第二种上传实现时，再把这两处收进 `src/platform`，由 `src/main.tsx` 注入。

## 构建

```text
cd web/upload
bun install
bun run test
bun run build
```

`bun run build` 把 `index.html`、`app.js`、`style.css` 写入 `data/src/main/assets/web-upload/`。只改源码、不构建，APK 里的页面不会变。
