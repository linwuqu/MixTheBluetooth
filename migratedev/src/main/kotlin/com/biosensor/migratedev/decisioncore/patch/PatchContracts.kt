package com.biosensor.migratedev.decisioncore.patch

import java.time.LocalDate

/** 短号长度：界面上靠它分辨是哪一枚贴片。 */
private const val SHORT_ID_LENGTH = 8

enum class PatchUseState { ACTIVE, ENDED }

/** 贴片静态信息；`schemaVersion = 0` 表示迁移来的旧文本行，不是 V1。 */
data class PatchInfo(
    val patchId: String,
    val schemaVersion: Int,
    val modelId: Int? = null,
    val lotNo: String? = null,
    val manufacturedOn: LocalDate? = null,
    val expiresOn: LocalDate? = null,
    val maxUseMinutes: Int? = null,
    val calibrationRef: String? = null,
    /** 旧文本码没有厂商信息。 */
    val manufacturer: String? = null,
    val traceabilityId: String? = null,
) {
    val shortId: String get() = patchId.take(SHORT_ID_LENGTH)
    val legacy: Boolean get() = schemaVersion == 0
}

/**
 * 一次使用周期：某账号在某台设备上，从扫到某枚贴片到换片为止。
 *
 * 字段与库表 `patchUse` 一一对应，但**不引用生成的库类型**——决策核不认数据库。
 */
data class PatchUse(
    val useId: String,
    val info: PatchInfo,
    val userId: String,
    val deviceId: String,
    val boundAtMillis: Long,
    val firstSyncAtMillis: Long? = null,
    val lastDataPointAtMillis: Long? = null,
    val lastMeasuredAtText: String? = null,
    val endedAtMillis: Long? = null,
    val state: PatchUseState = PatchUseState.ACTIVE,
    /** 相对 [com.biosensor.migratedev.port.adapter.localport.FileSpace.RECEIVED] 的路径。 */
    val archivePath: String,
    val archivedSegments: Int = 0,
    val archivedMeasurements: Int = 0,
    val archivedPoints: Int = 0,
    val lastUploadAtMillis: Long? = null,
    val baselineDeviceBytes: Long = 0,
    val baselineSegmentCount: Int = 0,
    val baselineTailSha256: String? = null,
    val lastSummaryAtText: String? = null,
    val lastSummaryEis1: String? = null,
    val lastSummaryEis2: String? = null,
    val lastSummaryCa: String? = null,
) {
    val shortId: String get() = info.patchId.take(SHORT_ID_LENGTH)

    /** 首次对时 → 最后数据点；未对时或还没有新数据时为 null。 */
    val usageMillis: Long?
        get() {
            val start = firstSyncAtMillis ?: return null
            val end = lastDataPointAtMillis ?: return null
            return (end - start).coerceAtLeast(0)
        }

    fun expiredAt(today: LocalDate): Boolean =
        info.expiresOn?.let { today > it } ?: false

    fun overLimit(): Boolean {
        val used = usageMillis ?: return false
        val max = info.maxUseMinutes ?: return false
        return used > max * 60_000L
    }
}

/** 门禁只读快照；`archiving` 由 `PatchState.archivingUseId` 补进来。 */
data class PatchUseSnapshot(
    val useId: String,
    val patchId: String,
    val boundAtMillis: Long,
    val firstSyncAtMillis: Long?,
    val archivePath: String,
    val archivedPoints: Int,
    val state: PatchUseState,
    val expired: Boolean,
    val overLimit: Boolean,
    val archiving: Boolean,
)

/** 读/上传开始时取一次；整个命令期间不变，避免中途换片导致归属乱。 */
data class PatchLease(val useId: String, val patchId: String, val archivePath: String)

interface PatchGate {
    fun snapshot(): PatchUseSnapshot?

    fun acquireLease(): PatchLease?
}

/** 只用于 UI 红字/横幅；不参与命令门禁，不阻断命令。 */
fun patchWarning(use: PatchUseSnapshot): String? = when {
    use.expired -> "贴片已过期，建议更换"
    use.overLimit -> "使用时长已超过上限，建议更换"
    else -> null
}

/** 归档文件名：`cgm/patches/{patchId}_{boundAtMillis}.txt`；界面展示为 【ID】+【时间戳】.txt。 */
fun patchArchivePath(patchId: String, boundAtMillis: Long): String =
    "cgm/patches/${safePatchFileName(patchId)}_$boundAtMillis.txt"

fun safePatchFileName(patchId: String): String =
    patchId.replace(Regex("[^A-Za-z0-9._-]"), "_")

enum class PatchPhase {
    /** 扫码子页关着。 */
    IDLE,

    /** 子页开着，等一个能解析的码。 */
    SCANNING,

    /** 码解析过了，在写库。写库期间不收新码。 */
    BINDING;

    /** 子页是否占着屏幕——写库时也还开着，所以不只是 SCANNING。 */
    val scanning: Boolean get() = this != IDLE
}

/**
 * 贴片域的全部状态。
 *
 * 状态机不做 IO：相机在界面，数据库/文件在端口，这里只记「扫到没、写库成没、
 * 当前哪个周期、归档/重建进行到哪」。
 */
