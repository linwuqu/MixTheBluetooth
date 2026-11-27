package com.biosensor.migratedev.ui.design.component.item.selection

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.ui.design.icon.AppIcons
import com.biosensor.migratedev.ui.design.token.AppColors
import com.biosensor.migratedev.ui.design.token.AppDimens
import com.biosensor.migratedev.ui.design.token.AppTypography

enum class SelectorKind(val width: Dp, val startPadding: Dp, val endPadding: Dp) {
    Date(AppDimens.selectorDateWidth, 6.dp, 6.dp),
    Patch(AppDimens.selectorPatchWidth, 8.dp, 8.dp),
}

@Composable
fun Selector(
    kind: SelectorKind,
    label: String,
    open: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .width(kind.width)
            .height(AppDimens.touchHeight)
            .alpha(if (enabled) 1f else AppDimens.selectorDisabledAlpha)
            .clip(RoundedCornerShape(AppDimens.radius10))
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        val shape = RoundedCornerShape(AppDimens.radius10)
        Row(
            modifier = Modifier
                .width(kind.width)
                .height(AppDimens.actionVisualHeight)
                .clip(shape)
                .background(AppColors.control)
                .then(
                    if (open) {
                        Modifier.border(1.dp, AppColors.controlBorder, shape)
                    } else {
                        Modifier
                    },
                )
                .padding(start = kind.startPadding, end = kind.endPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (kind == SelectorKind.Date) {
                Icon(
                    imageVector = AppIcons.Calendar,
                    contentDescription = null,
                    modifier = Modifier.size(AppDimens.icon24),
                    tint = AppColors.icon,
                )
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = label,
                modifier = Modifier.weight(1f),
                style = AppTypography.captionStrong,
                color = AppColors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (enabled) {
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = AppIcons.ChevronDown,
                    contentDescription = null,
                    modifier = Modifier
                        .size(AppDimens.icon12)
                        .rotate(if (open) 180f else 0f),
                    tint = AppColors.icon,
                )
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF27C4CA)
@Composable
private fun SelectorPreview() {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Selector(SelectorKind.Date, "今天", open = false, onClick = {})
        Selector(SelectorKind.Patch, "贴片 1", open = true, onClick = {})
        Selector(SelectorKind.Patch, "禁用", open = false, onClick = {}, enabled = false)
    }
}
