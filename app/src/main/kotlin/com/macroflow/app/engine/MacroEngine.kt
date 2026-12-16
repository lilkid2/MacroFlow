package com.macroflow.app.engine

import com.macroflow.app.data.model.ActionType
import com.macroflow.app.data.model.ConstraintType
import com.macroflow.app.data.model.ExecutionLog
import com.macroflow.app.data.model.LogStatus
import com.macroflow.app.data.model.Macro
import com.macroflow.app.data.model.MacroAction
import com.macroflow.app.data.model.MacroConstraint
import com.macroflow.app.data.model.TriggerType
import com.macroflow.app.data.repository.MacroRepository
import com.macroflow.app.shizuku.ShellExecutor
import com.macroflow.app.shizuku.ShellMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class ExecutionReport(
    val success: Boolean,
    val status: LogStatus,
    val summary: String,
    val output: String,
    val durationMs: Long,
    val newActiveState: Boolean
)

class MacroEngine(
    private val repository: MacroRepository,
    private val shellExecutor: ShellExecutor,
    private val systemStateProvider: SystemStateProvider,
    private val tileStateRefresher: (slot: Int) -> Unit = {}
) {
    private val executionMutex = Mutex()
    private val usbEventMutex = Mutex()

    suspend fun executeTileSlot(slot: Int, targetActive: Boolean? = null): ExecutionReport {
        repository.ensureDefaultMacrosSeeded()
        val macro = repository.getMacroByTileSlot(slot)
            ?: return ExecutionReport(
                success = false,
                status = LogStatus.FAILED,
                summary = "No macro assigned to Tile Slot $slot",
                output = "Assign a macro to Tile Slot $slot in MacroFlow -> Tiles.",
                durationMs = 0L,
                newActiveState = false
            )

        if (!macro.enabled) {
            return ExecutionReport(
                success = false,
                status = LogStatus.BLOCKED_BY_CONSTRAINT,
                summary = "Macro '${macro.name}' is disabled",
                output = "Enable '${macro.name}' in MacroFlow to run it from Quick Settings.",
                durationMs = 0L,
                newActiveState = macro.isActiveState
            )
        }

        val turnOn = targetActive ?: !macro.isActiveState
        val triggerEvent = if (turnOn) "TILE_${slot}_ON" else "TILE_${slot}_OFF"
        return executeMacro(macro, turnOn = turnOn, triggerEvent = triggerEvent)
    }

    suspend fun executeMacro(
        macro: Macro,
        turnOn: Boolean,
        triggerEvent: String
    ): ExecutionReport = executionMutex.withLock {
        val startedAt = System.currentTimeMillis()

        val constraintFailure = evaluateConstraints(macro.constraints)
        if (constraintFailure != null) {
            val duration = (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)
            repository.appendLog(
                ExecutionLog(
                    macroId = macro.id,
                    macroName = macro.name,
                    timestamp = startedAt,
                    triggerEvent = triggerEvent,
                    actionSummary = "Blocked by constraint",
                    status = LogStatus.BLOCKED_BY_CONSTRAINT,
                    output = constraintFailure,
                    durationMs = duration
                )
            )
            return@withLock ExecutionReport(
                success = false,
                status = LogStatus.BLOCKED_BY_CONSTRAINT,
                summary = "Blocked: $constraintFailure",
                output = constraintFailure,
                durationMs = duration,
                newActiveState = macro.isActiveState
            )
        }

        val actions = if (turnOn) macro.onActions else macro.offActions
        if (actions.isEmpty()) {
            val directionLabel = if (turnOn) "ON" else "OFF"
            val message = "No $directionLabel actions configured for '${macro.name}'."
            val duration = (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)
            repository.appendLog(
                ExecutionLog(
                    macroId = macro.id,
                    macroName = macro.name,
                    timestamp = startedAt,
                    triggerEvent = triggerEvent,
                    actionSummary = "No $directionLabel actions",
                    status = LogStatus.FAILED,
                    output = message,
                    durationMs = duration
                )
            )
            return@withLock ExecutionReport(
                success = false,
                status = LogStatus.FAILED,
                summary = message,
                output = message,
                durationMs = duration,
                newActiveState = macro.isActiveState
            )
        }

        val outputs = mutableListOf<String>()
        val summaries = mutableListOf<String>()
        var allSucceeded = true

        for ((index, action) in actions.withIndex()) {
            val stepLabel = "#${index + 1} ${action.type.name}"
            when (action.type) {
                ActionType.SHIZUKU_SHELL,
                ActionType.ROOT_SHELL,
                ActionType.AUTO_SHELL -> {
                    val mode = when (action.type) {
                        ActionType.SHIZUKU_SHELL -> ShellMode.SHIZUKU_ONLY
                        ActionType.ROOT_SHELL -> ShellMode.ROOT_ONLY
                        ActionType.AUTO_SHELL -> ShellMode.SHIZUKU_WITH_ROOT_FALLBACK
                        ActionType.SHOW_NOTIFICATION,
                        ActionType.DELAY -> error("Unreachable")
                    }
                    val result = shellExecutor.execute(action.command, mode)
                    summaries += "${action.type.name} (exit ${result.exitCode})"
                    outputs += "[$stepLabel | ${result.backend} | exit=${result.exitCode}]\n$ ${action.command}\n${result.output}"
                    if (!result.success) {
                        allSucceeded = false
                        break
                    }
                }

                ActionType.SHOW_NOTIFICATION -> {
                    systemStateProvider.showNotification(action.title, action.message)
                    summaries += "Notification"
                    outputs += "[$stepLabel] Shown notification: ${action.title} - ${action.message}"
                }

                ActionType.DELAY -> {
                    val seconds = action.delaySeconds.coerceAtLeast(1)
                    delay(seconds * 1000L)
                    summaries += "Delay ${seconds}s"
                    outputs += "[$stepLabel] Delayed ${seconds}s"
                }
            }
        }

        val duration = (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)
        val combinedOutput = outputs.joinToString("\n\n")
        val actionSummary = summaries.joinToString(" -> ")
        val status = if (allSucceeded) LogStatus.SUCCESS else LogStatus.FAILED

        val newActiveState = if (allSucceeded) {
            if (macro.id != 0L) {
                repository.updateActiveState(macro.id, turnOn)
            }
            if (macro.trigger.type == TriggerType.QS_TILE_TOGGLE) {
                tileStateRefresher(macro.trigger.tileSlot)
            }
            turnOn
        } else {
            if (macro.trigger.type == TriggerType.QS_TILE_TOGGLE) {
                tileStateRefresher(macro.trigger.tileSlot)
            }
            macro.isActiveState
        }

        repository.appendLog(
            ExecutionLog(
                macroId = macro.id,
                macroName = macro.name,
                timestamp = startedAt,
                triggerEvent = triggerEvent,
                actionSummary = actionSummary,
                status = status,
                output = combinedOutput,
                durationMs = duration
            )
        )

        val summaryText = if (allSucceeded) {
            "${macro.name}: ${if (turnOn) "Started (ON)" else "Stopped (OFF)"} in ${duration}ms"
        } else {
            "${macro.name} failed: ${outputs.lastOrNull()?.lineSequence()?.lastOrNull() ?: "Unknown error"}"
        }

        return@withLock ExecutionReport(
            success = allSucceeded,
            status = status,
            summary = summaryText,
            output = combinedOutput,
            durationMs = duration,
            newActiveState = newActiveState
        )
    }

    suspend fun handleUsbConnectionChanged(
        connected: Boolean,
        isUsbConnection: Boolean
    ) = usbEventMutex.withLock {
        repository.ensureDefaultMacrosSeeded()
        val macros = repository.getAllMacros().filter { macro ->
            macro.enabled && (
                macro.trigger.type == TriggerType.USB_CAR_TOGGLE ||
                    macro.trigger.autoTriggerOnUsb
                )
        }
        for (macro in macros) {
            if (connected) {
                if (!isUsbConnection && !macro.trigger.includeAcChargers) continue
                if (macro.isActiveState) continue
                executeMacro(
                    macro = macro,
                    turnOn = true,
                    triggerEvent = "USB_CAR_CONNECTED"
                )
            } else {
                if (!macro.isActiveState) continue
                executeMacro(
                    macro = macro,
                    turnOn = false,
                    triggerEvent = "USB_CAR_DISCONNECTED"
                )
            }
        }
    }

    suspend fun handleSystemTrigger(
        type: TriggerType,
        batteryPercent: Int? = null,
        isCharging: Boolean? = null
    ) {
        repository.ensureDefaultMacrosSeeded()
        val macros = repository.getAllMacros().filter { it.enabled && it.trigger.type == type }
        for (macro in macros) {
            val matches = when (type) {
                TriggerType.BATTERY_LEVEL -> {
                    val level = batteryPercent ?: systemStateProvider.getBatteryPercent()
                    if (macro.trigger.batteryBelow) {
                        level <= macro.trigger.batteryThreshold
                    } else {
                        level >= macro.trigger.batteryThreshold
                    }
                }
                TriggerType.CHARGER_STATE -> {
                    val charging = isCharging ?: systemStateProvider.isCharging()
                    charging == macro.trigger.chargerConnected
                }
                TriggerType.BOOT_COMPLETED -> true
                else -> false
            }
            if (matches) {
                executeMacro(macro, turnOn = true, triggerEvent = type.name)
            }
        }
    }

    private fun evaluateConstraints(constraints: List<MacroConstraint>): String? {
        for (constraint in constraints) {
            when (constraint.type) {
                ConstraintType.BATTERY_MIN -> {
                    val level = systemStateProvider.getBatteryPercent()
                    if (level < constraint.batteryMin) {
                        return "Battery is $level%, requires >= ${constraint.batteryMin}%"
                    }
                }
                ConstraintType.CHARGING_STATE -> {
                    val charging = systemStateProvider.isCharging()
                    if (charging != constraint.mustBeCharging) {
                        return if (constraint.mustBeCharging) {
                            "Device must be charging"
                        } else {
                            "Device must not be charging"
                        }
                    }
                }
                ConstraintType.SCREEN_STATE -> {
                    val screenOn = systemStateProvider.isScreenOn()
                    if (screenOn != constraint.screenMustBeOn) {
                        return if (constraint.screenMustBeOn) {
                            "Screen must be ON"
                        } else {
                            "Screen must be OFF"
                        }
                    }
                }
                ConstraintType.SHIZUKU_READY -> {
                    val status = shellExecutor.getStatus()
                    if (!status.shizukuRunning) {
                        return "Shizuku service is not running"
                    }
                    if (!status.shizukuPermissionGranted) {
                        return "Shizuku permission is not granted"
                    }
                }
            }
        }
        return null
    }
}
