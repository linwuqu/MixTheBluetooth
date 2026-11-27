package com.biosensor.migratedev.ui.design.home.item.top

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.biosensor.migratedev.ui.design.component.item.button.ActionButton
import com.biosensor.migratedev.ui.design.component.item.button.ActionButtonEmphasis
import com.biosensor.migratedev.ui.design.component.item.button.ActionButtonState
import com.biosensor.migratedev.ui.design.home.model.HomeGlucoseRange
import com.biosensor.migratedev.ui.design.home.model.HomeHeaderContent
import com.biosensor.migratedev.ui.design.icon.AppIcons
import com.biosensor.migratedev.ui.design.token.AppColors
import com.biosensor.migratedev.ui.design.token.AppDimens
import com.biosensor.migratedev.ui.design.token.AppTypography

@Composable
fun HomeHeader(
    content: HomeHeaderContent,
    timeText: String,
    actionLabel: String,
    onActionClick: () -> Unit,
    modifier: Modifier = Modifier,
    actionEmphasis: ActionButtonEmphasis = ActionButtonEmphasis.Primary,
    actionState: ActionButtonState = ActionButtonState.Default,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(164.dp),
    ) {
        when (content) {
            is HomeHeaderContent.Stage -> HomeStageText(
                title = content.title,
                description = content.description,
                modifier = Modifier.offset(x = AppDimens.space32, y = 22.dp),
            )

            is HomeHeaderContent.Reading -> HomeReadout(
                value = content.value,
                unit = content.unit,
                range = content.range,
                modifier = Modifier.offset(x = AppDimens.space32),
            )
        }
        HomeTimeRow(
            text = timeText,
            modifier = Modifier.offset(x = AppDimens.space32, y = 130.dp),
        )
        ActionButton(
            label = actionLabel,
            onClick = onActionClick,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(y = 120.dp)
                .padding(end = 28.dp),
            emphasis = actionEmphasis,
            state = actionState,
        )
    }
}

@Composable
fun HomeReadout(
    value: String,
    unit: String,
    range: HomeGlucoseRange,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .width(296.dp)
            .height(108.dp),
        horizontalArrangement = Arrangement.spacedBy(AppDimens.space7),
    ) {
        Text(
            text = value,
            style = readoutStyle(value),
            color = AppColors.white,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
        )
        Column(
            modifier = Modifier
                .width(46.dp)
                .padding(top = 40.dp),
            verticalArrangement = Arrangement.spacedBy(AppDimens.space8),
        ) {
            Icon(
                imageVector = range.arrowIcon(),
                contentDescription = null,
                modifier = Modifier.size(AppDimens.icon24),
                tint = AppColors.white,
            )
            Text(
                text = unit,
                style = AppTypography.caption,
                color = AppColors.white,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun HomeStageText(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.width(296.dp),
        verticalArrangement = Arrangement.spacedBy(AppDimens.space8),
    ) {
        Text(
            text = title,
            style = AppTypography.headingLarge,
            color = AppColors.white,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = description,
            style = AppTypography.caption,
            color = AppColors.white,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun HomeTimeRow(
    text: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .width(152.dp)
            .height(24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppDimens.space8),
    ) {
        Icon(
            imageVector = AppIcons.Clock,
            contentDescription = null,
            modifier = Modifier.size(AppDimens.icon24),
            tint = AppColors.white,
        )
        Text(
            text = text,
            style = AppTypography.caption,
            color = AppColors.white,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun readoutStyle(value: String): TextStyle {
    val size = when {
        value.length <= 3 -> 80.sp
        value.length == 4 -> 72.sp
        else -> 64.sp
    }
    return AppTypography.numericGlucose.copy(fontSize = size, lineHeight = 108.sp)
}

private fun HomeGlucoseRange.arrowIcon() = when (this) {
    HomeGlucoseRange.InRange -> AppIcons.GlucoseArrowInRange
    HomeGlucoseRange.High -> AppIcons.GlucoseArrowHigh
    HomeGlucoseRange.Low -> AppIcons.GlucoseArrowLow
}

@Preview(showBackground = true, widthDp = 360, heightDp = 280)
@Composable
private fun HomeHeaderReadingPreview() {
    HomeBackground(HomeGlucoseRange.InRange, Modifier.fillMaxWidth().height(280.dp)) {
        HomeHeader(
            content = HomeHeaderContent.Reading("6.8", "mmol/L", HomeGlucoseRange.InRange),
            timeText = "监测时间 · 今天 12:20",
            actionLabel = "更新",
            onActionClick = {},
            modifier = Modifier.padding(top = 96.dp),
            actionEmphasis = ActionButtonEmphasis.Secondary,
        )
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 280)
@Composable
private fun HomeHeaderStagePreview() {
    HomeBackground(HomeGlucoseRange.InRange, Modifier.fillMaxWidth().height(280.dp)) {
        HomeHeader(
            content = HomeHeaderContent.Stage(
                title = "准备就绪",
                description = "点击开始检测，启动设备监测",
            ),
            timeText = "监测时间 · 今天 12:20",
            actionLabel = "开始检测",
            onActionClick = {},
            modifier = Modifier.padding(top = 96.dp),
        )
    }
}
