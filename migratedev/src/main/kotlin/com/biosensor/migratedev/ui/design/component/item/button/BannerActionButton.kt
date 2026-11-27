package com.biosensor.migratedev.ui.design.component.item.button

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.ui.design.token.AppColors
import com.biosensor.migratedev.ui.design.token.AppDimens
import com.biosensor.migratedev.ui.design.token.AppTypography

@Composable
fun BannerActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    Box(
        modifier = modifier
            .size(AppDimens.bannerActionTouchWidth, AppDimens.touchHeight)
            .clip(RoundedCornerShape(AppDimens.radius8))
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        BannerActionButtonSurface(label, pressed, enabled)
    }
}

@Composable
fun BannerActionButtonSurface(
    label: String,
    pressed: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(AppDimens.bannerActionWidth, AppDimens.bannerActionHeight)
            .alpha(if (enabled) 1f else AppDimens.disabledAlpha)
            .clip(RoundedCornerShape(AppDimens.radius8))
            .background(if (pressed) AppColors.actionPrimaryPressed else AppColors.brand),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = AppTypography.captionStrong,
            color = AppColors.white,
            maxLines = 1,
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFFFFFF)
@Composable
private fun BannerActionButtonPreview() {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BannerActionButton("去开启", {})
        Box(
            modifier = Modifier.size(AppDimens.bannerActionTouchWidth, AppDimens.touchHeight),
            contentAlignment = Alignment.Center,
        ) {
            BannerActionButtonSurface("去开启", enabled = false)
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFFFFFF)
@Composable
private fun BannerActionButtonPressedPreview() {
    BannerActionButtonSurface("去开启", pressed = true)
}
