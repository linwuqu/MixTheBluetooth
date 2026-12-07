package com.biosensor.migratedev.ui.connection

import com.biosensor.migratedev.translation.connection.ConnectionPhase
import com.biosensor.migratedev.translation.connection.ConnectionUiState
import com.biosensor.migratedev.ui.design.component.item.button.ActionButtonEmphasis
import com.biosensor.migratedev.ui.design.component.item.button.ActionButtonState
import com.biosensor.migratedev.ui.design.home.model.DeviceState
import com.biosensor.migratedev.ui.design.home.model.HomeActionKind
import com.biosensor.migratedev.ui.design.home.model.HomeActionUi
import com.biosensor.migratedev.ui.design.home.model.HomeBannerUi
import com.biosensor.migratedev.ui.design.home.model.HomeDeviceUi
import com.biosensor.migratedev.ui.design.home.model.HomeGuideAction
import com.biosensor.migratedev.ui.design.home.model.HomeHeaderContent
import com.biosensor.migratedev.ui.design.home.model.HomePatchUi
import com.biosensor.migratedev.ui.design.home.model.HomePermissionKind
import com.biosensor.migratedev.ui.design.home.model.HomeStatisticsUi
import com.biosensor.migratedev.ui.design.home.model.HomeTrendUi
import com.biosensor.migratedev.ui.design.home.model.HomeUiState
import com.biosensor.migratedev.ui.design.home.model.PatchProgressState

enum class ConnectionHomeAction {
    RequestAccess,
    RefreshScan,
    RetryConnect,
    OpenDeviceList,
    None,
}

data class ConnectionHomeUi(
    val home: HomeUiState,
    val action: ConnectionHomeAction,
)

/** 连接首页:先给 banner 和主按钮,设备列表只在需要选择/更换时打开。 */
object ConnectionHomeMapper {

