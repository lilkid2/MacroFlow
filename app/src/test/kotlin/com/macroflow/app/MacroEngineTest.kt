package com.macroflow.app

import com.macroflow.app.data.model.ActionType
import com.macroflow.app.data.model.ConstraintType
import com.macroflow.app.data.model.DefaultMacros
import com.macroflow.app.data.model.ExecutionLog
import com.macroflow.app.data.model.LogStatus
import com.macroflow.app.data.model.Macro
import com.macroflow.app.data.model.MacroAction
import com.macroflow.app.data.model.MacroConstraint
import com.macroflow.app.data.model.MacroJsonCodec
import com.macroflow.app.data.model.TriggerConfig
import com.macroflow.app.data.model.TriggerType
import com.macroflow.app.data.repository.MacroRepository
import com.macroflow.app.engine.MacroEngine
import com.macroflow.app.engine.SystemStateProvider
import com.macroflow.app.shizuku.PrivilegeStatus
import com.macroflow.app.shizuku.ShellExecutor
import com.macroflow.app.shizuku.ShellMode
import com.macroflow.app.shizuku.ShellResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MacroEngineTest {

    private class FakeMacroRepository : MacroRepository {
        private var nextId = 1L
        private val macrosState = MutableStateFlow<List<Macro>>(emptyList())
        private val logsState = MutableStateFlow<List<ExecutionLog>>(emptyList())

        override fun observeMacros(): Flow<List<Macro>> = macrosState
        override fun observeLogs(limit: Int): Flow<List<ExecutionLog>> = logsState

        override suspend fun ensureDefaultMacrosSeeded() {
            if (macrosState.value.isEmpty()) {
                saveMacro(DefaultMacros.androidAutoHeadUnit(now = 1000L))
            }
        }

        override suspend fun getAllMacros(): List<Macro> = macrosState.value

        override suspend fun getMacroById(id: Long): Macro? =
            macrosState.value.firstOrNull { it.id == id }

        override suspend fun getMacroByTileSlot(slot: Int): Macro? =
            macrosState.value.firstOrNull {
                it.trigger.type == TriggerType.QS_TILE_TOGGLE && it.trigger.tileSlot == slot
            }

        override suspend fun saveMacro(macro: Macro): Long {
            val id = if (macro.id == 0L) nextId++ else macro.id
            val saved = macro.copy(id = id)
            macrosState.value = macrosState.value.filterNot { it.id == id } + saved
            return id
        }

        override suspend fun assignMacroToTileSlot(macroId: Long, slot: Int) {
            val target = getMacroById(macroId) ?: return
            saveMacro(target.copy(trigger = target.trigger.copy(type = TriggerType.QS_TILE_TOGGLE, tileSlot = slot)))
        }

        override suspend fun updateActiveState(macroId: Long, active: Boolean) {
            macrosState.value = macrosState.value.map {
                if (it.id == macroId) it.copy(isActiveState = active) else it
            }
        }

        override suspend fun updateEnabled(macroId: Long, enabled: Boolean) {
            macrosState.value = macrosState.value.map {
                if (it.id == macroId) it.copy(enabled = enabled) else it
            }
        }

        override suspend fun deleteMacro(macroId: Long) {
            macrosState.value = macrosState.value.filterNot { it.id == macroId }
        }

        override suspend fun appendLog(log: ExecutionLog): Long {
            val saved = log.copy(id = (logsState.value.size + 1).toLong())
            logsState.value = listOf(saved) + logsState.value
            return saved.id
        }

        override suspend fun clearLogs() {
            logsState.value = emptyList()
        }

        fun logs(): List<ExecutionLog> = logsState.value
    }

    private class FakeShellExecutor(
        private var currentStatus: PrivilegeStatus = PrivilegeStatus(
            shizukuRunning = true,
            shizukuPermissionGranted = true,
            shizukuUid = 2000,
            shizukuVersion = 13,
            rootAvailable = false
        ),
        var nextResult: ShellResult = ShellResult(
            success = true,
            exitCode = 0,
            output = "Service started",
            backend = "Shizuku (UID 2000)"
        )
    ) : ShellExecutor {
        val executedCommands = mutableListOf<Pair<String, ShellMode>>()
        private val _status = MutableStateFlow(currentStatus)
        override val privilegeStatus: StateFlow<PrivilegeStatus> = _status.asStateFlow()

        override fun getStatus(): PrivilegeStatus = currentStatus
        override fun refreshStatus() {
            _status.value = currentStatus
        }
        override fun requestShizukuPermission(requestCode: Int) = Unit

        override suspend fun execute(command: String, mode: ShellMode): ShellResult {
            executedCommands += command to mode
            return nextResult
        }
    }

    private class FakeSystemStateProvider(
        private var batteryLevel: Int = 80,
        private var charging: Boolean = false,
        private var screenOn: Boolean = true
    ) : SystemStateProvider {
        val notifications = mutableListOf<Pair<String, String>>()
        override fun getBatteryPercent(): Int = batteryLevel
        override fun isCharging(): Boolean = charging
        override fun isScreenOn(): Boolean = screenOn
        override fun showNotification(title: String, message: String) {
            notifications += title to message
        }
    }

    @Test
    fun defaultSeededMacroContainsExactAndroidAutoCommandsOnSlot1() = runTest {
        val repo = FakeMacroRepository()
        repo.ensureDefaultMacrosSeeded()

        val macro = repo.getMacroByTileSlot(1)!!
        assertEquals("Android Auto Head Unit", macro.name)
        assertEquals("AA Head Unit", macro.tileLabel)
        assertEquals(TriggerType.QS_TILE_TOGGLE, macro.trigger.type)
        assertEquals(1, macro.trigger.tileSlot)
        assertEquals(1, macro.onActions.size)
        assertEquals(ActionType.SHIZUKU_SHELL, macro.onActions.first().type)
        assertEquals(
            "am start-foreground-service -W com.google.android.projection.gearhead/com.google.android.projection.gearhead.companion.DeveloperHeadUnitNetworkService",
            macro.onActions.first().command
        )
        assertEquals(1, macro.offActions.size)
        assertEquals(ActionType.SHIZUKU_SHELL, macro.offActions.first().type)
        assertEquals(
            "am stop-service com.google.android.projection.gearhead/com.google.android.projection.gearhead.companion.DeveloperHeadUnitNetworkService",
            macro.offActions.first().command
        )
    }

    @Test
    fun togglingTileOnThenOffRunsExactCommandsAndUpdatesState() = runTest {
        val repo = FakeMacroRepository()
        val shell = FakeShellExecutor()
        val refreshedSlots = mutableListOf<Int>()
        val engine = MacroEngine(
            repository = repo,
            shellExecutor = shell,
            systemStateProvider = FakeSystemStateProvider(),
            tileStateRefresher = { refreshedSlots += it }
        )

        val onReport = engine.executeTileSlot(1)
        assertTrue(onReport.success)
        assertEquals(LogStatus.SUCCESS, onReport.status)
        assertTrue(onReport.newActiveState)
        assertTrue(repo.getMacroByTileSlot(1)!!.isActiveState)
        assertEquals(
            DefaultMacros.AA_HEAD_UNIT_ON_COMMAND to ShellMode.SHIZUKU_ONLY,
            shell.executedCommands[0]
        )

        val offReport = engine.executeTileSlot(1)
        assertTrue(offReport.success)
        assertEquals(LogStatus.SUCCESS, offReport.status)
        assertFalse(offReport.newActiveState)
        assertFalse(repo.getMacroByTileSlot(1)!!.isActiveState)
        assertEquals(
            DefaultMacros.AA_HEAD_UNIT_OFF_COMMAND to ShellMode.SHIZUKU_ONLY,
            shell.executedCommands[1]
        )
        assertEquals(listOf(1, 1), refreshedSlots)
        assertEquals(2, repo.logs().size)
    }

    @Test
    fun shellFailureLogsFailedAndPreservesPreviousActiveState() = runTest {
        val repo = FakeMacroRepository()
        val shell = FakeShellExecutor(
            nextResult = ShellResult(
                success = false,
                exitCode = -100,
                output = "Shizuku service is not running.",
                backend = "Shizuku (Unavailable)"
            )
        )
        val engine = MacroEngine(
            repository = repo,
            shellExecutor = shell,
            systemStateProvider = FakeSystemStateProvider()
        )

        val report = engine.executeTileSlot(1, targetActive = true)
        assertFalse(report.success)
        assertEquals(LogStatus.FAILED, report.status)
        assertFalse(report.newActiveState)
        assertFalse(repo.getMacroByTileSlot(1)!!.isActiveState)
        assertEquals(LogStatus.FAILED, repo.logs().first().status)
        assertTrue(repo.logs().first().output.contains("Shizuku service is not running."))
    }

    @Test
    fun failedConstraintBlocksExecutionWithoutCallingShellExecutor() = runTest {
        val repo = FakeMacroRepository()
        val shell = FakeShellExecutor(
            currentStatus = PrivilegeStatus(
                shizukuRunning = false,
                shizukuPermissionGranted = false
            )
        )
        val system = FakeSystemStateProvider(batteryLevel = 10)
        val macroId = repo.saveMacro(
            DefaultMacros.androidAutoHeadUnit().copy(
                constraints = listOf(
                    MacroConstraint(type = ConstraintType.BATTERY_MIN, batteryMin = 25),
                    MacroConstraint(type = ConstraintType.SHIZUKU_READY)
                )
            )
        )
        val macro = repo.getMacroById(macroId)!!
        val engine = MacroEngine(repo, shell, system)

        val report = engine.executeMacro(macro, turnOn = true, triggerEvent = "TILE_1_ON")
        assertFalse(report.success)
        assertEquals(LogStatus.BLOCKED_BY_CONSTRAINT, report.status)
        assertFalse(report.newActiveState)
        assertTrue(shell.executedCommands.isEmpty())
        assertEquals(LogStatus.BLOCKED_BY_CONSTRAINT, repo.logs().first().status)
    }

    @Test
    fun macroJsonCodecRoundTripsTriggerActionsAndConstraints() {
        val trigger = TriggerConfig(
            type = TriggerType.BATTERY_LEVEL,
            tileSlot = 2,
            batteryThreshold = 30,
            batteryBelow = false,
            chargerConnected = false
        )
        val actions = listOf(
            MacroAction(
                id = "a1",
                type = ActionType.SHIZUKU_SHELL,
                command = "echo hello"
            ),
            MacroAction(
                id = "a2",
                type = ActionType.SHOW_NOTIFICATION,
                title = "Title",
                message = "Body"
            )
        )
        val constraints = listOf(
            MacroConstraint(
                id = "c1",
                type = ConstraintType.BATTERY_MIN,
                batteryMin = 20
            )
        )

        assertEquals(trigger, MacroJsonCodec.decodeTrigger(MacroJsonCodec.encodeTrigger(trigger)))
        assertEquals(actions, MacroJsonCodec.decodeActions(MacroJsonCodec.encodeActions(actions)))
        assertEquals(constraints, MacroJsonCodec.decodeConstraints(MacroJsonCodec.encodeConstraints(constraints)))
    }
}
