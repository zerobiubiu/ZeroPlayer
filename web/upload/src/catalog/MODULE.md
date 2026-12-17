# Module: catalog

- **合规级别**：L1
- **负责人**：Wi-Fi 传输页

## 1. 职责

手机私有目录在网页上的规则：一条条目怎样才算有效、怎样排序和筛选、移动到哪里不合法、删除确认怎么说。不负责真正发请求，也不负责上传队列。

## 2. 用例与代码导航

| 用例 | 触发入口 | 权威规则 | 测试 |
| :--- | :--- | :--- | :--- |
| 读取目录 | 页面 `store.ts` `loadFilesInternal` | `validListing`：`device` / `inode` 必须是非空字符串 | `src/listing.test.ts` |
| 排序与搜索 | 页面排序控件、`store.ts` `syncFilesText` | `SORT_OPTIONS`、`sortEntries`、`filterEntries` | `src/listing.test.ts` |
| 确认删除 | 页面删除对话框 | `deleteConfirmation` | `src/listing.test.ts` |
| 选择移动目标 | 页面移动对话框 | `describeMoveDestination` | `src/listing.test.ts` |

## 3. 公开契约与依赖

- **公开契约**：`index.ts` 导出的类型与函数。其他目录只能 `import … from "../catalog"`。不导出扩展名表。
- **允许依赖**：`../kernel`（条目副文本里的容量和时间）。
- **不依赖**：平台、传输、页面。
