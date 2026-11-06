package com.biosensor.migratedev.port.adapter.localport.sql

import android.content.Context
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.biosensor.migratedev.database.DeviceBindingQueries
import com.biosensor.migratedev.database.LocalDatabase
import com.biosensor.migratedev.database.PatchUseQueries
import com.biosensor.migratedev.database.SensorPatchQueries
import com.biosensor.migratedev.port.adapter.localport.SqlStore

class SqliteStore internal constructor(
    private val database: LocalDatabase,
) : SqlStore {

    override val deviceBinding: DeviceBindingQueries = database.deviceBindingQueries
    override val sensorPatch: SensorPatchQueries = database.sensorPatchQueries
    override val patchUse: PatchUseQueries = database.patchUseQueries

    override fun <T> transaction(block: () -> T): T =
        database.transactionWithResult { block() }

    companion object {
        fun create(context: Context): SqlStore {
            val driver = AndroidSqliteDriver(
                schema = LocalDatabase.Schema,
                context = context.applicationContext,
                name = DATABASE_NAME,
            )
            return SqliteStore(LocalDatabase(driver))
        }

        private const val DATABASE_NAME = "migratedev.db"
    }
}
