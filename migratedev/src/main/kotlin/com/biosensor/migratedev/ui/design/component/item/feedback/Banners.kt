package com.biosensor.migratedev.ui.design.component.item.feedback

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.ui.design.component.item.button.BannerActionButton
import com.biosensor.migratedev.ui.design.icon.AppIcons
import com.biosensor.migratedev.ui.design.token.AppColors
import com.biosensor.migratedev.ui.design.token.AppDimens
import com.biosensor.migratedev.ui.design.token.AppTypography

@Composable
fun PermissionBanner(
    text: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .width(AppDimens.cardWidth)
            .height(56.dp)
            .clip(RoundedCornerShape(AppDimens.radius12))
            .background(AppColors.white)
            .padding(horizontal = AppDimens.space12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusDot()
        Spacer(Modifier.width(AppDimens.space12))
        Text(
            text = text,
            modifier = Modifier.weight(1f),
            style = AppTypography.caption,
            color = AppColors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(AppDimens.space8))
        BannerActionButton(actionLabel, onAction)
    }
}

@Composable
fun GuideBanner(
    text: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .width(AppDimens.cardWidth)
            .height(56.dp)
            .clip(RoundedCornerShape(AppDimens.radius12))
            .background(AppColors.white)
            .padding(horizontal = AppDimens.space12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusDot(AppColors.brand)
        Spacer(Modifier.width(AppDimens.space12))
        Text(
            text = text,
            modifier = Modifier.weight(1f),
            style = AppTypography.caption,
            color = AppColors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(AppDimens.space8))
        BannerActionButton(actionLabel, onAction)
    }
}

@Composable
fun ConnectionBanner(
    text: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .width(AppDimens.cardWidth)
            .height(56.dp)
            .clip(RoundedCornerShape(AppDimens.radius12))
            .background(AppColors.white)
            .padding(horizontal = AppDimens.space12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusDot()
        Spacer(Modifier.width(AppDimens.space12))
        Text(
            text = text,
            modifier = Modifier.weight(1f),
            style = AppTypography.caption,
            color = AppColors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

enum class PatchBannerState {
    NearExpiry,
    Expired,
}

@Composable
fun PatchBanner(
    state: PatchBannerState,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val nearExpiry = state == PatchBannerState.NearExpiry
    Box(
        modifier = modifier
            .width(AppDimens.cardWidth)
            .height(AppDimens.touchHeight)
            .clip(RoundedCornerShape(AppDimens.radius12))
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = nearExpiry,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (nearExpiry) AppDimens.actionVisualHeight else AppDimens.touchHeight)
                .clip(RoundedCornerShape(AppDimens.radius12))
                .background(AppColors.white60),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = AppDimens.space12, end = AppDimens.space16),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = AppIcons.PatchPlaceholder,
                    contentDescription = null,
                    modifier = Modifier.size(AppDimens.icon24),
                    tint = AppColors.placeholder,
                )
                Spacer(Modifier.width(AppDimens.space8))
                Text(
                    text = text,
                    modifier = Modifier.weight(1f),
                    style = if (nearExpiry) AppTypography.bodyStrong else AppTypography.captionStrong,
                    color = AppColors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (nearExpiry) {
                    Spacer(Modifier.width(AppDimens.space12))
                    Icon(
                        imageVector = AppIcons.ChevronRight,
                        contentDescription = null,
                        modifier = Modifier.size(AppDimens.icon12),
                        tint = AppColors.icon,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusDot(color: Color = AppColors.notificationAlert) {
    Box(
        modifier = Modifier
            .size(AppDimens.icon12)
            .clip(CircleShape)
            .background(color),
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFCBF1F2)
@Composable
private fun PermissionBannerPreview() {
    PermissionBanner(
        text = "未开启蓝牙权限，无法连接设备",
        actionLabel = "去开启",
        onAction = {},
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFCBF1F2)
@Composable
private fun ConnectionBannerPreview() {
    ConnectionBanner(text = "设备未连接，正在尝试重新连接")
}

@Preview(showBackground = true, backgroundColor = 0xFFCBF1F2)
@Composable
private fun PatchBannerPreview() {
    androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PatchBanner(
            state = PatchBannerState.NearExpiry,
            text = "贴片将在 2 小时后到期",
            onClick = {},
        )
        PatchBanner(
            state = PatchBannerState.Expired,
            text = "贴片已到期，请更换新贴片",
            onClick = {},
        )
    }
}
