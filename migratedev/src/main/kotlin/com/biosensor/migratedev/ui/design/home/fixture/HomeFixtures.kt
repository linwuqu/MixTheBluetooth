package com.biosensor.migratedev.ui.design.home.fixture

import com.biosensor.migratedev.ui.design.component.item.button.ActionButtonEmphasis
import com.biosensor.migratedev.ui.design.component.item.button.ActionButtonState
import com.biosensor.migratedev.ui.design.component.item.selection.DropdownItem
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
import com.biosensor.migratedev.ui.design.home.model.HomeHeaderContent
import com.biosensor.migratedev.ui.design.home.model.HomeOverlayUi
import com.biosensor.migratedev.ui.design.home.model.HomePatchUi
import com.biosensor.migratedev.ui.design.home.model.HomeStatisticsUi
import com.biosensor.migratedev.ui.design.home.model.HomeTrendUi
import com.biosensor.migratedev.ui.design.home.model.HomeUiState
import com.biosensor.migratedev.ui.design.home.model.PatchProgressState
import java.util.Locale

private const val DEVICE_ID = "HIB592NU5415"
private const val TODAY = "11-6 (今天)"
private const val PATCH_1 = "贴片1（08:00–20:00）"
private const val READ_TIME = "监测时间 · 今天 12:20"
private const val NOT_CONNECTED = "未连接设备"
private const val NOT_STARTED = "尚未开始检测"
private const val NO_READING = "尚未获取读数"

private fun chartPoint(value: Float, hour: Int, minute: Int): GlucoseChartPoint =
    GlucoseChartPoint(
        value = value,
        label = String.format(Locale.US, "%02d:%02d", hour, minute),
        timeMinutes = hour * 60 + minute,
    )

private fun tick(hour: Int, minute: Int): GlucoseAxisTick =
    GlucoseAxisTick(
        label = String.format(Locale.US, "%02d:%02d", hour, minute),
        timeMinutes = hour * 60 + minute,
    )

// 设计稿节点曲线：08:00–12:15 每 15 分钟一个点，末点 12:20。
private val demoPoints = listOf(
    chartPoint(6.2f, 8, 0),
    chartPoint(6.9f, 8, 15),
    chartPoint(8.4f, 8, 30),
    chartPoint(10.4f, 8, 45),
    chartPoint(9.5f, 9, 0),
    chartPoint(7.8f, 9, 15),
    chartPoint(6.4f, 9, 30),
    chartPoint(5.3f, 9, 45),
    chartPoint(4.7f, 10, 0),
    chartPoint(5.5f, 10, 15),
    chartPoint(7.0f, 10, 30),
    chartPoint(8.8f, 10, 45),
    chartPoint(9.4f, 11, 0),
    chartPoint(8.1f, 11, 15),
    chartPoint(7.2f, 11, 30),
    chartPoint(5.8f, 11, 45),
    chartPoint(6.1f, 12, 0),
    chartPoint(7.0f, 12, 15),
    chartPoint(6.8f, 12, 20),
)

private val demoTicks = listOf(
    tick(8, 0),
    tick(9, 0),
    tick(10, 0),
    tick(11, 0),
    tick(12, 20),
)

private val reading = HomeHeaderContent.Reading(
    value = "6.8",
    unit = "mmol/L",
    range = HomeGlucoseRange.InRange,
)

private val deviceConnected = HomeDeviceUi(DeviceState.Connected, DEVICE_ID)
private val deviceDisconnected = HomeDeviceUi(DeviceState.Disconnected, DEVICE_ID)
private val deviceUnpaired = HomeDeviceUi(DeviceState.Unpaired, "尚未连接设备")

private fun emptyStatistics() = HomeStatisticsUi(
    highest = null,
    lowest = null,
    average = null,
    unit = "mmol/L",
    inRangePercent = null,
    highPercent = null,
    lowPercent = null,
    inRangeDurationText = "—",
    totalDurationText = "—",
)

private val demoStatistics = HomeStatisticsUi(
    highest = 10.4,
    lowest = 4.7,
    average = 7.3,
    unit = "mmol/L",
    inRangePercent = 91.234f,
    highPercent = 3.7179f,
    lowPercent = 5.0481f,
    inRangeDurationText = "3h57m",
    totalDurationText = "4h20m",
)

private fun trendEmpty(patchLabel: String): HomeTrendUi = HomeTrendUi(
    points = emptyList(),
    dateLabel = TODAY,
    patchLabel = patchLabel,
    dateEnabled = false,
    patchEnabled = false,
)

private fun trendData(selected: GlucoseChartPoint? = null): HomeTrendUi = HomeTrendUi(
    points = demoPoints,
    dateLabel = TODAY,
    patchLabel = PATCH_1,
    selected = selected,
    axisTicks = demoTicks,
)

private val patchUnbound = HomePatchUi(
    state = PatchProgressState.Unknown,
    statusText = "未绑定贴片",
    usedFraction = null,
    usedText = "已使用 —",
    remainingText = "剩余时间 —",
)

