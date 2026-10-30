# 功能管线

> 一个功能一行。阶段：`intake → requirements → design → approved → building → verifying → implemented → archived`。
> 进入下一阶段前，上一阶段产物必须存在；`docflow check` 校验链接。看板由 `docs-pipeline` skill 更新。
> 历史功能没有设计稿或计划时留 `-`，不补造；新功能必须按阶段产出。

| 功能 | 阶段 | 需求 | 设计 | 计划 | 实现 | 记忆 | 更新 |
|---|---|---|---|---|---|---|---|
| 贴片全链路 | building | [07-贴片全链路需求](../../01-需求/07-贴片全链路需求.md) | [16-贴片全链路实现](16-贴片全链路实现.md) | [17-贴片全链路实施计划](17-贴片全链路实施计划.md) | - | - | 2026-10-30 |
| 注册登录 | implemented | [08-注册登录需求](../../01-需求/08-注册登录需求.md) | - | - | [01-注册登录](../业务/01-注册登录.md) | - | 2026-08-06 |

## 阶段说明

| 阶段 | 进入条件 | 产物 | skill |
|---|---|---|---|
| `intake` | 用户写出新思路 | `01-需求/NN-名称.md` 草稿 | 等用户补内容 |
| `requirements` | 需求正文开始整理 | 确认版需求文档 | `requirements-doc` |
| `design` | 需求已确认 | 设计稿 + 计划稿 | `worker-doc` |
| `approved` | 用户审阅通过 | 看板阶段变更 | 等用户说“可以施工” |
| `building` | 开始施工 | 代码 + 勾选计划 | 施工 |
| `verifying` | 施工完成 | 测试与效果核验记录 | 用户看效果 |
| `implemented` | 效果确认 | 实现文档 + 记忆条目 | `implementation-doc` → `project-memory` |
| `archived` | 记忆确认并提交 | 计划归档、看板收尾 | `project-memory` |

实现文档正文用 `implementation-doc` 写；写完后由 `project-memory` 出记忆卡、提交并记账。`project-memory` 不负责实现文档正文。
