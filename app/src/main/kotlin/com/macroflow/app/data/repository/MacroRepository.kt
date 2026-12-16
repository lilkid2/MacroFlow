package com.macroflow.app.data.repository

import com.macroflow.app.data.db.ExecutionLogDao
import com.macroflow.app.data.db.ExecutionLogEntity
import com.macroflow.app.data.db.MacroDao
import com.macroflow.app.data.db.MacroEntity
import com.macroflow.app.data.model.DefaultMacros
import com.macroflow.app.data.model.ExecutionLog
import com.macroflow.app.data.model.LogStatus
import com.macroflow.app.data.model.Macro
import com.macroflow.app.data.model.MacroJsonCodec
import com.macroflow.app.data.model.TriggerType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface MacroRepository {
    fun observeMacros(): Flow<List<Macro>>
    fun observeLogs(limit: Int = 200): Flow<List<ExecutionLog>>
    suspend fun ensureDefaultMacrosSeeded()
    suspend fun getAllMacros(): List<Macro>
    suspend fun getMacroById(id: Long): Macro?
    suspend fun getMacroByTileSlot(slot: Int): Macro?
    suspend fun saveMacro(macro: Macro): Long
    suspend fun assignMacroToTileSlot(macroId: Long, slot: Int)
    suspend fun updateActiveState(macroId: Long, active: Boolean)
    suspend fun updateEnabled(macroId: Long, enabled: Boolean)
    suspend fun deleteMacro(macroId: Long)
    suspend fun appendLog(log: ExecutionLog): Long
    suspend fun clearLogs()
}

