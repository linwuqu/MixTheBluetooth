package com.biosensor.migratedev.ui.design.home.item.analysis

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.ui.design.home.model.GlucoseAxisTick
import com.biosensor.migratedev.ui.design.home.model.GlucoseChartPoint
import com.biosensor.migratedev.ui.design.token.AppBrushes
import com.biosensor.migratedev.ui.design.token.AppColors
import com.biosensor.migratedev.ui.design.token.AppDimens
import com.biosensor.migratedev.ui.design.token.AppTypography
import java.util.Locale

private val PlotWidth = 274.dp
private val PlotHeight = 168.dp
private val ChartHeight = 198.dp
private val ChartWidth = 300.dp
private const val MaxValue = 15f
private val AxisLabelWidth = 44.dp

@Composable
fun GlucoseChart(
    points: List<GlucoseChartPoint>,
    modifier: Modifier = Modifier,
    selected: GlucoseChartPoint? = null,
    unit: String = "mmol/L",
    axisTicks: List<GlucoseAxisTick> = emptyList(),
) {
    if (points.isEmpty()) {
        GlucoseChartEmpty(modifier)
        return
    }

    val startMinutes = points.first().timeMinutes ?: 0
    val endMinutes = points.last().timeMinutes ?: 0
    val timeBased = points.size > 1 &&
        points.all { it.timeMinutes != null } &&
        endMinutes > startMinutes

    fun fractionAt(index: Int): Float = when {
        points.size == 1 -> 0.5f
        timeBased -> (points[index].timeMinutes!! - startMinutes).toFloat() / (endMinutes - startMinutes)
        else -> index / points.lastIndex.toFloat()
    }

    val selectedIndex = selected?.let(points::indexOf)?.takeIf { it >= 0 }
    val tooltipWidth = 142.dp
    val tooltipOffset = if (selectedIndex == null) {
        0.dp
    } else {
        val pointX = PlotWidth * fractionAt(selectedIndex)
        (pointX - tooltipWidth / 2f).coerceIn(0.dp, PlotWidth - tooltipWidth)
    }

    val axisLabels: List<Pair<String, Float>> = if (axisTicks.isNotEmpty()) {
        axisTicks.mapIndexed { index, tick ->
            val fraction = when {
                timeBased -> (tick.timeMinutes - startMinutes).toFloat() / (endMinutes - startMinutes)
                axisTicks.size == 1 -> 0.5f
                else -> index / axisTicks.lastIndex.toFloat()
            }
            tick.label to fraction.coerceIn(0f, 1f)
        }
    } else {
        points.mapIndexed { index, point -> point.label to fractionAt(index) }
    }

    Box(modifier.width(ChartWidth).height(ChartHeight)) {
        Canvas(Modifier.width(PlotWidth).height(PlotHeight)) {
            val plotWidth = size.width
            val plotHeight = size.height
            fun xAt(index: Int): Float = plotWidth * fractionAt(index)
            fun yAt(value: Float): Float =
                plotHeight - value.coerceIn(0f, MaxValue) / MaxValue * plotHeight

            val centers = points.indices.map { index ->
                Offset(xAt(index), yAt(points[index].value))
            }
            val linePath = smoothPath(centers)

            val areaTop = points.maxOf { it.value }.coerceIn(0f, MaxValue).let(::yAt)
            val areaPath = Path().apply {
                addPath(linePath)
                lineTo(centers.last().x, plotHeight)
                lineTo(centers.first().x, plotHeight)
                close()
            }
            drawPath(areaPath, brush = AppBrushes.chartAreaGradient(areaTop, plotHeight))

            val gridWidth = 0.6.dp.toPx()
            val boundaryWidth = 1.dp.toPx()
            drawLine(AppColors.chartGrid, Offset(0f, 0f), Offset(plotWidth, 0f), gridWidth)
            drawLine(
                AppColors.chartBoundaryHigh,
                Offset(0f, yAt(10f)),
                Offset(plotWidth, yAt(10f)),
                boundaryWidth,
            )
            drawLine(
                AppColors.chartBoundaryLow,
                Offset(0f, yAt(5f)),
                Offset(plotWidth, yAt(5f)),
                boundaryWidth,
            )
            drawLine(
                AppColors.chartGrid,
                Offset(0f, plotHeight),
                Offset(plotWidth, plotHeight),
                gridWidth,
            )

            val lineStyle = Stroke(
                width = 1.8.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            )
            drawPath(linePath, color = AppColors.brand, style = lineStyle)
            clipRect(0f, 0f, plotWidth, yAt(10f)) {
                drawPath(linePath, color = AppColors.high, style = lineStyle)
            }
            clipRect(0f, yAt(5f), plotWidth, plotHeight) {
                drawPath(linePath, color = AppColors.low, style = lineStyle)
            }

            if (selectedIndex != null) {
                val x = centers[selectedIndex].x
                drawLine(
                    color = AppColors.chartSelectionLine,
                    start = Offset(x, 0f),
                    end = Offset(x, plotHeight),
                    strokeWidth = 0.8.dp.toPx(),
                )
            }

            val latestCenter = centers.last()
            drawCircle(AppColors.brand, radius = 3.dp.toPx(), center = latestCenter)
            drawCircle(
                color = AppColors.white,
                radius = 3.dp.toPx(),
                center = latestCenter,
                style = Stroke(width = 1.5.dp.toPx()),
            )

            if (selectedIndex != null) {
                val selectedCenter = centers[selectedIndex]
                drawCircle(AppColors.low, radius = 3.dp.toPx(), center = selectedCenter)
                drawCircle(
                    color = AppColors.white,
                    radius = 3.dp.toPx(),
                    center = selectedCenter,
                    style = Stroke(width = 1.5.dp.toPx()),
                )
            }
        }

        ChartAxisLabels(axisLabels)

        if (selectedIndex != null) {
            val current = points[selectedIndex]
            Box(
                modifier = Modifier
                    .offset(x = tooltipOffset, y = 8.dp)
                    .width(tooltipWidth)
                    .height(36.dp)
                    .clip(RoundedCornerShape(AppDimens.radius10))
                    .background(AppColors.white)
                    .border(
                        width = 1.dp,
                        color = AppColors.chartGrid,
                        shape = RoundedCornerShape(AppDimens.radius10),
                    )
                    .padding(horizontal = AppDimens.space8),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = "${current.label} · ${formatChartValue(current.value)} $unit",
                    style = AppTypography.caption,
                    color = AppColors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Catmull-Rom through every point, handles one sixth of the neighbouring span. */
private fun smoothPath(centers: List<Offset>): Path {
    val path = Path()
    if (centers.isEmpty()) return path
    path.moveTo(centers.first().x, centers.first().y)
    for (index in 0 until centers.lastIndex) {
        val current = centers[index]
        val next = centers[index + 1]
        val previous = if (index > 0) centers[index - 1] else current * 2f - next
        val following = if (index + 2 <= centers.lastIndex) {
            centers[index + 2]
        } else {
            next * 2f - current
        }
        val control1 = current + (next - previous) / 6f
        val control2 = next - (following - current) / 6f
        path.cubicTo(control1.x, control1.y, control2.x, control2.y, next.x, next.y)
    }
    return path
}

@Composable
private fun ChartAxisLabels(labels: List<Pair<String, Float>>) {
    listOf("15", "10", "5", "0").forEachIndexed { index, label ->
        Text(
            text = label,
            modifier = Modifier
                .offset(x = 280.dp, y = (index * 56 - 9).dp)
                .width(20.dp),
            style = AppTypography.caption,
            color = AppColors.textPrimary.copy(alpha = AppDimens.secondaryTextAlpha),
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
    labels.forEachIndexed { index, (label, fraction) ->
        Text(
            text = label,
            modifier = Modifier
                .offset(
                    x = (PlotWidth * fraction - AxisLabelWidth / 2f)
                        .coerceIn(0.dp, PlotWidth - AxisLabelWidth),
                    y = 180.dp,
                )
                .width(AxisLabelWidth),
            style = AppTypography.caption,
            color = AppColors.textPrimary.copy(alpha = AppDimens.secondaryTextAlpha),
            textAlign = when {
                labels.size == 1 -> TextAlign.Center
                index == 0 -> TextAlign.Start
                index == labels.lastIndex -> TextAlign.End
                else -> TextAlign.Center
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun GlucoseChartEmpty(
    modifier: Modifier = Modifier,
    title: String = "暂无监测数据",
    description: String = "开始检测并手动更新后查看",
) {
    Box(modifier.height(PlotHeight)) {
        Canvas(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = 38.dp)
                .size(60.dp, 46.dp),
        ) {
            fun px(value: Int) = value.dp.toPx()
            val glyph = Path().apply {
                moveTo(px(6), px(6))
                lineTo(px(6), px(40))
                lineTo(px(54), px(40))
                moveTo(px(14), px(30))
                lineTo(px(24), px(23))
                lineTo(px(34), px(27))
                lineTo(px(46), px(13))
            }
            drawPath(
                path = glyph,
                color = AppColors.chartEmpty,
                style = Stroke(
                    width = 1.5.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }
        Text(
            text = title,
            modifier = Modifier
                .offset(y = 92.dp)
                .fillMaxWidth(),
            style = AppTypography.bodyStrong,
            color = AppColors.textPrimary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = description,
            modifier = Modifier
                .offset(y = 120.dp)
                .fillMaxWidth(),
            style = AppTypography.caption,
            color = AppColors.textPrimary.copy(alpha = AppDimens.secondaryTextAlpha),
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun formatChartValue(value: Float): String =
    String.format(Locale.US, "%.1f", value)

private val previewPoints = listOf(
    GlucoseChartPoint(7.2f, "08:00"),
    GlucoseChartPoint(10.4f, "09:00"),
    GlucoseChartPoint(4.7f, "10:00"),
    GlucoseChartPoint(7.4f, "11:00"),
    GlucoseChartPoint(6.8f, "12:20"),
)

@Preview(showBackground = true, backgroundColor = 0xFFFFFFFF, widthDp = 340, heightDp = 230)
@Composable
private fun GlucoseChartPreview() {
    GlucoseChart(
        points = previewPoints,
        modifier = Modifier.padding(16.dp),
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFFFFFFF, widthDp = 340, heightDp = 230)
@Composable
private fun GlucoseChartSelectedPreview() {
    GlucoseChart(
        points = previewPoints,
        selected = previewPoints[2],
        modifier = Modifier.padding(16.dp),
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFFFFFFF, widthDp = 340, heightDp = 200)
@Composable
private fun GlucoseChartEmptyPreview() {
    GlucoseChartEmpty(
        modifier = Modifier
            .padding(16.dp)
            .width(296.dp),
    )
}
