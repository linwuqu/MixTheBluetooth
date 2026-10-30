---
id: connection-manual-select-no-auto-connect
type: decision
scope: connection
status: confirmed
summary: 扫描结果不自动连接，绑定只用于排序和「上次连接」标记，必须由用户点选设备
impact: 多台 BT24 同场时不会连错；若改回自动连接，需要同时改行为、测试和产品说明
source_commits: [654ca65, 3adb6c8, e45b3fc]
verified_at: 2026-10-30
evidence:
  - migratedev/src/main/kotlin/com/biosensor/migratedev/translation/connection/ConnectionTranslation.kt#L180-L181
  - migratedev/src/main/kotlin/com/biosensor/migratedev/translation/connection/ConnectionTranslation.kt#L233-L238
  - migratedev/src/test/kotlin/com/biosensor/migratedev/translation/connection/ConnectionTranslationTest.kt#L122-L175
supersedes: []
---

扫描回调只更新 `discovered` 和列表快照；绑定快照只影响排序与「（上次连接）」标记。即使记忆设备已经出现，也不会发起 `ConnectRequested`。

用户点选后，`requestConnection` 还会校验设备仍在 `discovered` 中，避免点到已经消失的旧条目。连接成功后保存绑定，但绑定不反向触发连接。

**Why:** 现场经常同时存在多台 BT24，自动连接可能连到不是本次要用的那台；用户看到列表时连接已经发生，没有选择权。

**How to apply:** 改连接入口时，不要从绑定流或扫描流直接下发 `ConnectDevice`；只允许 UI 点选或断线重连进入连接动作。