private fun patchBound(statusText: String, fraction: Float? = null) = HomePatchUi(
    state = PatchProgressState.Unknown,
    statusText = statusText,
    usedFraction = fraction,
    usedText = "已使用 —",
    remainingText = "剩余时间 —",
)

private val patchActive = HomePatchUi(
    state = PatchProgressState.Active,
    statusText = "贴片1 · 使用中",
    usedFraction = 0.56f,
    usedText = "已使用56%",
    remainingText = "剩余5h17m",
)

private fun action(
    label: String,
    kind: HomeActionKind,
    emphasis: ActionButtonEmphasis = ActionButtonEmphasis.Secondary,
    state: ActionButtonState = ActionButtonState.Default,
) = HomeActionUi(label, emphasis, state, kind)

private fun state(
    header: HomeHeaderContent,
    action: HomeActionUi,
    timeText: String,
    trend: HomeTrendUi,
    statistics: HomeStatisticsUi,
    patch: HomePatchUi,
    device: HomeDeviceUi,
    banners: List<HomeBannerUi> = emptyList(),
    dialog: HomeDialogUi? = null,
    overlay: HomeOverlayUi? = null,
) = HomeUiState(
    header = header,
    action = action,
    timeText = timeText,
    trend = trend,
    statistics = statistics,
    patch = patch,
    device = device,
    banners = banners,
    dialog = dialog,
    overlay = overlay,
)

private val stageUnconnected = HomeHeaderContent.Stage(
    title = "连接设备",
    description = "连接设备后，扫描贴片二维码",
)
private val stageConnected = HomeHeaderContent.Stage(
    title = "设备已连接",
    description = "扫描贴片二维码，完成检测准备",
)
private val stageReady = HomeHeaderContent.Stage(
    title = "准备就绪",
    description = "点击开始检测，启动设备监测",
)
private val stageStarted = HomeHeaderContent.Stage(
    title = "检测已开始",
    description = "点击更新数据，查看监测节点",
)

private val unconnectedState = state(
    header = stageUnconnected,
    action = action("连接设备", HomeActionKind.Connect, ActionButtonEmphasis.Primary),
    timeText = NOT_CONNECTED,
    trend = trendEmpty("未绑定"),
    statistics = emptyStatistics(),
    patch = patchUnbound,
    device = deviceUnpaired,
)

private val connectedNoPatchState = state(
    header = stageConnected,
    action = action("扫描贴片二维码", HomeActionKind.ScanPatch, ActionButtonEmphasis.Primary),
    timeText = NOT_STARTED,
    trend = trendEmpty("未绑定"),
    statistics = emptyStatistics(),
    patch = patchUnbound,
    device = deviceConnected,
)

private val readyState = state(
    header = stageReady,
    action = action("开始检测", HomeActionKind.SyncTime, ActionButtonEmphasis.Primary),
    timeText = NOT_STARTED,
    trend = trendEmpty("贴片1"),
    statistics = emptyStatistics(),
    patch = patchBound("贴片1 · 待开始"),
    device = deviceConnected,
)

private val startedState = state(
    header = stageStarted,
    action = action("更新数据", HomeActionKind.Update),
    timeText = NO_READING,
    trend = trendEmpty("贴片1"),
    statistics = emptyStatistics(),
    patch = patchBound("贴片1 · 使用中"),
    device = deviceConnected,
)

private val readingState = state(
    header = reading,
    action = action("更新数据", HomeActionKind.Update),
    timeText = READ_TIME,
    trend = trendData(),
    statistics = demoStatistics,
    patch = patchActive,
    device = deviceConnected,
)

object HomeFixtures {
    val H01: HomeUiState = unconnectedState

    val H02: HomeUiState = connectedNoPatchState

    val H03: HomeUiState = readyState

    val H04: HomeUiState = startedState

    val H05: HomeUiState = readingState

    val H06: HomeUiState = readyState.copy(
        header = HomeHeaderContent.Stage(
            title = "正在开始检测",
            description = "正在向设备发送指令，请稍候",
        ),
        action = action(
            "开始中…",
            HomeActionKind.SyncTime,
            ActionButtonEmphasis.Primary,
            ActionButtonState.Loading,
        ),
    )

    val H07: HomeUiState = startedState.copy(
        header = HomeHeaderContent.Stage(
            title = "正在获取数据",
            description = "正在读取设备中的监测节点",
        ),
        action = action(
            "更新中…",
            HomeActionKind.Update,
            state = ActionButtonState.Loading,
        ),
    )

    val H08: HomeUiState = readingState.copy(
        action = action(
            "更新中…",
            HomeActionKind.Update,
            state = ActionButtonState.Loading,
        ),
    )

    val H09: HomeUiState = readingState.copy(
        action = action("重新连接", HomeActionKind.Reconnect),
        device = deviceDisconnected,
        banners = listOf(HomeBannerUi.Connection("连接已中断 · 当前显示上次读数")),
    )

