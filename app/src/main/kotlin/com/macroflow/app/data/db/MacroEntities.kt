package com.macroflow.app.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "macros")
data class MacroEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val description: String,
    val enabled: Boolean,
    val isActiveState: Boolean,
    val tileLabel: String,
    val tileSlot: Int?,
    val triggerJson: String,
    val onActionsJson: String,
    val offActionsJson: String,
    val constraintsJson: String,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(tableName = "execution_logs")
data class ExecutionLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val macroId: Long,
    val macroName: String,
    val timestamp: Long,
    val triggerEvent: String,
    val actionSummary: String,
    val status: String,
    val output: String,
    val durationMs: Long
)
