---
id: docs-functional-indexes-only
type: constraint
scope: docs
status: confirmed
summary: 不建目录门面 README，只保留有检索用途的全局与分区索引
impact: 以后新增 README 前，先说明谁会按什么顺序查它、比目录列表多提供什么
source_commits: [263624b, 86b5786, f956069]
verified_at: 2026-10-30
evidence:
  - docs/README.md#L9-L20
supersedes: []
---

README 只为“有效检索”保留，不为格式完整。当前只有五个索引：`docs/README.md`、`docs/01-需求/README.md`、`docs/02-支持信息/README.md`、`docs/04-审计与记忆/README.md`、`docs/04-审计与记忆/memory/INDEX.md`；`03-实现/` 下不放目录说明。

新增 README 前先回答：谁会按什么顺序查它、它比目录列表多提供什么。答不出来就不建。