data class PatchState(
    val phase: PatchPhase = PatchPhase.IDLE,
    val userId: String = "",
    val deviceId: String = "",
    /** 当前 ACTIVE 周期；没有就是 null，命令应被门禁挡住。 */
    val activeUse: PatchUse? = null,
    /** 这台设备用过的周期，最近的排前。 */
    val recentUses: List<PatchUse> = emptyList(),
    /** 已经读过一次库。没读过时不下「还没绑过」的结论。 */
    val loaded: Boolean = false,
    /** 读库失败；和扫码解析错误分开。 */
    val sessionError: String? = null,
    /** 正在把设备文件里的新段归到某个周期；期间禁止读/上传。 */
    val archivingUseId: String? = null,
    /** 正在重建存量归档。 */
    val rebuilding: Boolean = false,
    /** 扫码/绑定错误。 */
    val message: String? = null,
    /** 过期/超限提醒；不阻断。 */
    val warning: String? = null,
    /** 后端历史查询子状态。 */
    val history: PatchHistoryState = PatchHistoryState.Idle,
    /** 按周期展开的测量结果（useId → 后端返回）。 */
    val measurements: Map<String, PatchHistoryResult> = emptyMap(),
)

sealed interface PatchEvent {
    /** 会话建立：读这台设备当前的活动周期与最近周期（翻译层 init 时发）。 */
    data class SessionRequested(val userId: String, val deviceId: String) : PatchEvent

    data class UsesLoaded(
        val activeUse: PatchUse?,
        val recentUses: List<PatchUse>,
    ) : PatchEvent

    data class LoadFailed(val reason: String) : PatchEvent

    /** UI：开扫码子页。 */
    data object ScanRequested : PatchEvent

    /**
     * UI：关扫码子页（返回键 / 跳过）。[reason] 非空时留在 CGM 页上说明为什么没扫成
     * （如相机权限被拒）；用户主动跳过就是 null。
     */
    data class ScanDismissed(val reason: String? = null) : PatchEvent

    /** 相机回调；[atMillis] 由界面层取一次，避免排队延迟。 */
    data class CodeScanned(
        val text: String?,
        val rawBytes: ByteArray?,
        val atMillis: Long,
    ) : PatchEvent

    data object Bound : PatchEvent

    data class BindFailed(val reason: String) : PatchEvent

    /** 对时成功（Cgm 经 Root 转发）；只写一次首次对时。 */
    data class SyncSucceeded(val atMillis: Long) : PatchEvent

    /** 读缓存完成：设备文件已写，通知贴片域把新段归到 lease 对应的周期。 */
    data class DataArchived(
        val devicePath: String,
        val useId: String,
        val writtenAtMillis: Long,
    ) : PatchEvent

    /** 归档完成，带上刷新后的周期。 */
    data class ArchiveCompleted(val use: PatchUse) : PatchEvent

    data class ArchiveFailed(val reason: String) : PatchEvent

    /** 存量归档重建结束；[reason] 非空表示有部分段没归进去。 */
    data class RebuildFinished(val reason: String? = null) : PatchEvent

    /** UI：手动重新整理存量数据。 */
    data object RebuildRequested : PatchEvent

    /** UI：按时间范围查询后端历史。 */
    data class HistoryRequested(val fromText: String, val toText: String) : PatchEvent

    /** UI：展开某个周期的测量明细。 */
    data class MeasurementsRequested(
        val useId: String,
        val fromText: String,
        val toText: String,
    ) : PatchEvent

    data class HistoryLoaded(
        val result: PatchHistoryResult,
        val fromText: String = "",
        val toText: String = "",
    ) : PatchEvent

    data class MeasurementsLoaded(
        val useId: String,
        val result: PatchHistoryResult,
        val fromText: String = "",
        val toText: String = "",
    ) : PatchEvent
}

sealed interface PatchEffect {
    data class LoadUses(val userId: String, val deviceId: String) : PatchEffect

    /** 扫到新片：结束旧周期（如有）、插入新周期、记录设备文件基线。 */
    data class Bind(
        val userId: String,
        val deviceId: String,
        val code: PatchCode,
        val atMillis: Long,
    ) : PatchEffect

    data class RecordFirstSync(val useId: String, val atMillis: Long) : PatchEffect

    data class ArchiveRead(
        val useId: String,
        val devicePath: String,
        val writtenAtMillis: Long,
    ) : PatchEffect

    data class RebuildArchive(val userId: String, val deviceId: String) : PatchEffect

    data class LoadHistory(val query: PatchHistoryQuery) : PatchEffect

    data class LoadMeasurements(
        val useId: String,
        val fromText: String,
        val toText: String,
    ) : PatchEffect
}

// ── 历史：App 不存历史，只转发后端结果 ──

data class PatchHistoryQuery(
    val userId: String,
    val deviceId: String,
    /** yyyy-MM-dd HH:mm:ss，设备时间。 */
    val fromText: String,
    val toText: String,
    val limit: Int = 200,
)

sealed interface PatchHistoryResult {
    data class Ok(val items: List<PatchHistoryItem>) : PatchHistoryResult

    /** 后端接口未接入。 */
    data object NotConfigured : PatchHistoryResult

    data class Failed(val reason: String) : PatchHistoryResult
}

data class PatchHistoryItem(
    val useId: String,
    val patchId: String,
    val lotNo: String?,
    val manufacturer: String?,
    val boundAtMillis: Long,
    val firstSyncAtMillis: Long?,
    val lastDataPointAtMillis: Long?,
    val measurementCount: Int,
    val segmentCount: Int,
    val pointCount: Int,
    val summaryAtText: String?,
    val summaryEis1: String?,
    val summaryEis2: String?,
    val summaryCa: String?,
)

sealed interface PatchHistoryState {
    data object Idle : PatchHistoryState

    data object Loading : PatchHistoryState

    data class Loaded(
        val fromText: String,
        val toText: String,
        val items: List<PatchHistoryItem>,
    ) : PatchHistoryState

    data object NotConfigured : PatchHistoryState

    data class Failed(val reason: String) : PatchHistoryState
}
