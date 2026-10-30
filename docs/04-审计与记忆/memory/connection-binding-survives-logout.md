---
id: connection-binding-survives-logout
type: constraint
scope: connection
status: confirmed
summary: 退出登录只断开连接，不删除 deviceBinding；下次登录仍标记上次连接设备，但仍需手动点选
impact: 不要在 Logout 流程里顺手删绑定；「忘记设备」若要做，需要单独入口和单独确认
source_commits: [654ca65, 3adb6c8, e45b3fc]
verified_at: 2026-10-30
evidence:
  - migratedev/src/main/kotlin/com/biosensor/migratedev/decisioncore/connection/ConnectionDecision.kt#L243-L254
  - migratedev/src/main/kotlin/com/biosensor/migratedev/translation/connection/ConnectionTranslation.kt#L245-L253
  - migratedev/src/main/sqldelight/com/biosensor/migratedev/database/DeviceBinding.sq#L1-L21
supersedes: []
---

退出时 `LogoutRequested` 只会在 `Connecting` / `Connected` 下产生 `DisconnectDevice`；其他状态直接到 `LogoutReady`。`beginLogout` 停止扫描并上报 Root，没有删除绑定的动作。

`deviceBinding` 表虽然有 `deleteByUserId`，但生产代码没有调用；退出登录后绑定仍在，下次登录只影响排序和「（上次连接）」标记。

**Why:** “断开连接”不等于“忘记设备”。退出账号不应该悄悄改变用户的设备记忆；删除绑定需要明确的用户意图。

**How to apply:** 修改退出流程时保持只断开、不删表；新增“忘记设备”时单独加入口，并明确它和退出登录是两件事。
