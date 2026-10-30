---
id: docs-no-glossary-use-term-checker
type: constraint
scope: docs
status: confirmed
summary: 不维护人类可读词汇表，术语规则由 scripts/docs/terms.json 与 docflow 检查强制执行
impact: 新增术语先加 terms.json 规则和正反例，不建词表
source_commits: [263624b, 86b5786, f956069]
verified_at: 2026-10-30
evidence:
  - scripts/docs/terms.json#L16-L41
  - docs/04-审计与记忆/README.md#L53-L65
supersedes: []
---

不建 `词汇表.md`。用户明确否定过这种写法：AI 不知道为什么要写，越写越乱；只有能被脚本判定的术语才真正可执行。

术语的禁用词、替换词、严重级别写进 `scripts/docs/terms.json`，由 `python scripts/docs/docflow.py check --terms` 扫描并报 `file:line`。新增术语先加规则和正反例，不先建词表。
