# 审计与记忆

> 三层分工：
> - `docs/`：当前事实，原地重写，回答“现在是什么”。
> - `LEDGER.md` + `commits/`：只追加的事件日志，回答“什么时候、为什么变成这样”。
> - `memory/`：从提交和对话里蒸馏出的长期记忆，回答“下次不能忘什么”。
>
> 类比：commit 是 checkpoint，LEDGER 是 event log，docs 是 materialized view，memory 是 distilled state。

## 1. 提交

有意义的提交必须带 trailer，脚本负责拼装、检查和记账：

```bash
# 只提交暂存区；默认拒绝代码文件，防止误带工作区改动
python scripts/docs/docflow.py commit --staged -m "feat: 贴片绑定按片归档"

# 代码与文档一起提交时才加 --allow-code
python scripts/docs/docflow.py commit --staged --allow-code -m "fix: 重连超时"
```

| trailer | 何时写 | 例子 |
|---|---|---|
| `Docs:` | 这次提交改了哪些文档 | `docs/03-实现/业务/02-设备连接.md` |
| `Memory:` | 关联哪些记忆 id | `patch-binding-single-active` |
| `Verified:` | 跑过什么验证 | `:migratedev:testDebugUnitTest` |
| `Rejected:` | 明确放弃的方案 | `不恢复已删除的缓存` |
| `Constraint:` | 以后不能违反的约束 | `贴片绑定按账号隔离` |
| `Decision:` | 关键决策，写入 `commits/` 详情 | `按 patchId 分组归档` |

`docflow commit` 做两次提交：

1. 主提交：暂存区 + trailers。
2. 记账提交 `docs: 记账 <short>`：把主提交短哈希写进 `LEDGER.md`，并把短哈希追加到相关记忆的 `source_commits`。

账本生成时忽略 `docs: 记账` 提交，避免递归。主提交里没有自己的哈希，这是两次提交的原因。

## 2. 账本

`LEDGER.md` 按月份分组，月内按提交顺序追加，一行一个有意义提交。有 `Decision:` / `Rejected:` / `Constraint:` 的提交，另开 `commits/<short>-<slug>.md`，账本行链接到详情。

```bash
# 从最近 30 个提交补账本（先预览）
python scripts/docs/docflow.py ledger --seed 30

# 确认后写入
python scripts/docs/docflow.py ledger --seed 30 --write
```

已有行按短哈希去重，可重复运行。

## 3. 记忆

### 3.1 什么进记忆

只收长期有效、代码和文档本身不会自动保留的内容：

- 用户确认过的决策，以及理由。
- 以后不能违反的约束。
- 踩过的坑和可复用的教训。
- 代码结构、依赖版本、文件位置**不收**：查代码或根 README。
- 一次性的任务进度**不收**：查 LEDGER 或当前分支。

一条记忆只放一个事实；相关记忆用 `supersedes` 或正文链接串联，不合并成大文件。

### 3.2 三档状态

| 状态 | 含义 | 进入条件 |
|---|---|---|
| `proposed` | 待确认 | AI 从对话/提交中提炼，已写成条目 |
| `confirmed` | 已确认 | 用户明确确认；至少关联一个提交 |
| `implemented` | 已实现 | 代码已落地，至少一条证据指向代码文件 |

流程：

```text
对话/提交
  → 提炼候选点
  → 写 memory/<id>.md（status: proposed）
  → python scripts/docs/docflow.py memory card
  → 用户确认卡片
  → memory confirm <id> --status confirmed
  → 代码落地并核验
  → memory confirm <id> --status implemented
```

确认卡是硬门禁：没经过用户确认的条目不能改成 `confirmed`；没有代码证据的条目不能改成 `implemented`。

### 3.3 条目格式

```markdown
---
id: patch-binding-single-active
type: constraint
scope: patch
status: proposed
summary: 同一设备同一时刻只能有一个 ACTIVE 贴片使用周期
source_commits: []
verified_at: 2026-10-30
evidence:
  - migratedev/src/main/sqldelight/com/biosensor/migratedev/database/PatchUse.sq#L1-L20
supersedes: []
---

同一设备同一时刻只能有一个 `ACTIVE` 的贴片使用周期；换片必须先归档旧周期。
```

字段约束：

- `type`：`fact` / `decision` / `constraint` / `lesson`。
- `scope`：`auth` / `connection` / `cgm` / `patch` / `upload` / `root` / `build` / `docs`。
- `evidence`：`path#Lx-Ly` 或 `path#Lx`，路径相对仓库根；文件必须存在，行号必须落在文件内。
- `source_commits`：短哈希列表，必须能在当前仓库找到。
- `supersedes`：被本条取代的旧记忆 id，可为空。
- 文件名必须等于 `id`。

索引由脚本生成，不手改：

```bash
python scripts/docs/docflow.py memory index
```

## 4. ReAct 循环

每轮改动的固定顺序：

| 步骤 | 动作 | 命令/检查 |
|---|---|---|
| Observe | 看工作区、暂存区和最近提交 | `git status`、`git diff --staged`、`git log -5` |
| Classify | 判断是需求、实现事实、设计稿还是记忆 | 对照 `docs/README.md` 的状态表 |
| UpdateDocs | 只改受影响的文档；已施工文档以代码为准 | 改完跑链接检查 |
| WriteMemory | 提炼候选记忆，写成 `proposed` | `memory card` 出卡 |
| Verify | 链接、术语、记忆 schema、行号、测试 | `docflow check --strict` |
| Commit | 只暂存本轮文件，带 trailer 提交 | `docflow commit --staged` |

## 5. 归档

`归档/` 是历史快照，不改写事实，也不参与术语强制。当前口径以 `01-需求/`、`03-实现/` 和代码为准；归档只用来查“当时怎么想”。
