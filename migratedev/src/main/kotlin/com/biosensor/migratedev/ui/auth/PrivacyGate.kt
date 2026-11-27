package com.biosensor.migratedev.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.ui.design.component.item.feedback.FeedbackAction
import com.biosensor.migratedev.ui.design.component.item.feedback.FeedbackDialog
import com.biosensor.migratedev.ui.design.component.item.feedback.FeedbackScrim
import com.biosensor.migratedev.ui.design.icon.AppIcons
import com.biosensor.migratedev.ui.design.outline.SystemBarsEffect
import com.biosensor.migratedev.ui.design.token.AppColors
import com.biosensor.migratedev.ui.design.token.AppDimens
import com.biosensor.migratedev.ui.design.token.AppTypography

@Composable
fun PrivacyGate(
    onAccepted: () -> Unit,
    onExit: () -> Unit,
    onOpenPolicy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var privacyChecked by rememberSaveable { mutableStateOf(false) }
    var termsChecked by rememberSaveable { mutableStateOf(false) }
    var showReject by rememberSaveable { mutableStateOf(false) }
    val ready = privacyChecked && termsChecked
    SystemBarsEffect(
        statusBarColor = AppColors.white,
        lightStatusBarIcons = true,
        navigationBarColor = AppColors.white,
    )

    Box(modifier.fillMaxSize().background(AppColors.white)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = AppDimens.space20),
        ) {
            Spacer(Modifier.height(112.dp))
            Text(
                text = "隐私政策及使用条款",
                modifier = Modifier.fillMaxWidth(),
                style = AppTypography.authTitle,
                color = AppColors.textPrimary,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(AppDimens.space16))
            Text(
                text = "欢迎使用本应用。请仔细阅读隐私政策和使用条款，以了解你的权利以及我们如何处理和使用你的个人信息。隐私政策说明了我们如何收集、保护、存储和分享你的个人信息，包括健康数据；使用条款说明了使用本服务时需要遵守的规则。",
                style = AppTypography.authBody,
                color = AppColors.textPrimary,
            )
            Spacer(Modifier.height(AppDimens.space12))
            GateDivider()
            PolicyAgreeRow(
                name = "隐私政策",
                description = "我已阅读并理解隐私政策。",
                checked = privacyChecked,
                onCheckedChange = { privacyChecked = it },
                onOpen = onOpenPolicy,
            )
            GateDivider()
            PolicyAgreeRow(
                name = "使用条款",
                description = "我已阅读并理解使用条款。",
                checked = termsChecked,
                onCheckedChange = { termsChecked = it },
                onOpen = onOpenPolicy,
            )
            Spacer(Modifier.weight(1f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 26.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(AppDimens.radius22))
                        .background(AppColors.white)
                        .border(
                            width = 1.dp,
                            color = AppColors.controlBorder,
                            shape = RoundedCornerShape(AppDimens.radius22),
                        )
                        .clickable { showReject = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "拒绝",
                        style = AppTypography.action,
                        color = AppColors.textPrimary,
                    )
                }
                Spacer(Modifier.width(18.dp))
                Box(
                    modifier = Modifier
                        .weight(1.06f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(AppDimens.radius22))
                        .background(
                            if (ready) AppColors.brand else AppColors.disabledSurface
                        )
                        .clickable(enabled = ready, onClick = onAccepted),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "确认",
                        style = AppTypography.action,
                        color = AppColors.white,
                    )
                }
            }
        }

        if (showReject) {
            FeedbackScrim(onDismiss = { showReject = false })
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = AppDimens.space24),
                contentAlignment = Alignment.Center,
            ) {
                FeedbackDialog(
                    title = "需要同意后才能使用",
                    body = "隐私政策与使用条款是使用本服务的前提。",
                    primaryAction = FeedbackAction("退出应用", onExit),
                    secondaryAction = FeedbackAction("返回同意", { showReject = false }),
                )
            }
        }
    }
}

@Composable
private fun PolicyAgreeRow(
    name: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onOpen: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                onValueChange = onCheckedChange,
                role = Role.Checkbox,
            )
            .padding(vertical = 18.dp),
        verticalAlignment = Alignment.Top,
    ) {
        CircleCheck(checked = checked)
        Spacer(Modifier.width(18.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                style = AppTypography.authBody,
                color = AppColors.textPrimary,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = description,
                style = AppTypography.authHint,
                color = AppColors.textMuted,
            )
        }
        Row(
            modifier = Modifier
                .clickable(role = Role.Button, onClick = onOpen)
                .padding(top = 1.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "查看",
                style = AppTypography.authBody,
                color = AppColors.brand,
            )
            Icon(
                imageVector = AppIcons.ChevronRight,
                contentDescription = null,
                modifier = Modifier
                    .padding(start = 2.dp)
                    .size(16.dp),
                tint = AppColors.brand,
            )
        }
    }
}

@Composable
private fun GateDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(AppColors.chartGrid),
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFFFFFFF, widthDp = 360, heightDp = 800)
@Composable
private fun PrivacyGatePreview() {
    PrivacyGate(
        onAccepted = {},
        onExit = {},
        onOpenPolicy = {},
    )
}
