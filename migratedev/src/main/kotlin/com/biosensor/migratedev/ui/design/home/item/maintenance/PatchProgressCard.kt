package com.biosensor.migratedev.ui.design.home.item.maintenance

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.ui.design.home.model.HomePatchUi
import com.biosensor.migratedev.ui.design.home.model.PatchProgressState
import com.biosensor.migratedev.ui.design.token.AppBrushes
import com.biosensor.migratedev.ui.design.token.AppColors
import com.biosensor.migratedev.ui.design.token.AppDimens
import com.biosensor.migratedev.ui.design.token.AppTypography

@Composable
fun PatchProgressCard(
    patch: HomePatchUi,
    modifier: Modifier = Modifier,
    title: String = "贴片使用进度",
) {
    Box(
        modifier = modifier
            .width(AppDimens.cardWidth)
            .height(104.dp)
            .clip(AppBrushes.cardShape)
            .background(AppColors.white90),
    ) {
        Text(
            text = title,
            modifier = Modifier
                .offset(x = AppDimens.space16, y = AppDimens.space16)
                .width(172.dp),
            style = AppTypography.headingCard,
            color = AppColors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = patch.statusText,
            modifier = Modifier
                .offset(x = 192.dp, y = 19.dp)
                .width(120.dp),
            style = AppTypography.caption,
            color = AppColors.textPrimary.copy(alpha = AppDimens.secondaryTextAlpha),
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Box(
            modifier = Modifier
                .offset(x = AppDimens.space16, y = 52.dp)
                .width(296.dp)
                .height(8.dp)
                .clip(RoundedCornerShape(AppDimens.radius4))
                .background(AppColors.patchTrack),
        )
        val fraction = patch.usedFraction?.coerceIn(0f, 1f)
        if (fraction != null && fraction > 0f) {
            Box(
                modifier = Modifier
                    .offset(x = AppDimens.space16, y = 52.dp)
                    .width(296.dp * fraction)
                    .height(8.dp)
                    .clip(RoundedCornerShape(AppDimens.radius4))
                    .background(AppBrushes.patchProgress),
            )
        }
        Text(
            text = patch.usedText,
            modifier = Modifier
                .offset(x = AppDimens.space16, y = 72.dp)
                .width(140.dp),
            style = AppTypography.caption,
            color = AppColors.textPrimary.copy(alpha = AppDimens.secondaryTextAlpha),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = patch.remainingText,
            modifier = Modifier
                .offset(x = 172.dp, y = 72.dp)
                .width(140.dp),
            style = AppTypography.caption,
            color = AppColors.textPrimary.copy(alpha = AppDimens.secondaryTextAlpha),
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF4FBFB, widthDp = 360, heightDp = 136)
@Composable
private fun PatchProgressCardPreview() {
    PatchProgressCard(
        patch = HomePatchUi(
            state = PatchProgressState.Active,
            statusText = "贴片1 · 使用中",
            usedFraction = 0.56f,
            usedText = "已使用56%",
            remainingText = "剩余5h17m",
        ),
        modifier = Modifier.padding(16.dp),
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFF4FBFB, widthDp = 360, heightDp = 136)
@Composable
private fun PatchProgressCardUnknownPreview() {
    PatchProgressCard(
        patch = HomePatchUi(
            state = PatchProgressState.Unknown,
            statusText = "贴片1",
            usedFraction = null,
            usedText = "已使用 —",
            remainingText = "剩余时间 —",
        ),
        modifier = Modifier.padding(16.dp),
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFF4FBFB, widthDp = 360, heightDp = 136)
@Composable
private fun PatchProgressCardNearExpiryPreview() {
    PatchProgressCard(
        patch = HomePatchUi(
            state = PatchProgressState.NearExpiry,
            statusText = "贴片1 · 即将到期",
            usedFraction = 0.8f,
            usedText = "已使用80%",
            remainingText = "剩余1h55m",
        ),
        modifier = Modifier.padding(16.dp),
    )
}
