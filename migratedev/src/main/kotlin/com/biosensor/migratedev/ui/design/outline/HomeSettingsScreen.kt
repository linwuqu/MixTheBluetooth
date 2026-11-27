package com.biosensor.migratedev.ui.design.outline

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.ui.design.component.item.button.IconActionButton
import com.biosensor.migratedev.ui.design.icon.AppIcons
import com.biosensor.migratedev.ui.design.token.AppColors
import com.biosensor.migratedev.ui.design.token.AppDimens
import com.biosensor.migratedev.ui.design.token.AppTypography

/** 首页设置入口。账号/权限子页本期未接，只保留设备、协议与调试入口。 */
@Composable
fun HomeSettingsScreen(
    deviceId: String?,
    onBack: () -> Unit,
    onOpenPolicy: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenDebug: (() -> Unit)? = null,
    onLogout: (() -> Unit)? = null,
) {
    SystemBarsEffect(
        statusBarColor = AppColors.page,
        lightStatusBarIcons = true,
        navigationBarColor = AppColors.page,
    )
    Column(modifier.fillMaxSize().background(AppColors.page)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp)
                .padding(top = 20.dp),
        ) {
            IconActionButton(
                icon = AppIcons.ChevronLeft,
                contentDescription = "返回",
                onClick = onBack,
                modifier = Modifier.padding(start = AppDimens.space8),
            )
            Text(
                text = "设置",
                modifier = Modifier.align(Alignment.Center),
                style = AppTypography.headingCard,
                color = AppColors.textPrimary,
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = AppDimens.space16),
            verticalArrangement = Arrangement.spacedBy(AppDimens.space16),
        ) {
            SettingsGroup {
                SettingRow("账号与安全", "演示账号")
                SettingRow(
                    "设备连接",
                    deviceId?.takeIf { it.isNotBlank() } ?: "未连接",
                    last = true,
                )
            }
            SettingsGroup {
                SettingRow("系统权限管理", "系统设置", last = true)
            }
            SettingsGroup {
                SettingRow("隐私政策", chevron = true, onClick = onOpenPolicy)
                SettingRow("服务协议", chevron = true, onClick = onOpenPolicy)
                SettingRow("个人信息收集清单", "未展开", last = true)
            }
            if (onOpenDebug != null) {
                SettingsGroup {
                    SettingRow("调试控制台", "开发", chevron = true, onClick = onOpenDebug)
                    SettingRow("关于", "0.1", last = true)
                }
            }
            if (onLogout != null) {
                SettingsGroup {
                    SettingRow(
                        title = "退出登录",
                        chevron = true,
                        last = true,
                        onClick = onLogout,
                    )
                }
            }
            Text(
                text = "设置页按 F8980 建立入口；账号与安全、系统权限子页不在本次还原范围。",
                modifier = Modifier.padding(horizontal = AppDimens.space4),
                style = AppTypography.caption,
                color = AppColors.textMuted,
            )
            Spacer(Modifier.height(AppDimens.space24))
        }
    }
}

@Composable
private fun SettingsGroup(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AppDimens.radius12))
            .background(AppColors.white),
    ) {
        content()
    }
}

@Composable
private fun SettingRow(
    title: String,
    value: String? = null,
    chevron: Boolean = false,
    last: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val base = Modifier
        .fillMaxWidth()
        .height(56.dp)
        .then(
            if (onClick != null) {
                Modifier.clickable(onClick = onClick)
            } else {
                Modifier
            }
        )
        .padding(horizontal = AppDimens.space16)
    Column {
        Row(
            modifier = base,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                style = AppTypography.body,
                color = AppColors.textPrimary,
            )
            if (value != null) {
                Text(
                    text = value,
                    style = AppTypography.caption,
                    color = AppColors.textMuted,
                )
            }
            if (chevron) {
                Icon(
                    imageVector = AppIcons.ChevronRight,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(start = AppDimens.space4)
                        .size(AppDimens.icon12),
                    tint = AppColors.textMuted,
                )
            }
        }
        if (!last) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .padding(start = AppDimens.space16)
                    .background(AppColors.chartGrid),
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF4FBFB, widthDp = 360, heightDp = 800)
@Composable
private fun HomeSettingsScreenPreview() {
    HomeSettingsScreen(
        deviceId = "HIB592NU5415",
        onBack = {},
        onOpenPolicy = {},
        onOpenDebug = {},
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFF4FBFB, widthDp = 360, heightDp = 800)
@Composable
private fun EntrySettingsPreview() {
    HomeSettingsScreen(
        deviceId = null,
        onBack = {},
        onOpenPolicy = {},
        onLogout = {},
    )
}
