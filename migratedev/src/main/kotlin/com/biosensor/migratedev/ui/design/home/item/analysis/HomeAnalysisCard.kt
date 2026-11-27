package com.biosensor.migratedev.ui.design.home.item.analysis

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.ui.design.home.model.GlucoseChartPoint
import com.biosensor.migratedev.ui.design.home.model.HomeStatisticsUi
import com.biosensor.migratedev.ui.design.home.model.HomeTrendUi
import com.biosensor.migratedev.ui.design.token.AppBrushes
import com.biosensor.migratedev.ui.design.token.AppColors
import com.biosensor.migratedev.ui.design.token.AppDimens
import com.biosensor.migratedev.ui.design.token.AppShadows
import com.biosensor.migratedev.ui.design.token.appShadow

@Composable
fun HomeAnalysisCard(
    trend: HomeTrendUi,
    statistics: HomeStatisticsUi,
    onExpand: () -> Unit,
    onDateClick: () -> Unit,
    onPatchClick: () -> Unit,
    modifier: Modifier = Modifier,
    dateOpen: Boolean = false,
    patchOpen: Boolean = false,
) {
    Box(
        modifier = modifier
            .width(AppDimens.cardWidth)
            .height(596.dp)
            .appShadow(AppShadows.card, AppBrushes.cardShape)
            .clip(AppBrushes.cardShape)
            .background(AppColors.white),
    ) {
        HomeTrendCard(
            trend = trend,
            onExpand = onExpand,
            onDateClick = onDateClick,
            onPatchClick = onPatchClick,
            showSurface = false,
            dateOpen = dateOpen,
            patchOpen = patchOpen,
        )
        HomeStatisticsCard(
            statistics = statistics,
            modifier = Modifier.offset(y = 324.dp),
            showSurface = false,
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF4FBFB, widthDp = 360, heightDp = 628)
@Composable
private fun HomeAnalysisCardPreview() {
    HomeAnalysisCard(
        trend = HomeTrendUi(
            points = listOf(
                GlucoseChartPoint(7.2f, "08:00"),
                GlucoseChartPoint(10.4f, "09:00"),
                GlucoseChartPoint(4.7f, "10:00"),
                GlucoseChartPoint(7.4f, "11:00"),
                GlucoseChartPoint(6.8f, "12:20"),
            ),
            dateLabel = "11-6 (今天)",
            patchLabel = "贴片1（08:00–20:00）",
        ),
        statistics = HomeStatisticsUi(
            highest = 10.4,
            lowest = 4.7,
            average = 7.3,
            unit = "mmol/L",
            inRangePercent = 91.234f,
            highPercent = 3.7179f,
            lowPercent = 5.0481f,
            inRangeDurationText = "3h57m",
            totalDurationText = "4h20m",
        ),
        onExpand = {},
        onDateClick = {},
        onPatchClick = {},
        modifier = Modifier.padding(16.dp),
    )
}
