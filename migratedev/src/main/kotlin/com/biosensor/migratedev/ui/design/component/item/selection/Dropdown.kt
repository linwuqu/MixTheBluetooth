package com.biosensor.migratedev.ui.design.component.item.selection

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.ui.design.token.AppColors
import com.biosensor.migratedev.ui.design.token.AppDimens
import com.biosensor.migratedev.ui.design.token.AppShadows
import com.biosensor.migratedev.ui.design.token.AppTypography
import com.biosensor.migratedev.ui.design.token.appShadow

enum class DropdownKind(val width: Dp, val labelStart: Dp, val endPadding: Dp) {
    Date(128.dp, 30.dp, 2.dp),
    Patch(160.dp, 4.dp, 4.dp),
}

data class DropdownItem(val id: String, val label: String)

@Composable
fun DropdownOption(
    kind: DropdownKind,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(AppDimens.radius10))
            .background(if (selected) AppColors.control else AppColors.white)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(start = kind.labelStart, end = kind.endPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = if (selected) AppTypography.captionStrong else AppTypography.caption,
            color = if (enabled) {
                AppColors.textPrimary
            } else {
                AppColors.textPrimary.copy(alpha = AppDimens.secondaryTextAlpha)
            },
            maxLines = 1,
        )
        if (selected) {
            Spacer(Modifier.width(4.dp))
            Text(
                text = "✓",
                style = AppTypography.caption,
                color = AppColors.textAction,
            )
        }
    }
}

@Composable
fun DateDropdownContent(
    items: List<DropdownItem>,
    onSelect: (DropdownItem) -> Unit,
    modifier: Modifier = Modifier,
    selectedId: String? = null,
    emptyText: String = "暂无日期",
) {
    DropdownContent(DropdownKind.Date, items, onSelect, modifier, selectedId, emptyText)
}

@Composable
fun PatchDropdownContent(
    items: List<DropdownItem>,
    onSelect: (DropdownItem) -> Unit,
    modifier: Modifier = Modifier,
    selectedId: String? = null,
    emptyText: String = "暂无贴片",
) {
    DropdownContent(DropdownKind.Patch, items, onSelect, modifier, selectedId, emptyText)
}

@Composable
private fun DropdownContent(
    kind: DropdownKind,
    items: List<DropdownItem>,
    onSelect: (DropdownItem) -> Unit,
    modifier: Modifier = Modifier,
    selectedId: String?,
    emptyText: String,
) {
    val shape = RoundedCornerShape(AppDimens.radius10)
    Column(
        modifier = modifier
            .width(kind.width)
            .appShadow(AppShadows.card, shape)
            .clip(shape)
            .background(AppColors.white)
            .border(1.dp, AppColors.controlBorder, shape),
    ) {
        if (items.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(start = 8.dp, top = 10.dp, end = 8.dp),
            ) {
                Text(
                    text = emptyText,
                    style = AppTypography.caption,
                    color = AppColors.icon,
                )
            }
        } else {
            Column(modifier = Modifier.padding(4.dp)) {
                items.forEach { item ->
                    DropdownOption(
                        kind = kind,
                        label = item.label,
                        selected = item.id == selectedId,
                        onClick = { onSelect(item) },
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFCBF1F2)
@Composable
private fun DropdownContentPreview() {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        DateDropdownContent(
            items = listOf(
                DropdownItem("1", "今天"),
                DropdownItem("2", "昨天"),
                DropdownItem("3", "11 月 11 日"),
                DropdownItem("4", "11 月 10 日"),
            ),
            onSelect = {},
            selectedId = "1",
        )
        PatchDropdownContent(
            items = listOf(
                DropdownItem("1", "贴片 1"),
                DropdownItem("2", "贴片 2"),
            ),
            onSelect = {},
            selectedId = "2",
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFCBF1F2)
@Composable
private fun DropdownEmptyPreview() {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        DateDropdownContent(items = emptyList(), onSelect = {})
        PatchDropdownContent(items = emptyList(), onSelect = {})
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFFFFFF)
@Composable
private fun DropdownOptionDisabledPreview() {
    Column(modifier = Modifier.width(128.dp)) {
        DropdownOption(DropdownKind.Date, "不可选", selected = false, onClick = {}, enabled = false)
        DropdownOption(DropdownKind.Date, "已选中", selected = true, onClick = {})
    }
}