    val H10: HomeUiState = readingState.copy(
        action = action("扫描新贴片", HomeActionKind.ScanNewPatch),
        patch = HomePatchUi(
            state = PatchProgressState.Expired,
            statusText = "贴片1 · 已到期",
            usedFraction = 1f,
            usedText = "已使用100%",
            remainingText = "剩余0h",
        ),
        banners = listOf(HomeBannerUi.Patch(PatchBannerState.Expired, "贴片已到期 · 请扫描新贴片")),
    )

    val H11: HomeUiState = readingState.copy(
        trend = trendData(selected = demoPoints[8]),
    )

    val H12: HomeUiState = readyState.copy(
        dialog = HomeDialogUi(
            title = "开始检测失败",
            body = "检测尚未开始。\n请检查设备连接后重试。",
            primaryLabel = "重新开始",
            secondaryLabel = "暂不开始",
        ),
    )

    val H13: HomeUiState = startedState.copy(
        dialog = HomeDialogUi(
            title = "获取数据失败",
            body = "暂未获取到监测数据。\n请检查连接后重试。",
            primaryLabel = "重新获取",
            secondaryLabel = "稍后再试",
        ),
    )

    val H14: HomeUiState = readingState.copy(
        dialog = HomeDialogUi(
            title = "更新失败",
            body = "已保留原读数及监测时间。\n请检查连接后重试。",
            primaryLabel = "重新更新",
            secondaryLabel = "保留当前读数",
        ),
    )

    val H15: HomeUiState = readingState.copy(
        dialog = HomeDialogUi(
            title = "暂无新数据",
            body = "当前没有新的监测节点。\n已保留原读数及监测时间。",
            primaryLabel = "知道了",
        ),
    )

    val H16: HomeUiState = startedState.copy(
        dialog = HomeDialogUi(
            title = "暂无可获取数据",
            body = "设备尚无可用监测节点。\n请稍后手动更新。",
            primaryLabel = "知道了",
        ),
    )

    val H17: HomeUiState = readingState.copy(
        patch = HomePatchUi(
            state = PatchProgressState.NearExpiry,
            statusText = "贴片1 · 使用中",
            usedFraction = 0.8f,
            usedText = "已使用80%",
            remainingText = "剩余2h24m",
        ),
        banners = listOf(
            HomeBannerUi.Patch(
                PatchBannerState.NearExpiry,
                "贴片即将到期 · 剩余2小时24分",
            ),
        ),
    )

    val H18: HomeUiState = readingState.copy(
        banners = listOf(
            HomeBannerUi.Permission(
                "未开启通知权限，无法及时收到通知",
                "去开启",
            ),
        ),
    )

    val H19: HomeUiState = H09.copy(
        banners = listOf(
            HomeBannerUi.Permission(
                "蓝牙未开启，无法连接设备",
                "去开启",
            ),
        ),
    )

    val H20: HomeUiState = unconnectedState.copy(
        header = HomeHeaderContent.Stage(
            title = "连接设备",
            description = "请开启蓝牙权限后连接设备",
        ),
        banners = listOf(
            HomeBannerUi.Permission(
                "未开启蓝牙权限，无法连接设备",
                "去开启",
            ),
        ),
    )

    val H21: HomeUiState = connectedNoPatchState.copy(
        header = HomeHeaderContent.Stage(
            title = "设备已连接",
            description = "请开启相机权限后扫描贴片",
        ),
        banners = listOf(
            HomeBannerUi.Permission(
                "未开启相机权限，无法扫描贴片",
                "去开启",
            ),
        ),
    )

    val H22: HomeUiState = readingState.copy(
        overlay = HomeOverlayUi.DateDropdown(
            items = listOf(
                DropdownItem("today", "11-6 (今天)"),
                DropdownItem("yesterday", "11-5 (昨天)"),
                DropdownItem("wed", "11-4 (周三)"),
                DropdownItem("tue", "11-3 (周二)"),
            ),
            selectedId = "today",
        ),
    )

    val H23: HomeUiState = readingState.copy(
        overlay = HomeOverlayUi.PatchDropdown(
            items = listOf(
                DropdownItem("p1", PATCH_1),
                DropdownItem("p2", "贴片2（17:00–24:00）"),
            ),
            selectedId = "p1",
        ),
    )

    val H24: HomeUiState = readingState.copy(
        trend = HomeTrendUi(
            points = emptyList(),
            dateLabel = "11-5 (昨天)",
            patchLabel = PATCH_1,
            emptyTitle = "该日期暂无记录",
            emptyDescription = "请选择其他日期或贴片",
        ),
    )

    fun byCode(code: String): HomeUiState = when (code.uppercase()) {
        "H01" -> H01
        "H02" -> H02
        "H03" -> H03
        "H04" -> H04
        "H05" -> H05
        "H06" -> H06
        "H07" -> H07
        "H08" -> H08
        "H09" -> H09
        "H10" -> H10
        "H11" -> H11
        "H12" -> H12
        "H13" -> H13
        "H14" -> H14
        "H15" -> H15
        "H16" -> H16
        "H17" -> H17
        "H18" -> H18
        "H19" -> H19
        "H20" -> H20
        "H21" -> H21
        "H22" -> H22
        "H23" -> H23
        "H24" -> H24
        else -> H05
    }
}
