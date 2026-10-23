package com.biosensor.migratedev.decisioncore.patch

import com.biosensor.migratedev.decisioncore.DecisionCore
import com.biosensor.migratedev.decisioncore.Transition

/**
 * 贴片使用周期状态机：读周期 → 扫码 → 建周期 → 归档 → 刷新。
 *
 * 与读状态机同一条规矩：不 sleep、不碰相机、不碰数据库，只判该不该继续。
 *
 * 几条容易踩的规则：
 * - **解析不过不关页**：扫错码是最常见的事，停在扫码页换个码接着扫；
 * - **写完库重读而不是本地拼接**：端口是唯一事实源，最近周期顺序由 SQL 定；
 * - **归档只认 lease**：读开始时捕获的 useId 一路带到 [PatchEvent.DataArchived]，
 *   归档期间即使 UI 显示换片，也不会把数据写到另一枚；
 * - **过期/超限只提示**：提醒在翻译层按当前日期算，不进入状态机，也就不可能拦命令。
 */
object PatchDecisionCore : DecisionCore<PatchState, PatchEvent, PatchEffect> {

    override fun reduce(
        currentState: PatchState, event: PatchEvent
    ): Transition<PatchState, PatchEffect> = when (event) {
        is PatchEvent.SessionRequested -> Transition(
            PatchState(
                userId = event.userId,
                deviceId = event.deviceId,
                rebuilding = true,
            ),
            listOf(
                PatchEffect.LoadUses(event.userId, event.deviceId),
                // 升级后首次进入、以及每次冷启动，幂等整理一次存量归档。
                // 设备文件大时也只跑一遍，重复运行不会多出段或点。
                PatchEffect.RebuildArchive(event.userId, event.deviceId),
            )
        )

        is PatchEvent.UsesLoaded -> Transition(
            currentState.copy(
                activeUse = event.activeUse,
                recentUses = event.recentUses,
                loaded = true,
                sessionError = null,
                // 刚绑定完：端口重读成功才能关扫码页，保证「页关了 = 库里有」
                phase = if (currentState.phase == PatchPhase.BINDING) {
                    PatchPhase.IDLE
                } else {
                    currentState.phase
                },
                message = if (currentState.phase == PatchPhase.BINDING) {
                    null
                } else {
                    currentState.message
                },
            )
        )

        // 读不到不等于没绑过：只记原因，不自动开扫码页（否则会骗用户去绑一枚已经绑过的）
        is PatchEvent.LoadFailed -> Transition(
            currentState.copy(loaded = true, sessionError = event.reason)
        )

        PatchEvent.ScanRequested -> when (currentState.phase) {
            PatchPhase.IDLE -> Transition(
                currentState.copy(phase = PatchPhase.SCANNING, message = null)
            )
            // 已经在扫/写库：忽略（自动弹窗与点按钮可能撞在一起）
            else -> Transition(currentState)
        }

        is PatchEvent.ScanDismissed -> when (currentState.phase) {
            // 写库中不响应返回：写一下就完，让页面自己关，免得「页关了但绑定成了」
            PatchPhase.BINDING -> Transition(currentState)
            else -> Transition(
                currentState.copy(phase = PatchPhase.IDLE, message = event.reason)
            )
        }

        is PatchEvent.CodeScanned -> when (currentState.phase) {
            PatchPhase.SCANNING ->
                when (val parsed = decodePatchCode(event.text, event.rawBytes)) {
                    is PatchCodeResult.Ok -> Transition(
                        currentState.copy(phase = PatchPhase.BINDING, message = null),
                        listOf(
                            PatchEffect.Bind(
                                currentState.userId,
                                currentState.deviceId,
                                parsed.code,
                                event.atMillis,
                            )
                        )
                    )

                    is PatchCodeResult.Rejected ->
                        Transition(currentState.copy(message = parsed.reason))
                }

            // 迟到的回调：页面已关（退出子页后相机的最后几帧），或写库中
            else -> Transition(currentState)
        }

        PatchEvent.Bound -> Transition(
            currentState.copy(phase = PatchPhase.IDLE, message = null),
            listOf(
                PatchEffect.LoadUses(currentState.userId, currentState.deviceId),
                // 新周期建立后补一次：把时间落在窗口内、还没归过档的存量段补进去
                PatchEffect.RebuildArchive(currentState.userId, currentState.deviceId),
            )
        )

        // 写库失败留在扫码页：再扫一次还是这条路
        is PatchEvent.BindFailed -> Transition(
            currentState.copy(phase = PatchPhase.SCANNING, message = event.reason)
        )

        // 首次对时只写一次；本地先乐观更新，界面不用等重读。
        // 没有 activeUse 时门禁已经挡掉了对时，这里防御性忽略。
        is PatchEvent.SyncSucceeded -> {
            val use = currentState.activeUse
            if (use == null) {
                Transition(currentState)
            } else {
                Transition(
                    currentState.copy(
                        activeUse = if (use.firstSyncAtMillis == null) {
                            use.copy(firstSyncAtMillis = event.atMillis)
                        } else {
                            use
                        }
                    ),
                    if (use.firstSyncAtMillis == null) {
                        listOf(PatchEffect.RecordFirstSync(use.useId, event.atMillis))
                    } else {
                        emptyList()
                    },
                )
            }
        }

        // 读完成：设备文件已写，开始整理本次新增段。归档串行，已在整理则忽略
        // （读命令本身互斥，重复事件只可能来自迟到的转发）。
        is PatchEvent.DataArchived -> if (currentState.archivingUseId != null) {
            Transition(currentState)
        } else {
            Transition(
                currentState.copy(archivingUseId = event.useId),
                listOf(
                    PatchEffect.ArchiveRead(
                        event.useId, event.devicePath, event.writtenAtMillis
                    )
                ),
            )
        }

        is PatchEvent.ArchiveCompleted -> Transition(
            currentState.copy(
                activeUse = currentState.activeUse.refreshedBy(event.use),
                recentUses = currentState.recentUses.replacedBy(event.use),
                archivingUseId = null,
            )
        )

        is PatchEvent.ArchiveFailed -> Transition(
            currentState.copy(archivingUseId = null, message = event.reason)
        )

        PatchEvent.RebuildRequested -> if (currentState.rebuilding) {
            Transition(currentState)
        } else {
            Transition(
                currentState.copy(rebuilding = true),
                listOf(PatchEffect.RebuildArchive(currentState.userId, currentState.deviceId)),
            )
        }

        is PatchEvent.RebuildFinished -> Transition(
            currentState.copy(rebuilding = false, message = event.reason ?: currentState.message),
            listOf(PatchEffect.LoadUses(currentState.userId, currentState.deviceId)),
        )

        is PatchEvent.HistoryRequested -> Transition(
            currentState.copy(history = PatchHistoryState.Loading),
            listOf(
                PatchEffect.LoadHistory(
                    PatchHistoryQuery(
                        userId = currentState.userId,
                        deviceId = currentState.deviceId,
                        fromText = event.fromText,
                        toText = event.toText,
                    )
                )
            ),
        )

        is PatchEvent.HistoryLoaded -> Transition(
            currentState.copy(history = event.result.toState(event.fromText, event.toText))
        )

        is PatchEvent.MeasurementsRequested -> Transition(
            currentState,
            listOf(
                PatchEffect.LoadMeasurements(
                    event.useId, event.fromText, event.toText
                )
            ),
        )

        is PatchEvent.MeasurementsLoaded -> Transition(
            currentState.copy(
                measurements = currentState.measurements + (event.useId to event.result)
            )
        )
    }
}

private fun PatchUse?.refreshedBy(updated: PatchUse): PatchUse? =
    if (this == null || useId != updated.useId) this else updated

private fun List<PatchUse>.replacedBy(updated: PatchUse): List<PatchUse> =
    map { if (it.useId == updated.useId) updated else it }

private fun PatchHistoryResult.toState(
    fromText: String,
    toText: String,
): PatchHistoryState = when (this) {
    is PatchHistoryResult.Ok -> PatchHistoryState.Loaded(fromText, toText, items)
    PatchHistoryResult.NotConfigured -> PatchHistoryState.NotConfigured
    is PatchHistoryResult.Failed -> PatchHistoryState.Failed(reason)
}
