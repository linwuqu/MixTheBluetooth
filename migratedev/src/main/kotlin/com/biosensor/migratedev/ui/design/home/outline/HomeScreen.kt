package com.biosensor.migratedev.ui.design.home.outline

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.ui.design.component.item.feedback.ConnectionBanner
import com.biosensor.migratedev.ui.design.component.item.feedback.GuideBanner
import com.biosensor.migratedev.ui.design.component.item.feedback.PatchBanner
import com.biosensor.migratedev.ui.design.component.item.feedback.PermissionBanner
import com.biosensor.migratedev.ui.design.home.fixture.HomeFixtures
import com.biosensor.migratedev.ui.design.home.item.analysis.HomeAnalysisCard
import com.biosensor.migratedev.ui.design.home.item.top.HomeBackground
import com.biosensor.migratedev.ui.design.home.item.top.HomeHeader
import com.biosensor.migratedev.ui.design.home.item.maintenance.HomeMaintenanceGroup
import com.biosensor.migratedev.ui.design.home.item.top.HomeTopBar
import com.biosensor.migratedev.ui.design.home.model.HomeActions
import com.biosensor.migratedev.ui.design.home.model.HomeBannerUi
import com.biosensor.migratedev.ui.design.home.model.HomeGlucoseRange
import com.biosensor.migratedev.ui.design.home.model.HomeHeaderContent
import com.biosensor.migratedev.ui.design.home.model.HomeOverlayUi
import com.biosensor.migratedev.ui.design.home.model.HomeUiState
import com.biosensor.migratedev.ui.design.outline.SystemBarsEffect
import com.biosensor.migratedev.ui.design.token.AppColors

private val topBannerGap = 8.dp
private val patchBannerGap = 12.dp

@Composable
fun HomeScreen(
    state: HomeUiState,
    modifier: Modifier = Modifier,
    actions: HomeActions = HomeActions(),
) {
    val range = (state.header as? HomeHeaderContent.Reading)?.range ?: HomeGlucoseRange.InRange
    val topBanners = state.banners.filterNot { it is HomeBannerUi.Patch }
    val patchBanners = state.banners.filterIsInstance<HomeBannerUi.Patch>()
    SystemBarsEffect(
        statusBarColor = AppColors.brand,
        lightStatusBarIcons = false,
        navigationBarColor = AppColors.page,
    )

    Box(modifier.fillMaxSize()) {
        HomeBackground(range = range, modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(24.dp))
                HomeTopBar(
                    brand = state.brand,
                    onSettingsClick = actions.onSettings,
                )
                if (topBanners.isEmpty()) {
                    Spacer(Modifier.height(28.dp))
                } else {
                    Spacer(Modifier.height(12.dp))
                    topBanners.forEachIndexed { index, banner ->
                        if (index > 0) Spacer(Modifier.height(topBannerGap))
                        HomeBannerItem(banner, actions.onBannerAction)
                    }
                    Spacer(Modifier.height(16.dp))
                }
                HomeHeader(
                    content = state.header,
                    timeText = state.timeText,
                    actionLabel = state.action.label,
                    onActionClick = actions.onAction,
                    actionEmphasis = state.action.emphasis,
                    actionState = state.action.state,
                )
                if (patchBanners.isEmpty()) {
                    Spacer(Modifier.height(24.dp))
                } else {
                    Spacer(Modifier.height(16.dp))
                    patchBanners.forEachIndexed { index, banner ->
                        if (index > 0) Spacer(Modifier.height(patchBannerGap))
                        HomeBannerItem(banner, actions.onBannerAction)
                    }
                    Spacer(Modifier.height(24.dp))
                }
                HomeAnalysisCard(
                    trend = state.trend,
                    statistics = state.statistics,
                    onExpand = actions.onExpandTrend,
                    onDateClick = actions.onDateClick,
                    onPatchClick = actions.onPatchClick,
                    dateOpen = state.overlay is HomeOverlayUi.DateDropdown,
                    patchOpen = state.overlay is HomeOverlayUi.PatchDropdown,
                )
                Spacer(Modifier.height(12.dp))
                HomeMaintenanceGroup(
                    patch = state.patch,
                    device = state.device,
                    onDeviceClick = actions.onDeviceClick,
                )
                Spacer(Modifier.height(24.dp))
            }
        }

        state.overlay?.let { overlay ->
            HomeOverlay(overlay, actions)
        }

        state.dialog?.let { dialog ->
            HomeDialog(dialog, actions)
        }
    }
}

@Composable
private fun HomeBannerItem(banner: HomeBannerUi, onAction: (HomeBannerUi) -> Unit) {
    when (banner) {
        is HomeBannerUi.Permission -> PermissionBanner(
            text = banner.text,
            actionLabel = banner.actionLabel,
            onAction = { onAction(banner) },
        )

        is HomeBannerUi.Connection -> ConnectionBanner(text = banner.text)

        is HomeBannerUi.Guide -> GuideBanner(
            text = banner.text,
            actionLabel = banner.actionLabel,
            onAction = { onAction(banner) },
        )

        is HomeBannerUi.Patch -> PatchBanner(
            state = banner.state,
            text = banner.text,
            onClick = { onAction(banner) },
        )
    }
}

@Composable
fun ScreenSample(modifier: Modifier = Modifier) {
    HomeScreen(state = HomeFixtures.H05, modifier = modifier)
}

@Preview(showBackground = true, backgroundColor = 0xFFF4FBFB, widthDp = 360, heightDp = 1148)
@Composable
private fun ScreenPreview() {
    ScreenSample()
}
