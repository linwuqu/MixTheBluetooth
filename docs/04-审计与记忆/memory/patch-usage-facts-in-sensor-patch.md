---
id: patch-usage-facts-in-sensor-patch
type: decision
scope: patch
status: proposed
summary: 贴片使用事实 firstSyncAtMillis / lastDataPointAtMillis 归 sensorPatch；同步时间由用户手动触发并代表使用开始
impact: 读缓存更新最后数据点、同步时间写使用起点都按 patchId 找 sensorPatch；绑定后不再自动发 TIME
source_commits: []
verified_at: 2026-10-31
evidence:
  - migratedev/src/main/sqldelight/com/biosensor/migratedev/database/SensorPatch.sq#L1-L38
  - migratedev/src/main/sqldelight/com/biosensor/migratedev/database/4.sqm#L1-L14
  - migratedev/src/main/kotlin/com/biosensor/migratedev/port/patch/PatchPortAdapter.kt#L133-L158
  - migratedev/src/main/kotlin/com/biosensor/migratedev/decisioncore/patch/PatchDecision.kt#L87-L112
supersedes: []
---

贴片的首次同步时间和最后一条数据点时间属于贴片本身，存在 `sensorPatch`，不随某台设备或某个账号的使用周期走。换设备、换账号再用同一枚贴片时，这两个事实继续沿用；迁移旧库时按 `patchId` 取 `MIN(firstSyncAtMillis)` 和 `MAX(lastDataPointAtMillis)`。

同步时间只由用户点页面按钮触发，不再在扫码绑定后自动执行。首次成功即这枚贴片的使用开始；之后再次同步不覆盖。

**Why:** 新流程是先扫二维码、再把设备磁吸上去，用户本来就要手动同步时间；自动同步不再是必要步骤。去掉自动同步后，同步时间只剩“使用开始”一个含义，作为贴片事实比挂在某次使用周期上更准确。

**How to apply:** 改同步时间或读缓存归属时，写 `sensorPatch.firstSyncAtMillis` / `sensorPatch.lastDataPointAtMillis`，不要恢复 `patchUse` 上的同名列，也不要重新接绑定后的自动同步。
