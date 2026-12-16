# 设计优化方案（v1.5.1 后续演进）

本目录存放 ZeroPlayer 在 v1.5.1 基线之上，面向现代化标准本地视频播放器的整体与 UI/UX 优化规划方案。

## 文档清单

| 文档 | 类型 | 状态 | 说明 |
|---|---|---|---|
| [overall-design-proposal.md](overall-design-proposal.md) | 架构与 UI/UX 优化提案 | 已执行（v1.6.0） | 基于 Material Design 3 与 Apple HIG 人机交互原则的整体设计优化方案；实施与验证记录见 [0045](../changes/0045-modern-design-optimization.md)；v1.6.1 起首页不展示「继续观看」条带（见 [0046](../changes/0046-remove-home-continue-watching.md)） |

## 阅读顺序与关联文档

1. 先读 [overall-design-proposal.md](overall-design-proposal.md) 的第 1 节（执行摘要与现状诊断）与第 2 节（双标准设计框架），对齐问题定义与设计边界。
2. 结合现状与历史约束对照查阅：
   - 工程架构：[../architecture/overview.md](../architecture/overview.md)
   - 功能现状与限制：[../architecture/feature-status.md](../architecture/feature-status.md)
   - 历史 UI/UX 审计终稿：[../ui-ux-audit/implementation/final-regression-report.md](../ui-ux-audit/implementation/final-regression-report.md)
   - 文案密度底线：[../changes/0035-ui-copy-density-audit.md](../changes/0035-ui-copy-density-audit.md)
   - 品牌视觉基线：[../changes/0042-cinema-prism-launcher-icon.md](../changes/0042-cinema-prism-launcher-icon.md)

## 相关核心代码

- 设计系统：`core/design/src/main/java/com/privateplayer/core/design/`
- 应用入口与根导航：`app/src/main/java/com/privateplayer/media/`
- 业务界面：`feature/home/`、`feature/detail/`、`feature/importer/`、`feature/player/`、`feature/settings/`
