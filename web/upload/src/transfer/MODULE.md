# Module: transfer

- **合规级别**：L1
- **负责人**：Wi-Fi 传输页

## 1. 职责

浏览器上传队列自己的状态，以及手机任务状态对应的中文。百分比只在「正在发送字节且总量已知」时出现。不负责选择文件、不发 HTTP。

## 2. 用例与代码导航

| 用例 | 触发入口 | 权威规则 | 测试 |
| :--- | :--- | :--- | :--- |
| 查询保存状态 | 页面 `store.ts` `applyTaskStatus` | `taskLabel` | `src/progress.test.ts` |
| 传输中的进度条 | 页面 `store.ts` `setProgress` | `transferProgress` | `src/progress.test.ts` |
| 清除已结束记录 | 页面 `store.ts` `clearTerminal` | `TERMINAL_STATES` | 页面契约测试覆盖清除行为 |

保存中不显示百分比：页面在 `trackTask` 里调用 `transferProgress` 时不传总量。改文案改本包；改「保存中是否传总量」改页面 `trackTask`。

## 3. 公开契约与依赖

- **公开契约**：`QueueState`、`TERMINAL_STATES`、`taskLabel`、`transferProgress`。其他目录只能 `import … from "../transfer"`。
- **允许依赖**：`../kernel`（速率用容量格式）。
- **不依赖**：目录、平台、页面。
