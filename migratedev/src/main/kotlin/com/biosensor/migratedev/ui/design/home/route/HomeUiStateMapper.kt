package com.biosensor.migratedev.ui.design.home.route

import com.biosensor.migratedev.decisioncore.cgm.CgmCommandPurpose
import com.biosensor.migratedev.decisioncore.cgm.CgmReadPhase
import com.biosensor.migratedev.decisioncore.patch.PatchUseSnapshot
import com.biosensor.migratedev.decisioncore.upload.ResultPoint
import com.biosensor.migratedev.decisioncore.upload.UploadPhase
import com.biosensor.migratedev.translation.cgm.CgmConnectionStatus
import com.biosensor.migratedev.translation.cgm.CgmUiState
import com.biosensor.migratedev.translation.patch.PatchUiState
import com.biosensor.migratedev.ui.design.component.item.button.ActionButtonEmphasis
import com.biosensor.migratedev.ui.design.component.item.button.ActionButtonState
import com.biosensor.migratedev.ui.design.component.item.feedback.PatchBannerState
import com.biosensor.migratedev.ui.design.home.model.DeviceState
import com.biosensor.migratedev.ui.design.home.model.GlucoseAxisTick
import com.biosensor.migratedev.ui.design.home.model.GlucoseChartPoint
import com.biosensor.migratedev.ui.design.home.model.HomeActionKind
import com.biosensor.migratedev.ui.design.home.model.HomeActionUi
import com.biosensor.migratedev.ui.design.home.model.HomeBannerUi
import com.biosensor.migratedev.ui.design.home.model.HomeDeviceUi
import com.biosensor.migratedev.ui.design.home.model.HomeDialogUi
import com.biosensor.migratedev.ui.design.home.model.HomeGlucoseRange
import com.biosensor.migratedev.ui.design.home.model.HomeGuideAction
import com.biosensor.migratedev.ui.design.home.model.HomeHeaderContent
import com.biosensor.migratedev.ui.design.home.model.HomePatchUi
import com.biosensor.migratedev.ui.design.home.model.HomePermissionKind
import com.biosensor.migratedev.ui.design.home.model.HomeStatisticsUi
import com.biosensor.migratedev.ui.design.home.model.HomeTrendUi
import com.biosensor.migratedev.ui.design.home.model.HomeUiState
import com.biosensor.migratedev.ui.design.home.model.PatchProgressState
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 把 CGM / 贴片翻译层状态映射为首页展示模型。
 *
 * 约束：
 * - 阈值未批准，比例与达标时长返回 null，圆环不画扇区（R01）。
 * - 断连、失败时保留上一次读数（R03）。
 * - 「开始检测」当前没有设备指令，首页只提供可执行的「更新数据」。
 */
object HomeUiStateMapper {
    private const val PATCH_LIFETIME_MILLIS = 12L * 60 * 60 * 1000
    private const val NEAR_EXPIRY_FRACTION = 0.8f

    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")
    private val dateFormat = DateTimeFormatter.ofPattern("M-d")
    private val rawTimeFormats = listOf(
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"),
    )

