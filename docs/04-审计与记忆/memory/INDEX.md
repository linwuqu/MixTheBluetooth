# 记忆索引

> 由 `python scripts/docs/docflow.py memory index` 生成，勿手改。

## 待确认（proposed）

| ID | 范围 | 摘要 | 来源提交 |
|---|---|---|---|
| [patch-usage-facts-in-sensor-patch](patch-usage-facts-in-sensor-patch.md) | patch | 贴片使用事实 firstSyncAtMillis / lastDataPointAtMillis 归 sensorPatch；同步时间由用户手动触发并代表使用开始 |  |

## 已确认（confirmed）

| ID | 范围 | 摘要 | 来源提交 |
|---|---|---|---|
| [connection-binding-survives-logout](connection-binding-survives-logout.md) | connection | 退出登录只断开连接，不删除 deviceBinding；下次登录仍标记上次连接设备，但仍需手动点选 | `654ca65`, `3adb6c8`, `e45b3fc` |
| [connection-bt24-filter-two-service-uuids](connection-bt24-filter-two-service-uuids.md) | connection | BT24 过滤条件是 BLE + 服务 UUID 0xFFE0/0xFFF0 + 厂商数据 0x4458，两个服务 UUID 都接受 | `654ca65`, `3adb6c8`, `e45b3fc` |
| [connection-manual-select-no-auto-connect](connection-manual-select-no-auto-connect.md) | connection | 扫描结果不自动连接，绑定只用于排序和「上次连接」标记，必须由用户点选设备 | `654ca65`, `3adb6c8`, `e45b3fc` |
| [connection-reconnect-three-attempts](connection-reconnect-three-attempts.md) | connection | 掉线后最多自动重连 3 次，每次超时 5s，失败间隔 1.5s；耗尽后上报重连失败并停在已掉线 | `654ca65`, `3adb6c8`, `e45b3fc` |
| [docs-design-folder-holds-construction-plans](docs-design-folder-holds-construction-plans.md) | docs | 设计稿目录同时放未施工设计与 AI 施工步骤，施工后代码成为事实源 | `263624b`, `86b5786`, `f956069` |
| [docs-functional-indexes-only](docs-functional-indexes-only.md) | docs | 不建目录门面 README，只保留有检索用途的全局与分区索引 | `263624b`, `86b5786`, `f956069` |
| [docs-no-glossary-use-term-checker](docs-no-glossary-use-term-checker.md) | docs | 不维护人类可读词汇表，术语规则由 scripts/docs/terms.json 与 docflow 检查强制执行 | `263624b`, `86b5786`, `f956069` |
| [docs-terms-need-context-not-global-replace](docs-terms-need-context-not-global-replace.md) | docs | 术语替换必须看语境，不能全局机械替换 | `263624b`, `86b5786`, `f956069` |
| [patch-terminology-sync-duration-validity](patch-terminology-sync-duration-validity.md) | patch | 贴片时间术语的语义与替换：同步时间、超过额定使用时长、超过有效期 | `263624b`, `86b5786`, `f956069` |

## 已实现（implemented）

（无）