    fun map(
        state: ConnectionUiState,
        bluetoothReady: Boolean,
    ): ConnectionHomeUi {
        val remembered = state.rememberedDeviceId
        val connected = state.phase == ConnectionPhase.Connected
        val scanning = state.phase == ConnectionPhase.Scanning
        val connecting = state.phase == ConnectionPhase.Connecting
        val failed = state.phase == ConnectionPhase.Failed
        val autoSearch = scanning && remembered != null && state.autoConnect
        val needsSelection =
            state.bindingLoaded && (remembered == null || !state.autoConnect)

        val action = when {
            !bluetoothReady -> ConnectionHomeAction.RequestAccess

            !state.bindingLoaded -> ConnectionHomeAction.None
            connecting || connected -> ConnectionHomeAction.None
            needsSelection -> ConnectionHomeAction.OpenDeviceList
            autoSearch && !state.isRefreshing -> ConnectionHomeAction.RefreshScan
            failed -> ConnectionHomeAction.RetryConnect
            else -> ConnectionHomeAction.None
        }

        val header = when {
            !bluetoothReady -> HomeHeaderContent.Stage(
                title = "连接设备",
                description = "开启蓝牙后自动连接上次使用的设备",
            )

            !state.bindingLoaded -> HomeHeaderContent.Stage(
                title = "连接设备",
                description = "正在读取上次连接的设备",
            )

            connected -> HomeHeaderContent.Stage(
                title = "设备已连接",
                description = "正在进入首页",
            )

            connecting -> HomeHeaderContent.Stage(
                title = "正在连接设备",
                description = "正在连接 ${remembered ?: "设备"}…",
            )

            autoSearch && state.isRefreshing -> HomeHeaderContent.Stage(
                title = "正在连接设备",
                description = "正在自动搜索上次使用的设备…",
            )

            autoSearch -> HomeHeaderContent.Stage(
                title = "连接设备",
                description = state.message ?: "未发现上次使用的设备，请重新扫描",
            )

            needsSelection -> HomeHeaderContent.Stage(
                title = "连接设备",
                description = "请选择要连接的设备",
            )

            else -> HomeHeaderContent.Stage(
                title = "连接设备",
                description = state.message ?: "自动连接失败，请重试",
            )
        }

        val actionUi = when (action) {
            ConnectionHomeAction.RequestAccess -> actionUi(
                "去开启", HomeActionKind.Connect, ActionButtonState.Default)
            ConnectionHomeAction.OpenDeviceList -> actionUi(
                "选择设备", HomeActionKind.Connect, ActionButtonState.Default)
            ConnectionHomeAction.RefreshScan -> actionUi(
                "重新扫描", HomeActionKind.Reconnect, ActionButtonState.Default)
            ConnectionHomeAction.RetryConnect -> actionUi(
                "重新连接", HomeActionKind.Reconnect, ActionButtonState.Default)
            ConnectionHomeAction.None -> when {
                connecting || connected -> actionUi(
                    "连接中…", HomeActionKind.None, ActionButtonState.Loading)
                state.bindingLoaded -> actionUi(
                    "搜索中…", HomeActionKind.None, ActionButtonState.Loading)
                else -> actionUi(
                    "准备中…", HomeActionKind.None, ActionButtonState.Loading)
            }
        }

        val banners = buildList {
            if (!bluetoothReady) {
                add(
                    HomeBannerUi.Permission(
                        "未开启蓝牙权限，无法连接设备",
                        "去开启",
                        HomePermissionKind.Bluetooth,
                    )
                )
            } else if (autoSearch && state.isRefreshing) {
                add(HomeBannerUi.Connection("正在自动搜索上次使用的设备…"))
            } else if (autoSearch) {
                add(
                    HomeBannerUi.Connection(
                        state.message ?: "未发现上次使用的设备 · 请重新扫描"
                    )
                )
            } else if (connecting) {
                add(HomeBannerUi.Connection("正在连接设备，请稍候…"))
            } else if (failed) {
                add(HomeBannerUi.Connection(state.message ?: "自动连接失败，请重试"))
                add(
                    HomeBannerUi.Guide(
                        "多次连接失败？可以更换设备",
                        "更换设备",
                        HomeGuideAction.OpenDeviceList,
                    )
                )
            } else if (needsSelection) {
                add(
                    HomeBannerUi.Guide(
                        "正在搜索附近设备，请选择要连接的一台",
                        "去选择",
                        HomeGuideAction.OpenDeviceList,
                    )
                )
            }
        }

        val device = HomeDeviceUi(
            state = when {
                connected -> DeviceState.Connected
                remembered != null -> DeviceState.Disconnected
                else -> DeviceState.Unpaired
            },
            deviceId = remembered ?: "尚未连接设备",
        )

        return ConnectionHomeUi(
            home = HomeUiState(
                header = header,
                action = actionUi,
                timeText = when {
                    connected -> "设备已连接"
                    scanning || connecting -> "正在连接设备"
                    else -> "未连接设备"
                },
                trend = HomeTrendUi(
                    points = emptyList(),
                    dateLabel = "",
                    patchLabel = "未绑定",
                    dateEnabled = false,
                    patchEnabled = false,
                ),
                statistics = HomeStatisticsUi(
                    highest = null,
                    lowest = null,
                    average = null,
                    unit = "mmol/L",
                    inRangePercent = null,
                    highPercent = null,
                    lowPercent = null,
                    inRangeDurationText = "—",
                    totalDurationText = "—",
                ),
                patch = HomePatchUi(
                    state = PatchProgressState.Unknown,
                    statusText = "未绑定贴片",
                    usedFraction = null,
                    usedText = "已使用 —",
                    remainingText = "剩余时间 —",
                ),
                device = device,
                banners = banners,
            ),
            action = action,
        )
    }

    private fun actionUi(
        label: String,
        kind: HomeActionKind,
        state: ActionButtonState,
    ) = HomeActionUi(
        label = label,
        emphasis = ActionButtonEmphasis.PrimaryOnWhite,
        state = state,
        kind = kind,
    )
}
