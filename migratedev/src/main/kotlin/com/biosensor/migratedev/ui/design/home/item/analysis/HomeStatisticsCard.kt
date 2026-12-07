package com.biosensor.migratedev.ui.design.home.item.analysis

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.ui.design.home.model.HomeStatisticsUi
import com.biosensor.migratedev.ui.design.token.AppBrushes
import com.biosensor.migratedev.ui.design.token.AppColors
import com.biosensor.migratedev.ui.design.token.AppDimens
import com.biosensor.migratedev.ui.design.token.AppTypography
import java.util.Locale

@Composable
fun HomeStatisticsCard(
    statistics: HomeStatisticsUi,
    modifier: Modifier = Modifier,
    showSurface: Boolean = true,
) {
    val hasData = statistics.inRangePercent != null ||
        statistics.highPercent != null ||
        statistics.lowPercent != null
    val surfaceModifier = if (showSurface) {
        Modifier
            .clip(AppBrushes.cardShape)
            .background(AppColors.white)
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .width(AppDimens.cardWidth)
            .height(AppDimens.statisticsHeight)
            .then(surfaceModifier),
    ) {
        Text(
            text = "当前贴片统计",
            modifier = Modifier
                .offset(x = AppDimens.space16, y = AppDimens.space16)
                .width(296.dp),
            style = AppTypography.bodyStrong,
            color = AppColors.textPrimary,
            maxLines = 1,
        )
        StatisticsDonut(
            inRangePercent = statistics.inRangePercent,
            highPercent = statistics.highPercent,
            lowPercent = statistics.lowPercent,
            label = if (hasData) "达标占比" else "暂无统计",
            valueText = formatPercent(statistics.inRangePercent, 1) ?: "—",
            modifier = Modifier.offset(x = AppDimens.space16, y = 56.dp),
        )
        HomeMetric(
            label = "最高血糖",
            value = statistics.highest,
            unit = statistics.unit,
            modifier = Modifier.offset(x = 176.dp, y = 92.dp),
        )
        HomeMetric(
            label = "最低血糖",
            value = statistics.lowest,
            unit = statistics.unit,
            modifier = Modifier.offset(x = 176.dp, y = 140.dp),
        )
        HomeMetric(
            label = "平均血糖",
            value = statistics.average,
            unit = statistics.unit,
            modifier = Modifier.offset(x = 176.dp, y = 188.dp),
        )
        Text(
            text = buildString {
                append("达标时长 ")
                append(if (hasData) statistics.inRangeDurationText else "—")
                append('\n')
                append("统计时长 ")
                append(if (hasData) statistics.totalDurationText else "—")
            },
            modifier = Modifier
                .offset(x = AppDimens.space16, y = 192.dp)
                .width(160.dp),
            style = AppTypography.caption,
            color = AppColors.textPrimary.copy(alpha = AppDimens.secondaryTextAlpha),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        StatisticsLegend(
            dotX = 16.dp,
            labelX = 28.dp,
            color = AppColors.brand,
            text = legendText("达标", statistics.inRangePercent),
        )
        StatisticsLegend(
            dotX = 115.dp,
            labelX = 127.dp,
            color = AppColors.high,
            text = legendText("偏高", statistics.highPercent),
        )
        StatisticsLegend(
            dotX = 214.dp,
            labelX = 226.dp,
            color = AppColors.low,
            text = legendText("偏低", statistics.lowPercent),
        )
    }
}

@Composable
private fun HomeMetric(
    label: String,
    value: Double?,
    unit: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .width(136.dp)
            .height(56.dp),
    ) {
        Text(
            text = label,
            modifier = Modifier.width(132.dp),
            style = AppTypography.caption,
            color = AppColors.textPrimary.copy(alpha = AppDimens.secondaryTextAlpha),
            maxLines = 1,
        )
        Row(
            modifier = Modifier
                .offset(y = 14.dp)
                .height(32.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = value?.let { String.format(Locale.US, "%.1f", it) } ?: "—",
                style = AppTypography.numericStatistic,
                color = AppColors.textGlucose,
                maxLines = 1,
            )
            if (value != null) {
                Text(
                    text = unit,
                    modifier = Modifier
                        .padding(start = 6.dp, bottom = 2.63.dp)
                        .width(43.dp),
                    style = AppTypography.caption,
                    color = AppColors.textPrimary.copy(alpha = AppDimens.secondaryTextAlpha),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun StatisticsLegend(
    dotX: androidx.compose.ui.unit.Dp,
    labelX: androidx.compose.ui.unit.Dp,
    color: Color,
    text: String,
) {
    Box(
        modifier = Modifier
            .offset(x = dotX, y = 244.dp)
            .size(6.dp)
            .clip(CircleShape)
            .background(color),
    )
    Text(
        text = text,
        modifier = Modifier
            .offset(x = labelX, y = 238.dp)
            .width(86.dp),
        style = AppTypography.caption,
        color = AppColors.textPrimary.copy(alpha = AppDimens.secondaryTextAlpha),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

private fun legendText(prefix: String, value: Float?): String {
    val percent = formatPercent(value, 2) ?: "—"
    return "$prefix $percent"
}

private fun formatPercent(value: Float?, decimals: Int): String? = value?.let {
    String.format(Locale.US, "%.${decimals}f%%", it)
}

private val previewStatistics = HomeStatisticsUi(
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

@Preview(showBackground = true, backgroundColor = 0xFFFFFFFF, widthDp = 360, heightDp = 320)
@Composable
private fun HomeStatisticsCardPreview() {
    HomeStatisticsCard(
        statistics = previewStatistics,
        modifier = Modifier.padding(16.dp),
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFFFFFFF, widthDp = 360, heightDp = 320)
@Composable
private fun HomeStatisticsCardEmptyPreview() {
    HomeStatisticsCard(
        statistics = previewStatistics.copy(
            highest = null,
            lowest = null,
            average = null,
            inRangePercent = null,
            highPercent = null,
            lowPercent = null,
        ),
        modifier = Modifier.padding(16.dp),
    )
}