class RoomMacroRepository(
    private val macroDao: MacroDao,
    private val logDao: ExecutionLogDao
) : MacroRepository {

    private val seedMutex = Mutex()

    override fun observeMacros(): Flow<List<Macro>> =
        macroDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override fun observeLogs(limit: Int): Flow<List<ExecutionLog>> =
        logDao.observeRecent(limit).map { entities -> entities.map { it.toDomain() } }

    override suspend fun ensureDefaultMacrosSeeded() {
        seedMutex.withLock {
            if (macroDao.count() == 0) {
                val defaultMacro = DefaultMacros.androidAutoHeadUnit()
                macroDao.upsert(defaultMacro.toEntity())
            } else {
                val now = System.currentTimeMillis()
                macroDao.getAll().map { it.toDomain() }.forEach { macro ->
                    var changed = false
                    val migratedOffActions = macro.offActions.map { action ->
                        if (action.command.trim() == DefaultMacros.LEGACY_AA_HEAD_UNIT_OFF_COMMAND) {
                            changed = true
                            action.copy(command = DefaultMacros.AA_HEAD_UNIT_OFF_COMMAND)
                        } else {
                            action
                        }
                    }
                    if (changed) {
                        macroDao.upsert(
                            macro.copy(
                                offActions = migratedOffActions,
                                updatedAt = now
                            ).toEntity()
                        )
                    }
                }
            }
        }
    }

    override suspend fun getAllMacros(): List<Macro> =
        macroDao.getAll().map { it.toDomain() }

    override suspend fun getMacroById(id: Long): Macro? =
        macroDao.getById(id)?.toDomain()

    override suspend fun getMacroByTileSlot(slot: Int): Macro? =
        macroDao.getByTileSlot(slot)?.toDomain()

    override suspend fun saveMacro(macro: Macro): Long {
        val now = System.currentTimeMillis()
        val normalizedSlot = if (macro.trigger.type == TriggerType.QS_TILE_TOGGLE) {
            macro.trigger.tileSlot.coerceIn(1, 2)
        } else {
            null
        }

        if (normalizedSlot != null) {
            detachExistingSlotOwner(slot = normalizedSlot, exceptMacroId = macro.id, now = now)
        }

        val updated = macro.copy(
            trigger = if (normalizedSlot != null) {
                macro.trigger.copy(tileSlot = normalizedSlot)
            } else {
                macro.trigger
            },
            createdAt = if (macro.id == 0L) now else macro.createdAt,
            updatedAt = now
        )
        return macroDao.upsert(updated.toEntity())
    }

    override suspend fun assignMacroToTileSlot(macroId: Long, slot: Int) {
        val normalizedSlot = slot.coerceIn(1, 2)
        val macro = macroDao.getById(macroId)?.toDomain() ?: return
        val now = System.currentTimeMillis()
        detachExistingSlotOwner(slot = normalizedSlot, exceptMacroId = macroId, now = now)
        val updated = macro.copy(
            trigger = macro.trigger.copy(type = TriggerType.QS_TILE_TOGGLE, tileSlot = normalizedSlot),
            tileLabel = macro.tileLabel.ifBlank { macro.name.take(18) },
            updatedAt = now
        )
        macroDao.upsert(updated.toEntity())
    }

    private suspend fun detachExistingSlotOwner(slot: Int, exceptMacroId: Long, now: Long) {
        val existing = macroDao.getByTileSlot(slot)?.toDomain() ?: return
        if (existing.id != exceptMacroId) {
            val detached = existing.copy(
                trigger = existing.trigger.copy(type = TriggerType.MANUAL),
                updatedAt = now
            )
            macroDao.upsert(detached.toEntity())
        }
    }

    override suspend fun updateActiveState(macroId: Long, active: Boolean) {
        macroDao.updateActiveState(macroId, active, System.currentTimeMillis())
    }

    override suspend fun updateEnabled(macroId: Long, enabled: Boolean) {
        macroDao.updateEnabled(macroId, enabled, System.currentTimeMillis())
    }

    override suspend fun deleteMacro(macroId: Long) {
        macroDao.deleteById(macroId)
    }

    override suspend fun appendLog(log: ExecutionLog): Long =
        logDao.insert(log.toEntity())

    override suspend fun clearLogs() {
        logDao.clearAll()
    }

    private fun MacroEntity.toDomain(): Macro {
        val decodedTrigger = MacroJsonCodec.decodeTrigger(triggerJson)
        return Macro(
            id = id,
            name = name,
            description = description,
            enabled = enabled,
            isActiveState = isActiveState,
            tileLabel = tileLabel,
            trigger = if (tileSlot != null && decodedTrigger.type == TriggerType.QS_TILE_TOGGLE) {
                decodedTrigger.copy(tileSlot = tileSlot)
            } else {
                decodedTrigger
            },
            onActions = MacroJsonCodec.decodeActions(onActionsJson),
            offActions = MacroJsonCodec.decodeActions(offActionsJson),
            constraints = MacroJsonCodec.decodeConstraints(constraintsJson),
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    private fun Macro.toEntity(): MacroEntity {
        val slot = if (trigger.type == TriggerType.QS_TILE_TOGGLE) {
            trigger.tileSlot.coerceIn(1, 2)
        } else {
            null
        }
        return MacroEntity(
            id = id,
            name = name,
            description = description,
            enabled = enabled,
            isActiveState = isActiveState,
            tileLabel = tileLabel,
            tileSlot = slot,
            triggerJson = MacroJsonCodec.encodeTrigger(trigger),
            onActionsJson = MacroJsonCodec.encodeActions(onActions),
            offActionsJson = MacroJsonCodec.encodeActions(offActions),
            constraintsJson = MacroJsonCodec.encodeConstraints(constraints),
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    private fun ExecutionLogEntity.toDomain(): ExecutionLog = ExecutionLog(
        id = id,
        macroId = macroId,
        macroName = macroName,
        timestamp = timestamp,
        triggerEvent = triggerEvent,
        actionSummary = actionSummary,
        status = runCatching { LogStatus.valueOf(status) }.getOrDefault(LogStatus.FAILED),
        output = output,
        durationMs = durationMs
    )

    private fun ExecutionLog.toEntity(): ExecutionLogEntity = ExecutionLogEntity(
        id = id,
        macroId = macroId,
        macroName = macroName,
        timestamp = timestamp,
        triggerEvent = triggerEvent,
        actionSummary = actionSummary,
        status = status.name,
        output = output,
        durationMs = durationMs
    )
}