    fun map(
        cgm: CgmUiState,
        patch: PatchUiState,
        nowMillis: Long = System.currentTimeMillis(),
        today: LocalDate = LocalDate.now(),
        cameraPermissionGranted: Boolean = true,
    ): HomeUiState {
        val activeUse = patch.activeUse
        val snapshot = patch.snapshot
        val patchBound = activeUse != null || snapshot != null
        val patchLoaded = patch.loaded
        val synced = snapshot?.synced == true
        val awaiting = cgm.awaitingMeasurement
        val reconnecting = cgm.connectionStatus == CgmConnectionStatus.Reconnecting
        val connected = cgm.connectionStatus == CgmConnectionStatus.Connected
        val running = cgm.readPhase.running || cgm.uploadPhase.running || cgm.shortRunning

        val reading = readPoints(cgm, today)
        val patchUi = buildPatch(activeUse != null, activeUse?.shortId, snapshot, nowMillis)
        val patchExpired = patchUi.state == PatchProgressState.Expired
        val latest = reading?.dayPoints?.lastOrNull()

        val header = when {
            latest != null -> HomeHeaderContent.Reading(
                value = formatGlucose(latest.value),
                unit = "mmol/L",
                range = HomeGlucoseRange.InRange,
            )

            reconnecting -> HomeHeaderContent.Stage(
                title = "正在重新连接",
                description = "连接中断，正在尝试恢复蓝牙",
            )

            !connected -> HomeHeaderContent.Stage(
                title = "设备已断开",
                description = "重新连接后继续更新数据",
            )

            !patchLoaded -> HomeHeaderContent.Stage(
                title = "正在准备",
                description = "正在读取贴片信息",
            )

            !patchBound -> HomeHeaderContent.Stage(
                title = "设备已连接",
                description = "扫描贴片二维码，完成检测准备",
            )

            awaiting -> HomeHeaderContent.Stage(
                title = "对时完成",
                description = "等待贴片产生测量数据，稍后回到首页读取",
            )

            !synced && cgm.shortRunning -> HomeHeaderContent.Stage(
                title = "正在开始检测",
                description = "正在向设备写入对时与贴片编号",
            )

            !synced -> HomeHeaderContent.Stage(
                title = "准备就绪",
                description = "点击开始检测，向贴片写入对时与编号",
            )

            running -> HomeHeaderContent.Stage(
                title = "正在获取数据",
                description = "正在读取设备中的监测节点",
            )

            else -> HomeHeaderContent.Stage(
                title = "准备就绪",
                description = "点击更新数据，读取设备中的监测节点",
            )
        }

        val action = when {
            patchExpired -> action("扫描新贴片", HomeActionKind.ScanNewPatch)
            reconnecting -> action(
                "重新连接中…",
                HomeActionKind.Reconnect,
                state = ActionButtonState.Loading,
            )

            !connected -> action("重新连接", HomeActionKind.Reconnect)
            !patchLoaded -> action(
                "准备中…",
                HomeActionKind.None,
                state = ActionButtonState.Loading,
            )

            !patchBound -> action(
                "扫描贴片二维码",
                HomeActionKind.ScanPatch,
                ActionButtonEmphasis.Primary,
            )

            awaiting -> action(
                "等待测量",
                HomeActionKind.None,
                state = ActionButtonState.Disabled,
            )

            !synced && cgm.shortRunning -> action(
                "开始中…",
                HomeActionKind.SyncTime,
                emphasis = ActionButtonEmphasis.Primary,
                state = ActionButtonState.Loading,
            )

            !synced -> action(
                "开始检测",
                HomeActionKind.SyncTime,
                ActionButtonEmphasis.Primary,
            )

            running -> action(
                "更新中…",
                HomeActionKind.Update,
                state = ActionButtonState.Loading,
            )

            else -> action("更新数据", HomeActionKind.Update)
        }

        val banners = buildList {
            if (!connected) {
                add(
                    HomeBannerUi.Connection(
                        when {
                            reconnecting -> "连接中断 · 正在重连"
                            latest != null -> "连接已中断 · 当前显示上次读数"
                            else -> "连接已中断"
                        }
                    )
                )
            }
            if (connected && patchLoaded && !patchBound) {
                if (!cameraPermissionGranted) {
                    add(
                        HomeBannerUi.Permission(
                            "未开启相机权限，无法扫描贴片",
                            "去开启",
                            HomePermissionKind.Camera,
                        )
                    )
                } else {
                    add(
                        HomeBannerUi.Guide(
                            "设备已连接 · 请扫描贴片二维码完成绑定",
                            "去扫描",
                            HomeGuideAction.ScanPatch,
                        )
                    )
                }
            }
            if (patchExpired) {
                add(
                    HomeBannerUi.Patch(
                        PatchBannerState.Expired,
                        if (snapshot?.overLimit == true) {
                            "使用时长已超过上限 · 建议更换"
                        } else {
                            "贴片已到期 · 请扫描新贴片"
                        },
                    )
                )
            } else if (patchUi.state == PatchProgressState.NearExpiry) {
                add(
                    HomeBannerUi.Patch(
                        PatchBannerState.NearExpiry,
                        "贴片即将到期 · ${patchUi.remainingText}",
                    )
                )
            }
        }

        return HomeUiState(
            header = header,
            action = action,
            timeText = timeText(
                latest = reading?.dayPoints?.lastOrNull(),
                reconnecting = reconnecting,
                connected = connected,
                patchLoaded = patchLoaded,
                patchBound = patchBound,
                synced = synced,
                awaiting = awaiting,
                running = running,
                today = today,
            ),
            trend = trend(reading, activeUse?.shortId, patchUi, today),
            statistics = statistics(reading),
            patch = patchUi,
            device = HomeDeviceUi(
                state = if (connected) DeviceState.Connected else DeviceState.Disconnected,
                deviceId = cgm.deviceId?.takeIf { it.isNotBlank() }
                    ?: activeUse?.deviceId?.takeIf { it.isNotBlank() }
                    ?: "尚未连接设备",
            ),
            banners = banners,
            dialog = failureDialog(cgm) ?: syncFailureDialog(cgm) ?: cgm.hint
                ?.takeIf { it.isNotBlank() }
                ?.let { HomeDialogUi(title = "操作未完成", body = it, primaryLabel = "知道了") },
        )
    }

