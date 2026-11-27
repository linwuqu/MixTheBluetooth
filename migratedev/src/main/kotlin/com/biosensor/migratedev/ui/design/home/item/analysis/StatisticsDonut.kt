package com.biosensor.migratedev.ui.design.home.item.analysis

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.ui.design.token.AppColors
import com.biosensor.migratedev.ui.design.token.AppDimens
import com.biosensor.migratedev.ui.design.token.AppTypography

@Composable
fun StatisticsDonut(
    inRangePercent: Float?,
    highPercent: Float?,
    lowPercent: Float?,
    label: String,
    valueText: String,
    modifier: Modifier = Modifier,
) {
    Box(modifier.size(AppDimens.donutSize)) {
        Canvas(Modifier.fillMaxSize()) {
            val strokeWidth = 14.dp.toPx()
            val diameter = size.minDimension - strokeWidth
            val topLeft = Offset(
                x = (size.width - diameter) / 2f,
                y = (size.height - diameter) / 2f,
            )
            val ringSize = Size(diameter, diameter)
            val hasData = inRangePercent != null || highPercent != null || lowPercent != null
            if (!hasData) {
                drawArc(
                    color = AppColors.statisticsEmpty,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = ringSize,
                    style = Stroke(width = strokeWidth),
                )
            } else {
                var angle = -90f
                fun segment(percent: Float?, color: Color) {
                    val safe = (percent ?: 0f).coerceAtLeast(0f)
                    val sweep = safe * 3.6f
                    if (sweep > 0f) {
                        drawArc(
                            color = color,
                            startAngle = angle + 1f,
                            sweepAngle = (sweep - 2f).coerceAtLeast(0.5f),
                            useCenter = false,
                            topLeft = topLeft,
                            size = ringSize,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt),
                        )
                    }
                    angle += sweep
                }
                segment(inRangePercent, AppColors.brand)
                segment(highPercent, AppColors.high)
                segment(lowPercent, AppColors.low)
            }
        }
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                modifier = Modifier.width(112.dp),
                style = AppTypography.caption,
                color = AppColors.textPrimary.copy(alpha = AppDimens.secondaryTextAlpha),
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
            Text(
                text = valueText,
                modifier = Modifier.width(112.dp),
                style = AppTypography.numericStatistic,
                color = AppColors.textGlucose,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFFFFFF)
@Composable
private fun StatisticsDonutPreview() {
    StatisticsDonut(
        inRangePercent = 91.234f,
        highPercent = 3.7179f,
        lowPercent = 5.0481f,
        label = "达标占比",
        valueText = "91.2%",
        modifier = Modifier.size(128.dp),
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFFFFFFF)
@Composable
private fun StatisticsDonutEmptyPreview() {
    StatisticsDonut(
        inRangePercent = null,
        highPercent = null,
        lowPercent = null,
        label = "暂无统计",
        valueText = "—",
        modifier = Modifier.size(128.dp),
    )
}
