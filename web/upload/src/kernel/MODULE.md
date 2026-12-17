# Module: kernel

- **合规级别**：L1
- **负责人**：Wi-Fi 传输页

## 1. 职责

容量与时间的唯一展示格式。不负责目录、传输队列、页面文案，也不访问浏览器或网络。

## 2. 用例与代码导航

| 用例 | 触发入口 | 权威规则 | 测试 |
| :--- | :--- | :--- | :--- |
| 容量按 1024 进位显示 | 目录行、传输速率、可用空间 | `src/index.ts` `formatBytes` | `src/format.test.ts` |
| 修改时间按 zh-CN 显示 | 目录行 | `src/index.ts` `formatDate` | `src/format.test.ts` |

## 3. 公开契约与依赖

- **公开契约**：`formatBytes`、`formatDate`。其他目录只能 `import … from "../kernel"`。
- **允许依赖**：无。不得依赖平台、目录、传输或页面。
