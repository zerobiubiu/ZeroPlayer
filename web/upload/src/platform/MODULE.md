# Module: platform

- **合规级别**：L1
- **负责人**：Wi-Fi 传输页

## 1. 职责

浏览器提供的技术能力：拼查询串、解析 JSON、把手机错误体变成一句文案、读写 localStorage、延时。不包含业务规则。键名（主题、排序、任务）由页面持有。

## 2. 用例与代码导航

| 用例 | 触发入口 | 权威规则 | 测试 |
| :--- | :--- | :--- | :--- |
| 调用手机接口与下载链接 | 页面 `store.ts`、下载按钮 | `withQuery`、`parseJson`、`serverError` | `src/http.test.ts` |
| 记住主题、排序和已接收任务 | 页面 `store.ts` | `readStorage`、`writeStorage`、`removeStorage` | `src/http.test.ts` |

## 3. 公开契约与依赖

- **公开契约**：上表函数。其他目录只能 `import … from "../platform"`。
- **允许依赖**：无。本包目前没有用到共享原语。
- **不依赖**：目录、传输、页面。
