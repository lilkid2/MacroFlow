package com.macroflow.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [MacroEntity::class, ExecutionLogEntity::class],
    version = 1,
    exportSchema = false
)
abstract class MacroDatabase : RoomDatabase() {
    abstract fun macroDao(): MacroDao
    abstract fun executionLogDao(): ExecutionLogDao

    companion object {
        @Volatile
        private var instance: MacroDatabase? = null

        fun getInstance(context: Context): MacroDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    MacroDatabase::class.java,
                    "macroflow.db"
                ).build().also { instance = it }
            }
        }
    }
}
