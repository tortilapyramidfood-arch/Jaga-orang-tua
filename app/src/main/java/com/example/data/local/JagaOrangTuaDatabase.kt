package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        LocalProfileEntity::class,
        LocalRelationEntity::class,
        LocalFamilyUpdateEntity::class,
        OutboxEventEntity::class,
        LocalReminderEntity::class,
        LocalGuardianEntity::class,
        LocalSosEventEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class JagaOrangTuaDatabase : RoomDatabase() {
    abstract fun dao(): JagaOrangTuaDao

    companion object {
        @Volatile
        private var INSTANCE: JagaOrangTuaDatabase? = null

        fun getInstance(context: Context): JagaOrangTuaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    JagaOrangTuaDatabase::class.java,
                    "jaga_orang_tua_v09.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
