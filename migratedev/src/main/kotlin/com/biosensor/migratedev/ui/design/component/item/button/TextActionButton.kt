package com.biosensor.migratedev.ui.design.component.item.button

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.ui.design.token.AppColors
import com.biosensor.migratedev.ui.design.token.AppDimens
import com.biosensor.migratedev.ui.design.token.AppTypography

enum class TextActionSize(val width: Dp) {
    Small(64.dp),
    Medium(128.dp),
}

@Composable
fun TextActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: TextActionSize = TextActionSize.Medium,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .width(size.width)
            .height(AppDimens.touchHeight)
            .clip(RoundedCornerShape(AppDimens.radius20))
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        TextActionButtonLabel(label, enabled)
    }
}

@Composable
fun TextActionButtonLabel(
    label: String,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(AppDimens.touchHeight)
            .alpha(if (enabled) 1f else AppDimens.disabledAlpha),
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

@Preview(showBackground = true, backgroundColor = 0xFF27C4CA)
@Composable
private fun TextActionButtonPreview() {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextActionButton("取消", {}, size = TextActionSize.Small)
        TextActionButton("取消", {}, size = TextActionSize.Medium)
        TextActionButton("禁用", {}, enabled = false)
    }
}
