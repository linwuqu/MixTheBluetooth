package com.biosensor.migratedev.port.cgm

import com.biosensor.migratedev.decisioncore.cgm.CgmReadEffect
import com.biosensor.migratedev.decisioncore.cgm.CgmReadEvent
import com.biosensor.migratedev.decisioncore.cgm.CgmShortEffect
import com.biosensor.migratedev.decisioncore.cgm.CgmShortEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import com.biosensor.migratedev.port.adapter.bluetoothport.BluetoothConnectionState
import java.time.LocalDate

interface CgmPort {
    fun execute(effect: CgmReadEffect): Flow<CgmReadEvent>

    fun execute(effect: CgmShortEffect): Flow<CgmShortEvent>

    fun observeConnectionState(): Flow<BluetoothConnectionState> =
        flowOf(BluetoothConnectionState.CONNECTED)
}

fun cgmDeviceKey(deviceId: String): String = deviceId.replace(':', '_')

internal fun cgmAccountDirectory(userId: String): String =
    "v1/${safeSegment(userId, "账号")}"

fun cgmDeviceDirectory(userId: String, deviceId: String): String =
    "${cgmAccountDirectory(userId)}/${safeSegment(cgmDeviceKey(deviceId), "设备号")}"

fun cgmDayPath(userId: String, deviceId: String, date: LocalDate): String =
    "${cgmDeviceDirectory(userId, deviceId)}/$date.txt"

private fun safeSegment(value: String, label: String): String {
    require(value.isNotBlank()) { "缺少$label，无法确定缓存路径" }
    require(value != "." && value != "..") { "$label 不能作为目录名: $value" }
    require('/' !in value && '\\' !in value) { "$label 含路径分隔符: $value" }
    return value
}
