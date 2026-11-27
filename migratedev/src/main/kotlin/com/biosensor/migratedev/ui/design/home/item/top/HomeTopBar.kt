package com.biosensor.migratedev.ui.design.home.item.top

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.ui.design.component.item.button.IconActionButton
import com.biosensor.migratedev.ui.design.home.model.HomeGlucoseRange
import com.biosensor.migratedev.ui.design.icon.AppIcons
import com.biosensor.migratedev.ui.design.token.AppColors
import com.biosensor.migratedev.ui.design.token.AppDimens
import com.biosensor.migratedev.ui.design.token.AppTypography

@Composable
fun HomeTopBar(
    brand: String,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(AppDimens.touchHeight)
            .padding(start = AppDimens.space32, end = AppDimens.space24),
    ) {
        Text(
            text = brand,
            modifier = Modifier.align(Alignment.CenterStart),
            style = AppTypography.homeBrand,
            color = AppColors.white,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        IconActionButton(
            icon = AppIcons.Settings,
            contentDescription = "设置",
            onClick = onSettingsClick,
            modifier = Modifier.align(Alignment.CenterEnd),
            tint = AppColors.white,
        )
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 92)
@Composable
private fun HomeTopBarPreview() {
    HomeBackground(HomeGlucoseRange.InRange, Modifier.fillMaxWidth().height(92.dp)) {
        HomeTopBar(
            brand = "APP名称",
            onSettingsClick = {},
            modifier = Modifier.padding(top = 24.dp),
        )
    }
}
