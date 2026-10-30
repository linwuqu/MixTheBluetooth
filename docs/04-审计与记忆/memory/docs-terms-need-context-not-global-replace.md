---
id: docs-terms-need-context-not-global-replace
type: lesson
scope: docs
status: confirmed
summary: 术语替换必须看语境，不能全局机械替换
impact: `check --fix` 后逐条看上下文，warning 级不自动替换
source_commits: [263624b, 86b5786, f956069]
verified_at: 2026-10-30
evidence:
  - scripts/docs/terms.json#L35-L40
supersedes: []
---

全局替换会造出语义错误的句子：

- `超限` 在重试预算语境不是“超过额定使用时长”，应写“超过重试上限”。
- `过期` 在贴片语境是“超过有效期”，在会话/token 语境是“已失效”。
- `对时` 需要排除“比对时间”这类正常词。

**Why:** 同一个禁用词在不同业务语境下要换成不同表述，机械替换会让文档看起来统一但意思错误。

**How to apply:** `check --fix` 只处理 error 级确定规则；warning 级和上下文相关词逐条人工判断，替换后读一遍整句。
