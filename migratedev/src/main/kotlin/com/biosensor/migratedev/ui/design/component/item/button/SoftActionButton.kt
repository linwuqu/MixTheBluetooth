package com.biosensor.migratedev.ui.design.component.item.button

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.ui.design.token.AppColors
import com.biosensor.migratedev.ui.design.token.AppDimens
import com.biosensor.migratedev.ui.design.token.AppTypography

enum class SoftActionButtonState {
    Default,
    Loading,
    Disabled,
}

@Composable
fun SoftActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    state: SoftActionButtonState = SoftActionButtonState.Default,
) {
    val enabled = state == SoftActionButtonState.Default
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .width(AppDimens.dialogActionWidth)
            .height(AppDimens.touchHeight)
            .clip(RoundedCornerShape(AppDimens.radius22))
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        SoftActionButtonSurface(label, state)
    }
}

@Composable
fun SoftActionButtonSurface(
    label: String,
    state: SoftActionButtonState = SoftActionButtonState.Default,
    modifier: Modifier = Modifier,
) {
    val alpha = when (state) {
        SoftActionButtonState.Default -> 1f
        SoftActionButtonState.Loading -> AppDimens.loadingAlpha
        SoftActionButtonState.Disabled -> AppDimens.disabledAlpha
    }
    Box(
        modifier = modifier
            .width(AppDimens.dialogActionWidth)
            .height(AppDimens.actionVisualHeight)
            .alpha(alpha)
            .clip(RoundedCornerShape(AppDimens.radius20))
            .background(AppColors.actionSoft),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = AppTypography.action,
            color = AppColors.textAction,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFFFFFF)
@Composable
private fun SoftActionButtonPreview() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SoftActionButton("好的", {})
        SoftActionButton("加载", {}, state = SoftActionButtonState.Loading)
        SoftActionButton("禁用", {}, state = SoftActionButtonState.Disabled)
    }
}
