package com.biosensor.migratedev.ui.design.component.outline

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.ui.design.component.item.button.ActionButton
import com.biosensor.migratedev.ui.design.component.item.button.ActionButtonEmphasis
import com.biosensor.migratedev.ui.design.component.item.button.ActionButtonState
import com.biosensor.migratedev.ui.design.component.item.button.BannerActionButton
import com.biosensor.migratedev.ui.design.component.item.feedback.ConnectionBanner
import com.biosensor.migratedev.ui.design.component.item.selection.DateDropdownContent
import com.biosensor.migratedev.ui.design.component.item.selection.DropdownItem
import com.biosensor.migratedev.ui.design.component.item.button.FlowActionButton
import com.biosensor.migratedev.ui.design.component.item.button.FlowActionButtonState
import com.biosensor.migratedev.ui.design.component.item.button.IconActionButton
import com.biosensor.migratedev.ui.design.component.item.feedback.PatchBanner
import com.biosensor.migratedev.ui.design.component.item.feedback.PatchBannerState
import com.biosensor.migratedev.ui.design.component.item.selection.PatchDropdownContent
import com.biosensor.migratedev.ui.design.component.item.feedback.PermissionBanner
import com.biosensor.migratedev.ui.design.component.item.selection.Selector
import com.biosensor.migratedev.ui.design.component.item.selection.SelectorKind
import com.biosensor.migratedev.ui.design.component.item.button.SoftActionButton
import com.biosensor.migratedev.ui.design.component.item.button.SoftActionButtonState
import com.biosensor.migratedev.ui.design.component.item.button.TextActionButton
import com.biosensor.migratedev.ui.design.component.item.button.TextActionSize
import com.biosensor.migratedev.ui.design.icon.AppIcons
import com.biosensor.migratedev.ui.design.token.AppColors
import com.biosensor.migratedev.ui.design.token.AppTypography

@Preview(widthDp = 360, heightDp = 1500, showBackground = true, backgroundColor = 0xFFCBF1F2)
@Composable
private fun ComponentGalleryPreview() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.page)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Section("ActionButton / Primary / Secondary / PrimaryOnWhite") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("主按钮", {})
                ActionButton("次按钮", {}, emphasis = ActionButtonEmphasis.Secondary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("加载中", {}, state = ActionButtonState.Loading)
                ActionButton("已禁用", {}, emphasis = ActionButtonEmphasis.Secondary, state = ActionButtonState.Disabled)
            }
            ActionButton("连接设备", {}, emphasis = ActionButtonEmphasis.PrimaryOnWhite)
        }
        Section("TextActionButton / Small / Medium / Disabled") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextActionButton("取消", {}, size = TextActionSize.Small)
                TextActionButton("取消", {})
                TextActionButton("禁用", {}, enabled = false)
            }
        }
        Section("SoftActionButton") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SoftActionButton("好的", {})
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SoftActionButton("已禁用", {}, state = SoftActionButtonState.Disabled)
            }
        }
        Section("IconActionButton") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconActionButton(AppIcons.Settings, "设置", {})
                IconActionButton(AppIcons.Expand, "全屏", {}, tint = AppColors.iconExpand)
                IconActionButton(AppIcons.Settings, "禁用", {}, enabled = false)
            }
        }
        Section("BannerActionButton") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BannerActionButton("去开启", {})
            }
        }
        Section("Selector / Closed / Open / Disabled") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Selector(SelectorKind.Date, "今天", open = false, onClick = {})
                Selector(SelectorKind.Patch, "贴片 1", open = true, onClick = {})
            }
            Selector(SelectorKind.Patch, "已禁用", open = false, onClick = {}, enabled = false)
        }
        Section("Dropdown / Selected / Empty") {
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
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                DateDropdownContent(items = emptyList(), onSelect = {})
                PatchDropdownContent(items = emptyList(), onSelect = {})
            }
        }
        Section("Banners") {
            PermissionBanner("未开启蓝牙权限，无法连接设备", "去开启", {})
            Spacer(Modifier.height(8.dp))
            ConnectionBanner("设备未连接，正在尝试重新连接")
            Spacer(Modifier.height(8.dp))
            PatchBanner(PatchBannerState.NearExpiry, "贴片将在 2 小时后到期", {})
            Spacer(Modifier.height(8.dp))
            PatchBanner(PatchBannerState.Expired, "贴片已到期，请更换新贴片", {})
        }
        Section("FlowActionButton / Default / Connecting") {
            FlowActionButton("开始测量", {})
            Spacer(Modifier.height(8.dp))
            FlowActionButton("连接中…", {}, state = FlowActionButtonState.Connecting)
        }
    }
}

@Composable
private fun Section(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = AppTypography.captionStrong,
            color = AppColors.textMuted,
        )
        content()
    }
}
