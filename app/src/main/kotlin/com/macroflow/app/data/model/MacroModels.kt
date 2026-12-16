package com.macroflow.app.data.model

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.UUID

enum class TriggerType {
    QS_TILE_TOGGLE,
    USB_CAR_TOGGLE,
    MANUAL,
    BATTERY_LEVEL,
    CHARGER_STATE,
    BOOT_COMPLETED
}

data class TriggerConfig(
    val type: TriggerType = TriggerType.MANUAL,
    val tileSlot: Int = 1,
    val batteryThreshold: Int = 20,
    val batteryBelow: Boolean = true,
    val chargerConnected: Boolean = true,
    val autoTriggerOnUsb: Boolean = false,
    val includeAcChargers: Boolean = false
)

enum class ActionType {
    SHIZUKU_SHELL,
    ROOT_SHELL,
    AUTO_SHELL,
    SHOW_NOTIFICATION,
    DELAY
}

data class MacroAction(
    val id: String = UUID.randomUUID().toString(),
    val type: ActionType = ActionType.SHIZUKU_SHELL,
    val command: String = "",
    val title: String = "",
    val message: String = "",
    val delaySeconds: Int = 1
)

enum class ConstraintType {
    BATTERY_MIN,
    CHARGING_STATE,
    SCREEN_STATE,
    SHIZUKU_READY
}

data class MacroConstraint(
    val id: String = UUID.randomUUID().toString(),
    val type: ConstraintType = ConstraintType.SHIZUKU_READY,
    val batteryMin: Int = 15,
    val mustBeCharging: Boolean = true,
    val screenMustBeOn: Boolean = true
)

enum class LogStatus {
    SUCCESS,
    FAILED,
    BLOCKED_BY_CONSTRAINT
}

data class Macro(
    val id: Long = 0L,
    val name: String,
    val description: String = "",
    val enabled: Boolean = true,
    val isActiveState: Boolean = false,
    val tileLabel: String = "",
    val trigger: TriggerConfig = TriggerConfig(),
    val onActions: List<MacroAction> = emptyList(),
    val offActions: List<MacroAction> = emptyList(),
    val constraints: List<MacroConstraint> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class ExecutionLog(
    val id: Long = 0L,
    val macroId: Long,
    val macroName: String,
    val timestamp: Long,
    val triggerEvent: String,
    val actionSummary: String,
    val status: LogStatus,
    val output: String,
    val durationMs: Long
)

object DefaultMacros {
    const val AA_HEAD_UNIT_ON_COMMAND =
        "am start-foreground-service -W com.google.android.projection.gearhead/com.google.android.projection.gearhead.companion.DeveloperHeadUnitNetworkService"
    const val LEGACY_AA_HEAD_UNIT_OFF_COMMAND =
        "am stop-service com.google.android.projection.gearhead/com.google.android.projection.gearhead.companion.DeveloperHeadUnitNetworkService"
    const val AA_HEAD_UNIT_OFF_COMMAND =
        "am stop-service -n com.google.android.projection.gearhead/com.google.android.projection.gearhead.companion.DeveloperHeadUnitNetworkService || am force-stop com.google.android.projection.gearhead"

    fun androidAutoHeadUnit(now: Long = System.currentTimeMillis()): Macro = Macro(
        id = 0L,
        name = "Android Auto Head Unit",
        description = "Starts and stops Android Auto Developer Head Unit Network Service via Shizuku from a Quick Settings Tile.",
        enabled = true,
        isActiveState = false,
        tileLabel = "AA Head Unit",
        trigger = TriggerConfig(
            type = TriggerType.QS_TILE_TOGGLE,
            tileSlot = 1,
            autoTriggerOnUsb = true,
            includeAcChargers = false
        ),
        onActions = listOf(
            MacroAction(
                id = "aa_on_shizuku",
                type = ActionType.SHIZUKU_SHELL,
                command = AA_HEAD_UNIT_ON_COMMAND
            )
        ),
        offActions = listOf(
            MacroAction(
                id = "aa_off_shizuku",
                type = ActionType.SHIZUKU_SHELL,
                command = AA_HEAD_UNIT_OFF_COMMAND
            )
        ),
        constraints = emptyList(),
        createdAt = now,
        updatedAt = now
    )
}

object MacroJsonCodec {
    private val gson = Gson()
    private val actionListType = object : TypeToken<List<MacroAction>>() {}.type
    private val constraintListType = object : TypeToken<List<MacroConstraint>>() {}.type

    fun encodeTrigger(trigger: TriggerConfig): String = gson.toJson(trigger)

    fun decodeTrigger(json: String): TriggerConfig =
        runCatching { gson.fromJson(json, TriggerConfig::class.java) }
            .getOrNull() ?: TriggerConfig()

    fun encodeActions(actions: List<MacroAction>): String = gson.toJson(actions)

    fun decodeActions(json: String): List<MacroAction> =
        runCatching<List<MacroAction>?> { gson.fromJson(json, actionListType) }
            .getOrNull() ?: emptyList()

    fun encodeConstraints(constraints: List<MacroConstraint>): String = gson.toJson(constraints)

    fun decodeConstraints(json: String): List<MacroConstraint> =
        runCatching<List<MacroConstraint>?> { gson.fromJson(json, constraintListType) }
            .getOrNull() ?: emptyList()
}
