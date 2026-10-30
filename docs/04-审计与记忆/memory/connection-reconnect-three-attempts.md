---
id: connection-reconnect-three-attempts
type: fact
scope: connection
status: confirmed
summary: 掉线后最多自动重连 3 次，每次超时 5s，失败间隔 1.5s；耗尽后上报重连失败并停在已掉线
impact: 重连等待有明确上限；不要把首次连接的 15s 超时复用到重连
source_commits: [654ca65, 3adb6c8, e45b3fc]
verified_at: 2026-10-30
evidence:
  - migratedev/src/main/kotlin/com/biosensor/migratedev/translation/connection/ConnectionTranslation.kt#L271-L303
  - migratedev/src/main/kotlin/com/biosensor/migratedev/translation/connection/ConnectionTranslation.kt#L318-L333
  - migratedev/src/main/kotlin/com/biosensor/migratedev/decisioncore/connection/ConnectionDecision.kt#L205-L224
  - migratedev/src/test/kotlin/com/biosensor/migratedev/translation/connection/ConnectionTranslationTest.kt#L372-L425
supersedes: []
---

掉线由 Cgm 域发现后经 Root 转成 `ConnectionIntent.Reconnect`。连接域把 `reconnecting` 置位，最多发起 3 次重连；每次 `ConnectDevice` 用 5s 超时，两次之间等 1.5s。3 次都失败后上报 `ConnectionOutput.ReconnectFailed`，Root 再通知 Cgm 域关闭当前读会话。

重连不经过扫描列表校验，直接使用 `deviceId`；首次连接失败则不会自动重试，停在 `ConnectionFailed` 等用户刷新或重选。

**Why:** 设备重新上电和恢复广播存在时间窗，单次立即重连容易落在不可用阶段；首次连接给 15s 是为了等刚上电的设备，重连对已知设备重试，5s 足够且不会让阶梯拖得太长。

**How to apply:** 调整重连次数或间隔时，同时改 `RECONNECT_ATTEMPT_LIMIT`、`RECONNECT_RETRY_DELAY_MILLIS`、`RECONNECT_CONNECT_TIMEOUT_MILLIS` 和 `ConnectionTranslationTest` 里的重连用例。
