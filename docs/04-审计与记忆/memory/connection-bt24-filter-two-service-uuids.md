---
id: connection-bt24-filter-two-service-uuids
type: fact
scope: connection
status: confirmed
summary: BT24 过滤条件是 BLE + 服务 UUID 0xFFE0/0xFFF0 + 厂商数据 0x4458，两个服务 UUID 都接受
impact: 只认 0xFFE0 会漏掉广播 0xFFF0 的 BT24；改筛选条件先看 SDK 的 isHcModule 实现
source_commits: [654ca65, 3adb6c8, e45b3fc]
verified_at: 2026-10-30
evidence:
  - migratedev/src/main/kotlin/com/biosensor/migratedev/port/adapter/bluetoothport/BluetoothClient.kt#L55-L59
  - migratedev/src/main/kotlin/com/biosensor/migratedev/port/adapter/bluetoothport/BluetoothClient.kt#L158-L166
  - bluetoothlibrary/src/main/java/com/hc/bluetoothlibrary/DeviceModule.java#L211-L240
supersedes: []
---

`BluetoothClient.updateList` 只把满足以下条件的设备交给上层：

```text
isBLE
∧ isHcModule(false, null)          // 16 位服务 UUID = 0xFFE0 或 0xFFF0
∧ hasManufacturerData(0x4458)      // 存在厂商 ID 0x4458 的数据
```

`isHcModule(false, null)` 的实现是 `data.equals("0xFFE0") || data.equals("0xFFF0")`，不是只认 FFE0。`updateMessyCode` 走同一条路径。

**Why:** 旧文档只写了 FFE0，容易让后续维护者把 0xFFF0 的设备误判为杂牌；筛选发生在能力层入口，上层看不到被过滤的设备，问题很难从 UI 发现。

**How to apply:** 调整 BT24 识别条件时，同时检查 `BluetoothClient.isBt24` 和 SDK 的 `DeviceModule.isHcModule`，并补一条覆盖两个服务 UUID 的测试或真机记录。
