---
id: docs-design-folder-holds-construction-plans
type: decision
scope: docs
status: confirmed
summary: 设计稿目录同时放未施工设计与 AI 施工步骤，施工后代码成为事实源
impact: 施工完成后不再维护步骤文档；长期决策移架构，纯步骤归档
source_commits: [263624b, 86b5786, f956069]
verified_at: 2026-10-30
evidence:
  - docs/README.md#L17
  - docs/04-审计与记忆/2026-10-30-文档体系重构计划.md#L41
supersedes: []
---

`03-实现/设计稿/` 收两类内容：尚未施工的设计、AI 整理的施工步骤。状态用 `draft | in-progress | implemented | superseded` 标记。

施工完成后不继续维护步骤文档：代码是事实源；有长期价值的决策移到 `03-实现/架构/`；纯步骤文档归档。这样避免“文档写了一套、代码跑了另一套”。
