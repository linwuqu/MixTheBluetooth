package com.biosensor.migratedev.ui.design.outline

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.ui.design.component.item.button.IconActionButton
import com.biosensor.migratedev.ui.design.icon.AppIcons
import com.biosensor.migratedev.ui.design.token.AppColors
import com.biosensor.migratedev.ui.design.token.AppDimens
import com.biosensor.migratedev.ui.design.token.AppTypography

/** 设置与首次启动共用的协议阅读页。正式文案由法务提供，这里只放演示骨架。 */
@Composable
fun PolicyScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "隐私政策及使用条款",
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
                text = title,
                modifier = Modifier.align(Alignment.Center),
                style = AppTypography.headingCard,
                color = AppColors.textPrimary,
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = AppDimens.space20),
        ) {
            PolicySection(
                title = "隐私政策",
                paragraphs = listOf(
                    "欢迎使用本应用。请在使用设备连接、贴片扫描和监测数据同步功能前，阅读并理解本政策。",
                    "我们会在你主动连接设备、扫描贴片和更新数据时处理相关监测信息。这些信息用于展示趋势、统计和设备状态。",
                    "本演示版本不接入真实账号与云端服务，页面中的监测数值均为设备返回的原始结果，不构成诊断或治疗建议。",
                ),
            )
            PolicySection(
                title = "使用条款",
                paragraphs = listOf(
                    "本应用用于配合指定监测设备使用。设备与贴片的适用人群、使用方法和有效期以产品说明书为准。",
                    "你需要妥善保管账号信息，并对账号下的操作负责。监测数据的上传与同步依赖网络、蓝牙和设备状态。",
                    "我们可能根据产品与法规要求更新本条款。更新后会在应用内提示，继续使用即表示接受更新后的内容。",
                ),
            )
            Text(
                text = "当前为演示文案，正式隐私政策与使用条款待提供。",
                modifier = Modifier.padding(top = AppDimens.space20),
                style = AppTypography.caption,
                color = AppColors.textMuted,
            )
            Spacer(Modifier.height(AppDimens.space32))
        }
    }
}

@Composable
private fun PolicySection(title: String, paragraphs: List<String>) {
    Text(
        text = title,
        modifier = Modifier.padding(top = AppDimens.space20, bottom = AppDimens.space8),
        style = AppTypography.bodyStrong,
        color = AppColors.textPrimary,
    )
    paragraphs.forEach { text ->
        Text(
            text = text,
            modifier = Modifier.padding(bottom = AppDimens.space10),
            style = AppTypography.body,
            color = AppColors.textPrimary,
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF4FBFB, widthDp = 360, heightDp = 800)
@Composable
private fun PolicyScreenPreview() {
    PolicyScreen(onBack = {})
}
