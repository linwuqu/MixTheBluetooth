package com.biosensor.migratedev.translation.cgm

import com.biosensor.migratedev.decisioncore.patch.PatchUseSnapshot

data class CgmCommandAvailability(
    val read: Boolean,
    val upload: Boolean,
    val syncTime: Boolean,
    val delete: Boolean,
    val replacePatch: Boolean,
    val reason: String? = null,
)

fun cgmCommandAvailability(
    patch: PatchUseSnapshot?,
    online: Boolean,
    readRunning: Boolean = false,
    uploadRunning: Boolean = false,
    shortRunning: Boolean = false,
): CgmCommandAvailability {
    if (readRunning || uploadRunning || shortRunning) {
        return CgmCommandAvailability(
            read = false, upload = false, syncTime = false, delete = false,
            replacePatch = false, reason = "正在执行命令，请等待完成")
    }
    if (patch == null || !patch.active) {
        return CgmCommandAvailability(
            read = false, upload = false, syncTime = false, delete = false,
            replacePatch = false, reason = "请先扫描贴片")
    }
    if (!patch.synced) {
        return CgmCommandAvailability(
            read = false,
            upload = false,
            syncTime = online && !patch.expired,
            delete = false,
            replacePatch = true,
            reason = when {
                patch.expired -> "贴片已过期，只能更换新贴片"
                !online -> "蓝牙未连接，暂时不能对时"
                else -> "首次对时后才能读缓存、上传或删除"
            })
    }
    return CgmCommandAvailability(
        read = online,
        upload = true,
        syncTime = online && !patch.expired && !patch.overLimit,
        delete = online,
        replacePatch = true,
        reason = when {
            !online -> "蓝牙已掉线，请点状态文字重连"
            patch.expired || patch.overLimit -> "贴片已到期或超过使用时长，不能再对时"
            else -> null
        })
}
