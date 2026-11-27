package com.biosensor.migratedev.ui.design.component.item.button

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.ui.design.token.AppBrushes
import com.biosensor.migratedev.ui.design.token.AppColors
import com.biosensor.migratedev.ui.design.token.AppDimens
import com.biosensor.migratedev.ui.design.token.AppTypography

enum class ActionButtonEmphasis {
    Primary,
    Secondary,
    PrimaryOnWhite,
}

enum class ActionButtonState {
    Default,
    Loading,
    Disabled,
}

@Composable
fun ActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emphasis: ActionButtonEmphasis = ActionButtonEmphasis.Primary,
    state: ActionButtonState = ActionButtonState.Default,
) {
    val enabled = state == ActionButtonState.Default
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val shape = RoundedCornerShape(AppDimens.radius20)

    Box(
        modifier = modifier
            .size(AppDimens.actionTouchWidth, AppDimens.touchHeight)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        ActionButtonSurface(
            label = label,
            emphasis = emphasis,
            state = state,
            pressed = pressed,
        )
    }
}

@Composable
private fun ActionButtonSurface(
    label: String,
    emphasis: ActionButtonEmphasis,
    state: ActionButtonState,
    pressed: Boolean,
) {
    val shape = RoundedCornerShape(AppDimens.radius20)
    val alpha = when (state) {
        ActionButtonState.Default -> 1f
        ActionButtonState.Loading -> AppDimens.loadingAlpha
        ActionButtonState.Disabled -> AppDimens.disabledAlpha
    }

    Box(
        modifier = Modifier
            .size(AppDimens.actionWidth, AppDimens.actionVisualHeight)
            .alpha(alpha)
            .clip(shape)
            .buttonSurface(emphasis, pressed),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = AppTypography.action,
            color = buttonLabelColor(emphasis, state, pressed),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun Modifier.buttonSurface(
    emphasis: ActionButtonEmphasis,
    pressed: Boolean,
): Modifier = when {
    emphasis == ActionButtonEmphasis.Primary && pressed ->
        background(AppColors.actionPrimaryPressed)
    emphasis == ActionButtonEmphasis.Primary ->
        background(AppBrushes.primaryAction)
    emphasis == ActionButtonEmphasis.Secondary && pressed ->
        background(AppColors.actionSoft)
    emphasis == ActionButtonEmphasis.Secondary ->
        background(AppColors.white40)
    emphasis == ActionButtonEmphasis.PrimaryOnWhite && pressed ->
        background(AppColors.actionSoft)
    else ->
        background(AppColors.white)
}

private fun buttonLabelColor(
    emphasis: ActionButtonEmphasis,
    state: ActionButtonState,
    pressed: Boolean,
): Color = when {
    emphasis == ActionButtonEmphasis.Primary -> AppColors.white
    emphasis == ActionButtonEmphasis.Secondary &&
        (pressed || state == ActionButtonState.Disabled) -> AppColors.textAction
    emphasis == ActionButtonEmphasis.Secondary -> AppColors.white
    else -> AppColors.textAction
}

@Preview(showBackground = true, backgroundColor = 0xFF27C4CA, widthDp = 440)
@Composable
private fun ActionButtonPreview() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton("默认", {}, emphasis = ActionButtonEmphasis.Primary)
            ActionButton("加载", {}, emphasis = ActionButtonEmphasis.Primary, state = ActionButtonState.Loading)
            ActionButton("禁用", {}, emphasis = ActionButtonEmphasis.Primary, state = ActionButtonState.Disabled)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton("默认", {}, emphasis = ActionButtonEmphasis.Secondary)
            ActionButton("加载", {}, emphasis = ActionButtonEmphasis.Secondary, state = ActionButtonState.Loading)
            ActionButton("禁用", {}, emphasis = ActionButtonEmphasis.Secondary, state = ActionButtonState.Disabled)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton("连接设备", {}, emphasis = ActionButtonEmphasis.PrimaryOnWhite)
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF27C4CA)
@Composable
private fun ActionButtonPressedPreview() {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ActionButtonSurface("按下", ActionButtonEmphasis.Primary, ActionButtonState.Default, pressed = true)
        ActionButtonSurface("按下", ActionButtonEmphasis.Secondary, ActionButtonState.Default, pressed = true)
        ActionButtonSurface("按下", ActionButtonEmphasis.PrimaryOnWhite, ActionButtonState.Default, pressed = true)
    }
}
