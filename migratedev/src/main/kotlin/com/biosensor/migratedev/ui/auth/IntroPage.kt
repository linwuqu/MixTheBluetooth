package com.biosensor.migratedev.ui.auth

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.ui.design.icon.AppIcons
import com.biosensor.migratedev.ui.design.outline.SystemBarsEffect
import com.biosensor.migratedev.ui.design.token.AppColors
import com.biosensor.migratedev.ui.design.token.AppDimens
import com.biosensor.migratedev.ui.design.token.AppTypography

@Composable
fun AuthIntroPage(
    onLogin: () -> Unit,
    onCreateAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SystemBarsEffect(
        statusBarColor = AppColors.white,
        lightStatusBarIcons = true,
        navigationBarColor = AppColors.white,
    )
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppColors.white)
            .padding(horizontal = AppDimens.space16),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        Box(
            modifier = Modifier
                .size(132.dp)
                .clip(RoundedCornerShape(AppDimens.radius30))
                .background(AppColors.control),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = AppIcons.Chart,
                contentDescription = null,
                modifier = Modifier.size(52.dp),
                tint = AppColors.chartEmpty,
            )
        }
        Spacer(Modifier.weight(1.3f))
        Text(
            text = "产品功能介绍 + App功能介绍",
            style = AppTypography.body,
            color = AppColors.textPrimary,
        )
        Spacer(Modifier.height(AppDimens.space10))
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
            repeat(4) { index ->
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(
                            if (index == 0) AppColors.textPrimary else AppColors.chartGrid
                        )
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "已有账户？",
                style = AppTypography.authBody,
                color = AppColors.textMuted,
            )
            Text(
                text = "登录",
                modifier = Modifier
                    .clickable(onClick = onLogin)
                    .padding(horizontal = 3.dp),
                style = AppTypography.authBody,
                color = AppColors.brand,
            )
        }
        Spacer(Modifier.height(AppDimens.space16))
        AuthPrimaryButton(
            label = "创建账户",
            onClick = onCreateAccount,
        )
        Spacer(Modifier.height(34.dp))
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFFFFFF, widthDp = 360, heightDp = 800)
@Composable
private fun AuthIntroPagePreview() {
    AuthIntroPage(onLogin = {}, onCreateAccount = {})
}
