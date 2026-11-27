package com.biosensor.migratedev.ui.design.home.model
enum class HomeGlucoseRange {
    InRange,
    High,
    Low,
}

sealed interface HomeHeaderContent {
    data class Stage(val title: String, val description: String) : HomeHeaderContent
    data class Reading(
        val value: String,
        val unit: String,
        val range: HomeGlucoseRange,
    ) : HomeHeaderContent
}

data class GlucoseChartPoint(
    val value: Float,
    val label: String,
    val timeMinutes: Int? = null,
)

data class GlucoseAxisTick(
    val label: String,
    val timeMinutes: Int,
)

data class HomeTrendUi(
    val points: List<GlucoseChartPoint>,
    val dateLabel: String,
    val patchLabel: String,
    val selected: GlucoseChartPoint? = null,
    val axisTicks: List<GlucoseAxisTick> = emptyList(),
    val dateEnabled: Boolean = true,
    val patchEnabled: Boolean = true,
    val emptyTitle: String = "暂无监测数据",
    val emptyDescription: String = "开始检测并手动更新后查看",
)

data class HomeStatisticsUi(
    val highest: Double?,
    val lowest: Double?,
    val average: Double?,
    val unit: String,
    val inRangePercent: Float?,
    val highPercent: Float?,
    val lowPercent: Float?,
    val inRangeDurationText: String,
    val totalDurationText: String,
)

enum class PatchProgressState {
    Active,
    Unknown,
    NearExpiry,
    Expired,
}

data class HomePatchUi(
    val state: PatchProgressState,
    val statusText: String,
    val usedFraction: Float?,
    val usedText: String,
    val remainingText: String,
)

enum class DeviceState {
    Connected,
    Disconnected,
    Unpaired,
}

data class HomeDeviceUi(
    val state: DeviceState,
    val deviceId: String,
    val signalText: String = "信号 --",
    val batteryText: String = "电量 --",
)
