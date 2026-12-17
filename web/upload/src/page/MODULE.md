# Module: page

- **合规级别**：L1
- **负责人**：Wi-Fi 传输页

## 1. 职责

浏览器页面的组合根和入站界面：把目录规则、传输规则和浏览器能力装配成一块可操作的页面。不重新定义容量格式、条目身份、排序或任务文案。

## 2. 用例与代码导航

| 用例 | 触发入口 | 权威规则 | 测试 |
| :--- | :--- | :--- | :--- |
| 打开页面 | `src/main.tsx` | 本页只创建 `UploadStore` | `contract.test.tsx` |
| 选择并上传 | `store.ts` `addFiles` / `runPending` | 队列状态见 transfer；请求见本文件 `upload` | `contract.test.tsx` |
| 看保存进度 | `store.ts` `trackTask` | 文案与百分比见 transfer；保存中不传总量 | `contract.test.tsx` |
| 浏览、删除、移动 | `store.ts` 对话框 | 身份、确认文案、移动限制见 catalog | `contract.test.tsx` |
| 切换主题与排序 | `store.ts` | 键名在 `preferences.ts`；读写在 platform | 页面契约与目录单测 |

`src/main.tsx` 是组合根，只接入本目录。`fetch` 与 `XMLHttpRequest` 仍写在 `store.ts` 的 `api` / `upload`：目前只有这一条通道。出现第二种上传实现时，再把这两处收进 `src/platform`，由 `main.tsx` 注入。

## 3. 公开契约与依赖

- **公开契约**：本目录是最终入口。其他规则目录不引用这里。
- **允许依赖**：kernel、platform、catalog、transfer，以及 React 与 Mantine。
- **页面专有常量**：主题、排序、任务的 localStorage 键，安全提示文案，一次渲染 200 条。