    private fun action(
        label: String,
        kind: HomeActionKind,
        emphasis: ActionButtonEmphasis = ActionButtonEmphasis.Secondary,
        state: ActionButtonState = ActionButtonState.Default,
    ) = HomeActionUi(label = label, emphasis = emphasis, state = state, kind = kind)

    private fun timeText(
        latest: MappedPoint?,
        reconnecting: Boolean,
        connected: Boolean,
        patchLoaded: Boolean,
        patchBound: Boolean,
        synced: Boolean,
        awaiting: Boolean,
        running: Boolean,
        today: LocalDate,
    ): String {
        if (latest != null) {
            val prefix = if (latest.date == today) "今天 " else ""
            return "监测时间 · $prefix${latest.dateTime.format(timeFormat)}"
        }
        return when {
            reconnecting -> "正在重新连接"
            !connected -> "设备已断开"
            !patchLoaded -> "正在读取贴片信息"
            !patchBound -> "尚未扫描贴片"
            awaiting -> "对时完成 · 等待测量"
            !synced -> "尚未开始检测"
            running -> "尚未获取读数"
            else -> "尚未获取读数"
        }
    }

    private fun trend(
        reading: Reading?,
        shortId: String?,
        patchUi: HomePatchUi,
        today: LocalDate,
    ): HomeTrendUi {
        val dayPoints = reading?.dayPoints.orEmpty()
        val date = reading?.dayPoints?.lastOrNull()?.date ?: today
        val patchLabel = when {
            shortId == null -> "未绑定"
            patchUi.state == PatchProgressState.Unknown -> "贴片 $shortId"
            else -> "贴片 $shortId"
        }
        return HomeTrendUi(
            points = dayPoints.map { it.chart },
            dateLabel = date.format(dateFormat) + if (date == today) " (今天)" else "",
            patchLabel = patchLabel,
            axisTicks = axisTicks(dayPoints.map { it.chart }),
            dateEnabled = false,
            patchEnabled = false,
        )
    }

