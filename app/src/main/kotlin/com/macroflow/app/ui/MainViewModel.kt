package com.macroflow.app.ui

import android.app.Application
import android.app.StatusBarManager
import android.content.ComponentName
import android.graphics.drawable.Icon
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.macroflow.app.MacroFlowApp
import com.macroflow.app.R
import com.macroflow.app.data.model.ExecutionLog
import com.macroflow.app.data.model.Macro
import com.macroflow.app.data.model.TriggerType
import com.macroflow.app.engine.ExecutionReport
import com.macroflow.app.service.AaHeadUnitTileService
import com.macroflow.app.service.AutomationForegroundService
import com.macroflow.app.service.CustomMacroTileService
import com.macroflow.app.shizuku.PrivilegeStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.function.Consumer

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as MacroFlowApp
    private val container = app.container

    val privilegeStatus: StateFlow<PrivilegeStatus> = container.shellExecutor.privilegeStatus

    val macros: StateFlow<List<Macro>> = container.repository.observeMacros()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val logs: StateFlow<List<ExecutionLog>> = container.repository.observeLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val bgServiceRunning: StateFlow<Boolean> = AutomationForegroundService.isRunning

    private val _lastCommandResult = MutableStateFlow<ExecutionReport?>(null)
    val lastCommandResult: StateFlow<ExecutionReport?> = _lastCommandResult.asStateFlow()

    private val _uiMessage = MutableStateFlow<String?>(null)
    val uiMessage: StateFlow<String?> = _uiMessage.asStateFlow()

    private val _showLegacyTileGuide = MutableStateFlow<String?>(null)
    val showLegacyTileGuide: StateFlow<String?> = _showLegacyTileGuide.asStateFlow()

    private val _isExecuting = MutableStateFlow(false)
    val isExecuting: StateFlow<Boolean> = _isExecuting.asStateFlow()

    init {
        viewModelScope.launch {
            container.repository.ensureDefaultMacrosSeeded()
            container.shellExecutor.refreshStatus()
        }
    }

    fun requestShizukuPermission() {
        container.shellExecutor.requestShizukuPermission()
    }

    fun refreshPrivileges() {
        container.shellExecutor.refreshStatus()
    }

    fun runMacroOn(macro: Macro) {
        viewModelScope.launch {
            _isExecuting.value = true
            try {
                val report = container.macroEngine.executeMacro(
                    macro = macro,
                    turnOn = true,
                    triggerEvent = "MANUAL_ON"
                )
                _lastCommandResult.value = report
                _uiMessage.value = report.summary
            } finally {
                _isExecuting.value = false
            }
        }
    }

    fun runMacroOff(macro: Macro) {
        viewModelScope.launch {
            _isExecuting.value = true
            try {
                val report = container.macroEngine.executeMacro(
                    macro = macro,
                    turnOn = false,
                    triggerEvent = "MANUAL_OFF"
                )
                _lastCommandResult.value = report
                _uiMessage.value = report.summary
            } finally {
                _isExecuting.value = false
            }
        }
    }

    fun toggleMacroActive(macro: Macro) {
        if (macro.isActiveState) runMacroOff(macro) else runMacroOn(macro)
    }

    fun setMacroEnabled(macroId: Long, enabled: Boolean) {
        viewModelScope.launch {
            container.repository.updateEnabled(macroId, enabled)
            container.tileStateRefresher(1)
            container.tileStateRefresher(2)
        }
    }

    suspend fun getMacroById(id: Long): Macro? = container.repository.getMacroById(id)

    fun saveMacro(macro: Macro, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            container.repository.saveMacro(macro)
            container.tileStateRefresher(1)
            container.tileStateRefresher(2)
            _uiMessage.value = "Saved '${macro.name}'"
            onSaved()
        }
    }

    fun assignMacroToSlot(macroId: Long, slot: Int) {
        viewModelScope.launch {
            container.repository.assignMacroToTileSlot(macroId, slot)
            container.tileStateRefresher(1)
            container.tileStateRefresher(2)
            _uiMessage.value = "Assigned macro to Tile Slot $slot"
        }
    }

    fun deleteMacro(macroId: Long) {
        viewModelScope.launch {
            container.repository.deleteMacro(macroId)
            container.tileStateRefresher(1)
            container.tileStateRefresher(2)
            _uiMessage.value = "Macro deleted"
        }
    }

    fun clearLogs() {
        viewModelScope.launch {
            container.repository.clearLogs()
            _uiMessage.value = "Execution logs cleared"
        }
    }

    fun toggleBackgroundService(enable: Boolean) {
        if (enable) {
            val error = runCatching { AutomationForegroundService.start(app) }.exceptionOrNull()
            _uiMessage.value = if (error == null) {
                "Background trigger engine started"
            } else {
                "Unable to start background trigger engine: ${error.localizedMessage ?: "unknown error"}"
            }
        } else {
            AutomationForegroundService.stop(app)
            _uiMessage.value = "Background trigger engine stopped"
        }
    }

    fun updateAutoUsbTrigger(
        macro: Macro,
        enabled: Boolean,
        includeAcChargers: Boolean = macro.trigger.includeAcChargers
    ) {
        viewModelScope.launch {
            val updated = macro.copy(
                trigger = macro.trigger.copy(
                    autoTriggerOnUsb = enabled,
                    includeAcChargers = includeAcChargers
                ),
                updatedAt = System.currentTimeMillis()
            )
            container.repository.saveMacro(updated)
            container.tileStateRefresher(1)
            container.tileStateRefresher(2)

            val startError = if (enabled && !bgServiceRunning.value) {
                runCatching { AutomationForegroundService.start(app) }.exceptionOrNull()
            } else {
                null
            }

            _uiMessage.value = when {
                startError != null ->
                    "USB auto-toggle saved, but monitor failed to start: ${startError.localizedMessage ?: "unknown error"}"
                !enabled ->
                    "USB car auto-toggle disabled"
                macro.trigger.autoTriggerOnUsb && includeAcChargers != macro.trigger.includeAcChargers ->
                    if (includeAcChargers) {
                        "USB auto-toggle now also triggers on wall AC chargers"
                    } else {
                        "USB auto-toggle restricted to car / USB data connections"
                    }
                else ->
                    "USB car auto-toggle enabled"
            }
        }
    }

    fun ensureServiceRunningIfPreferred() {
        if (AutomationForegroundService.isBackgroundServiceEnabled(app) && !bgServiceRunning.value) {
            runCatching { AutomationForegroundService.start(app) }
        }
    }

    fun ensureUsbMonitoringIfEnabled() {
        ensureServiceRunningIfPreferred()
    }

    fun isUsbMonitoringActive(macro: Macro): Boolean {
        return macro.enabled &&
            (macro.trigger.autoTriggerOnUsb || macro.trigger.type == TriggerType.USB_CAR_TOGGLE) &&
            bgServiceRunning.value
    }

    fun requestAddTile(slot: Int) {
        val tileMacro = macros.value.firstOrNull {
            it.trigger.tileSlot == slot
        }
        val serviceClass = if (slot == 1) {
            AaHeadUnitTileService::class.java
        } else {
            CustomMacroTileService::class.java
        }
        val defaultLabel = if (slot == 1) {
            app.getString(R.string.tile_aa_head_unit)
        } else {
            app.getString(R.string.tile_custom_macro)
        }
        val label = tileMacro?.tileLabel?.ifBlank { tileMacro.name } ?: defaultLabel
        val iconRes = if (slot == 1) R.drawable.ic_tile_head_unit else R.drawable.ic_tile_macro

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val statusBarManager = app.getSystemService(StatusBarManager::class.java)
            if (statusBarManager == null) {
                _showLegacyTileGuide.value = label
                return
            }
            statusBarManager.requestAddTileService(
                ComponentName(app, serviceClass),
                label,
                Icon.createWithResource(app, iconRes),
                ContextCompat.getMainExecutor(app),
                Consumer { resultCode ->
                    _uiMessage.value = when (resultCode) {
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                            "Quick Settings tile '$label' added!"
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                            "Quick Settings tile '$label' is already added."
                        else ->
                            "Tile add cancelled. You can add '$label' manually from Quick Settings edit."
                    }
                }
            )
        } else {
            _showLegacyTileGuide.value = label
        }
    }

    fun dismissLegacyTileGuide() {
        _showLegacyTileGuide.value = null
    }

    fun clearUiMessage() {
        _uiMessage.value = null
    }
}
