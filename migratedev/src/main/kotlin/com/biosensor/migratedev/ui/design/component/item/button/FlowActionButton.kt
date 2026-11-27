package com.biosensor.migratedev.ui.design.component.item.button

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.ui.design.token.AppBrushes
import com.biosensor.migratedev.ui.design.token.AppColors
import com.biosensor.migratedev.ui.design.token.AppDimens
import com.biosensor.migratedev.ui.design.token.AppTypography

enum class FlowActionButtonState {
    Default,
    Connecting,
}

@Composable
fun FlowActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    state: FlowActionButtonState = FlowActionButtonState.Default,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(AppDimens.touchHeight)
            .clip(RoundedCornerShape(AppDimens.radius20))
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = state == FlowActionButtonState.Default,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(AppDimens.actionVisualHeight)
                .padding(horizontal = AppDimens.space4)
                .clip(RoundedCornerShape(AppDimens.radius20))
                .background(
                    when (state) {
                        FlowActionButtonState.Default -> AppBrushes.primaryAction
                        FlowActionButtonState.Connecting -> SolidColor(AppColors.connecting)
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = AppTypography.action,
                color = AppColors.white,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFCBF1F2, widthDp = 360)
@Composable
private fun FlowActionButtonPreview() {
    Row(
        modifier = Modifier.padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(modifier = Modifier.weight(1f)) {
            FlowActionButton("连接中…", {}, state = FlowActionButtonState.Connecting)
        }
        Box(modifier = Modifier.weight(1f)) {
            FlowActionButton("开始测量", {})
        }
    }
}