    private fun statistics(reading: Reading?): HomeStatisticsUi {
        val points = reading?.dayPoints.orEmpty()
        val values = points.map { it.value }
        val durationMillis = if (points.size > 1) {
            Duration.between(points.first().dateTime, points.last().dateTime)
                .toMillis()
                .coerceAtLeast(0L)
        } else {
            0L
        }
        return HomeStatisticsUi(
            highest = values.maxOrNull()?.toDouble(),
            lowest = values.minOrNull()?.toDouble(),
            average = values.takeIf { it.isNotEmpty() }?.average(),
            unit = "mmol/L",
            // R01：阈值未批准，比例与达标时长不参与真实计算。
            inRangePercent = null,
            highPercent = null,
            lowPercent = null,
            inRangeDurationText = "—",
            totalDurationText = formatDuration(durationMillis),
        )
    }

    private fun buildPatch(
        bound: Boolean,
        shortId: String?,
        snapshot: PatchUseSnapshot?,
        nowMillis: Long,
    ): HomePatchUi {
        if (!bound) {
            return HomePatchUi(
                state = PatchProgressState.Unknown,
                statusText = "未绑定贴片",
                usedFraction = null,
                usedText = "已使用 —",
                remainingText = "剩余时间 —",
            )
        }
        val id = shortId ?: snapshot?.patchId?.take(8).orEmpty()
        val first = snapshot?.firstSyncAtMillis
        val last = snapshot?.lastDataPointAtMillis
        val active = snapshot?.active ?: true
        val end = if (active) nowMillis else (last ?: nowMillis)
        val used = first?.let { (end - it).coerceIn(0L, PATCH_LIFETIME_MILLIS) }
        val fraction = used?.toFloat()?.div(PATCH_LIFETIME_MILLIS.toFloat())
        val expired = snapshot?.expired == true || snapshot?.overLimit == true ||
            (fraction != null && fraction >= 1f)
        val nearExpiry = !expired && fraction != null && fraction >= NEAR_EXPIRY_FRACTION
        val state = when {
            expired -> PatchProgressState.Expired
            nearExpiry -> PatchProgressState.NearExpiry
            first == null -> PatchProgressState.Unknown
            else -> PatchProgressState.Active
        }
        val statusText = when {
            expired -> "贴片 $id · 已到期"
            first == null -> "贴片 $id · 待开始"
            else -> "贴片 $id · 使用中"
        }
        return HomePatchUi(
            state = state,
            statusText = statusText,
            usedFraction = fraction,
            usedText = fraction?.let { "已使用${(it * 100).roundToInt()}%" } ?: "已使用 —",
            remainingText = used?.let { "剩余${formatDuration(PATCH_LIFETIME_MILLIS - it)}" }
                ?: "剩余时间 —",
        )
    }

    private fun syncFailureDialog(cgm: CgmUiState): HomeDialogUi? {
        val result = cgm.shortResult ?: return null
        if (result.purpose != CgmCommandPurpose.SYNC_TIME || result.ok) return null
        val legacyFirmware = isLegacyTimeRejection(result.message)
        return HomeDialogUi(
            title = "开始检测失败",
            body = buildString {
                append("对时未完成。\n")
                append(if (legacyFirmware) LEGACY_TIME_MESSAGE else result.message.ifBlank {
                    "请检查连接后重试。"
                })
            },
            primaryLabel = if (legacyFirmware) "知道了" else "重新对时",
            secondaryLabel = if (legacyFirmware) null else "稍后",
        )
    }

    /** 设备回的是帮助文本(Error! Use: TIME,... / ALL / ...),不能原样当成命令展示。 */
    private fun isLegacyTimeRejection(message: String): Boolean =
        message.contains("Error", ignoreCase = true) &&
            message.contains("TIME", ignoreCase = true) &&
            (message.contains("Use:", ignoreCase = true) || message.contains("年"))

    private const val LEGACY_TIME_MESSAGE =
        "设备固件不支持带贴片编号的对时（旧固件）。\n请升级固件后再试。"

