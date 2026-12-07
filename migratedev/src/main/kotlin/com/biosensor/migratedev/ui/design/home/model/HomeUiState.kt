package com.biosensor.migratedev.ui.design.home.model

import com.biosensor.migratedev.ui.design.component.item.button.ActionButtonEmphasis
import com.biosensor.migratedev.ui.design.component.item.button.ActionButtonState
import com.biosensor.migratedev.ui.design.component.item.selection.DropdownItem
import com.biosensor.migratedev.ui.design.component.item.feedback.PatchBannerState

enum class HomeActionKind {
    Connect,
    ScanPatch,
    /** 首次对时: TIME,时间,uuid */
    SyncTime,
    Start,
    Update,
    Reconnect,
    ScanNewPatch,
    None,
}

enum class HomeGuideAction {
    ScanPatch,
    SyncTime,
    RetryConnect,
    OpenDeviceList,
}

enum class HomePermissionKind {
    Bluetooth,
    Camera,
    Notification,
}

data class HomeActionUi(
    val label: String,
    val emphasis: ActionButtonEmphasis,
    val state: ActionButtonState,
    val kind: HomeActionKind,
)

sealed interface HomeBannerUi {
    val text: String

    data class Permission(
        override val text: String,
        val actionLabel: String,
        val kind: HomePermissionKind = HomePermissionKind.Bluetooth,
    ) : HomeBannerUi

    data class Connection(
        override val text: String,
    ) : HomeBannerUi

    data class Guide(
        override val text: String,
        val actionLabel: String,
        val action: HomeGuideAction,
    ) : HomeBannerUi

    data class Patch(
        val state: PatchBannerState,
        override val text: String,
    ) : HomeBannerUi
}

data class HomeDialogUi(
    val title: String,
    val body: String,
    val primaryLabel: String,
    val secondaryLabel: String? = null,
)

sealed interface HomeOverlayUi {
    data class DateDropdown(
        val items: List<DropdownItem>,
        val selectedId: String,
    ) : HomeOverlayUi

    data class PatchDropdown(
        val items: List<DropdownItem>,
        val selectedId: String,
    ) : HomeOverlayUi
}

data class HomeUiState(
    val header: HomeHeaderContent,
    val action: HomeActionUi,
    val timeText: String,
    val trend: HomeTrendUi,
    val statistics: HomeStatisticsUi,
    val patch: HomePatchUi,
    val device: HomeDeviceUi,
    val brand: String = "APP名称",
    val banners: List<HomeBannerUi> = emptyList(),
    val dialog: HomeDialogUi? = null,
    val overlay: HomeOverlayUi? = null,
)

class HomeActions(
    val onSettings: () -> Unit = {},
    val onAction: () -> Unit = {},
    val onExpandTrend: () -> Unit = {},
    val onDateClick: () -> Unit = {},
    val onPatchClick: () -> Unit = {},
    val onDeviceClick: () -> Unit = {},
    val onBannerAction: (HomeBannerUi) -> Unit = { _ -> },
    val onDismissOverlay: () -> Unit = {},
    val onDialogPrimary: () -> Unit = {},
    val onDialogSecondary: () -> Unit = {},
    val onSelectDate: (DropdownItem) -> Unit = {},
    val onSelectPatch: (DropdownItem) -> Unit = {},
)
