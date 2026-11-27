package com.biosensor.migratedev.ui.design.home.item.analysis

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.ui.design.component.item.button.IconActionButton
import com.biosensor.migratedev.ui.design.component.item.selection.Selector
import com.biosensor.migratedev.ui.design.component.item.selection.SelectorKind
import com.biosensor.migratedev.ui.design.home.model.GlucoseChartPoint
import com.biosensor.migratedev.ui.design.home.model.HomeTrendUi
import com.biosensor.migratedev.ui.design.icon.AppIcons
import com.biosensor.migratedev.ui.design.token.AppBrushes
import com.biosensor.migratedev.ui.design.token.AppColors
import com.biosensor.migratedev.ui.design.token.AppDimens
import com.biosensor.migratedev.ui.design.token.AppTypography

@Composable
fun HomeTrendCard(
    trend: HomeTrendUi,
    onExpand: () -> Unit,
    onDateClick: () -> Unit,
    onPatchClick: () -> Unit,
    modifier: Modifier = Modifier,
    showSurface: Boolean = true,
    dateOpen: Boolean = false,
    patchOpen: Boolean = false,
) {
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
            .height(324.dp)
            .then(surfaceModifier),
    ) {
        Text(
            text = "血糖趋势",
            modifier = Modifier
                .offset(x = AppDimens.space16, y = AppDimens.space16)
                .width(180.dp),
            style = AppTypography.headingCard,
            color = AppColors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (trend.points.isNotEmpty()) {
            IconActionButton(
                icon = AppIcons.Expand,
                contentDescription = "展开趋势",
                onClick = onExpand,
                modifier = Modifier.offset(x = 274.dp, y = 6.dp),
                tint = AppColors.iconExpand,
            )
        }
        Selector(
            kind = SelectorKind.Date,
            label = trend.dateLabel,
            open = dateOpen,
            onClick = onDateClick,
            modifier = Modifier.offset(x = AppDimens.space16, y = 56.dp),
            enabled = trend.dateEnabled,
        )
        Selector(
            kind = SelectorKind.Patch,
            label = trend.patchLabel,
            open = patchOpen,
            onClick = onPatchClick,
            modifier = Modifier.offset(x = 152.dp, y = 56.dp),
            enabled = trend.patchEnabled,
        )
        if (trend.points.isEmpty()) {
            GlucoseChartEmpty(
                modifier = Modifier
                    .offset(x = AppDimens.space16, y = 112.dp)
                    .width(296.dp),
                title = trend.emptyTitle,
                description = trend.emptyDescription,
            )
        } else {
            GlucoseChart(
                points = trend.points,
                modifier = Modifier.offset(x = AppDimens.space16, y = 112.dp),
                selected = trend.selected,
                axisTicks = trend.axisTicks,
            )
        }
    }
}

private val previewTrend = HomeTrendUi(
    points = listOf(
        GlucoseChartPoint(7.2f, "08:00"),
        GlucoseChartPoint(10.4f, "09:00"),
        GlucoseChartPoint(4.7f, "10:00"),
        GlucoseChartPoint(7.4f, "11:00"),
        GlucoseChartPoint(6.8f, "12:20"),
    ),
    dateLabel = "11-6 (今天)",
    patchLabel = "贴片1（08:00–20:00）",
)

@Preview(showBackground = true, backgroundColor = 0xFFF4FBFB, widthDp = 360, heightDp = 356)
@Composable
private fun HomeTrendCardPreview() {
    HomeTrendCard(
        trend = previewTrend,
        onExpand = {},
        onDateClick = {},
        onPatchClick = {},
        modifier = Modifier.padding(16.dp),
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFF4FBFB, widthDp = 360, heightDp = 356)
@Composable
private fun HomeTrendCardSelectedPreview() {
    HomeTrendCard(
        trend = previewTrend.copy(selected = previewTrend.points[2]),
        onExpand = {},
        onDateClick = {},
        onPatchClick = {},
        modifier = Modifier.padding(16.dp),
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFF4FBFB, widthDp = 360, heightDp = 356)
@Composable
private fun HomeTrendCardEmptyPreview() {
    HomeTrendCard(
        trend = previewTrend.copy(
            points = emptyList(),
            dateEnabled = false,
            patchEnabled = false,
        ),
        onExpand = {},
        onDateClick = {},
        onPatchClick = {},
        modifier = Modifier.padding(16.dp),
    )
}