    private fun failureDialog(cgm: CgmUiState): HomeDialogUi? {
        val uploadFailed = cgm.uploadPhase == UploadPhase.FAILED
        val readFailed = cgm.readPhase == CgmReadPhase.FAILED ||
            cgm.readPhase == CgmReadPhase.ERROR
        if (!uploadFailed && !readFailed) return null
        val hasReading = cgm.result?.units?.any { it.points.isNotEmpty() } == true
        val reason = cgm.uploadMessage ?: cgm.readMessage
        return if (hasReading) {
            HomeDialogUi(
                title = "更新失败",
                body = buildString {
                    append("已保留原读数及监测时间。\n")
                    append(reason?.takeIf { it.isNotBlank() } ?: "请检查连接后重试。")
                },
                primaryLabel = "重新更新",
                secondaryLabel = "保留当前读数",
            )
        } else {
            HomeDialogUi(
                title = "获取数据失败",
                body = buildString {
                    append("暂未获取到监测数据。\n")
                    append(reason?.takeIf { it.isNotBlank() } ?: "请检查连接后重试。")
                },
                primaryLabel = "重新获取",
                secondaryLabel = "稍后再试",
            )
        }
    }

    private data class MappedPoint(
        val point: ResultPoint,
        val chart: GlucoseChartPoint,
        val dateTime: LocalDateTime,
        val date: LocalDate,
        val value: Float,
    )

    private data class Reading(
        val dayPoints: List<MappedPoint>,
    )

    private fun readPoints(cgm: CgmUiState, today: LocalDate): Reading? {
        val unit = cgm.result?.units?.firstOrNull { it.points.isNotEmpty() } ?: return null
        val mapped = unit.points.mapIndexedNotNull { index, point ->
            val value = point.predicted
            if (!value.isFinite() || value <= 0.0) return@mapIndexedNotNull null
            val dateTime = parseRawTime(point.rawTime)
            val minutes = dateTime?.let { it.hour * 60 + it.minute } ?: (index * 5)
            val label = dateTime?.format(timeFormat) ?: formatMinutes(minutes)
            MappedPoint(
                point = point,
                chart = GlucoseChartPoint(
                    value = value.toFloat(),
                    label = label,
                    timeMinutes = minutes,
                ),
                dateTime = dateTime ?: today.atStartOfDay().plusMinutes(minutes.toLong()),
                date = dateTime?.toLocalDate() ?: today,
                value = value.toFloat(),
            )
        }
        if (mapped.isEmpty()) return null
        val latestDate = mapped.maxOf { it.date }
        val day = mapped
            .filter { it.date == latestDate }
            .sortedBy { it.chart.timeMinutes ?: 0 }
        if (day.isEmpty()) return null
        return Reading(dayPoints = day)
    }

    private fun axisTicks(points: List<GlucoseChartPoint>): List<GlucoseAxisTick> {
        if (points.size < 2) return emptyList()
        val indices = listOf(
            0,
            points.size / 4,
            points.size / 2,
            points.size * 3 / 4,
            points.lastIndex,
        ).distinct().sorted()
        return indices.map { index ->
            GlucoseAxisTick(
                label = points[index].label,
                timeMinutes = points[index].timeMinutes ?: index,
            )
        }
    }

    private fun parseRawTime(text: String?): LocalDateTime? {
        if (text.isNullOrBlank()) return null
        for (format in rawTimeFormats) {
            try {
                return LocalDateTime.parse(text, format)
            } catch (_: DateTimeParseException) {
            }
        }
        return null
    }

    private fun formatGlucose(value: Float): String =
        String.format(Locale.US, "%.1f", value)

    private fun formatMinutes(minutes: Int): String {
        val normalized = ((minutes % (24 * 60)) + 24 * 60) % (24 * 60)
        return String.format(Locale.US, "%02d:%02d", normalized / 60, normalized % 60)
    }

    private fun formatDuration(millis: Long): String {
        val totalMinutes = (millis / 60_000L).coerceAtLeast(0)
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return when {
            hours > 0 && minutes > 0 -> "${hours}h${minutes}m"
            hours > 0 -> "${hours}h"
            else -> "${minutes}m"
        }
    }
}
