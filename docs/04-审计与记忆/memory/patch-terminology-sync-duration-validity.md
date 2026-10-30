---
id: patch-terminology-sync-duration-validity
type: fact
scope: patch
status: confirmed
summary: 贴片时间术语的语义与替换：同步时间、超过额定使用时长、超过有效期
impact: 写贴片文档和 UI 文案时，按同步时间、额定使用时长、有效期三个概念区分用词
source_commits: [263624b, 86b5786, f956069]
verified_at: 2026-10-30
evidence:
  - scripts/docs/terms.json#L16-L40
supersedes: []
---

`对时` 一律写 `同步时间`；`超限` 指超过额定使用时长，写 `超过额定使用时长`；贴片语境的 `过期` 指超过有效期，写 `超过有效期`。

三个词对应不同的时间概念：同步时间是给设备写当前时间；额定使用时长是从启用开始允许使用的时长；有效期是贴片本身可用的截止期限。会话语境（session、token）的 `过期` 写 `已失效`。
