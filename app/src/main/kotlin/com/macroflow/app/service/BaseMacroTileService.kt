package com.macroflow.app.service

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.macroflow.app.MacroFlowApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

abstract class BaseMacroTileService(
    private val slot: Int,
    private val defaultLabel: String
) : TileService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onTileAdded() {
        super.onTileAdded()
        refreshTileFromState()
    }

    override fun onStartListening() {
        super.onStartListening()
        refreshTileFromState()
    }

    override fun onClick() {
        super.onClick()
        val app = applicationContext as? MacroFlowApp ?: return
        val container = app.container

        serviceScope.launch {
            container.repository.ensureDefaultMacrosSeeded()
            val macro = container.repository.getMacroByTileSlot(slot)
            if (macro == null) {
                withContext(Dispatchers.Main) {
                    updateTileUi(
                        label = defaultLabel,
                        state = Tile.STATE_UNAVAILABLE,
                        subtitle = "No macro"
                    )
                }
                return@launch
            }

            if (!macro.enabled) {
                withContext(Dispatchers.Main) {
                    updateTileUi(
                        label = macro.tileLabel.ifBlank { macro.name },
                        state = Tile.STATE_UNAVAILABLE,
                        subtitle = "Disabled"
                    )
                }
                return@launch
            }

            val nextActive = !macro.isActiveState
            val label = macro.tileLabel.ifBlank { macro.name }

            withContext(Dispatchers.Main) {
                updateTileUi(
                    label = label,
                    state = if (nextActive) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE,
                    subtitle = if (nextActive) "Starting…" else "Stopping…"
                )
            }

            val report = container.macroEngine.executeTileSlot(slot, targetActive = nextActive)
            val status = container.shellExecutor.getStatus()
            val subtitle = when {
                report.success -> if (report.newActiveState) "Running" else "Stopped"
                !status.shizukuRunning -> "Start Shizuku"
                !status.shizukuPermissionGranted -> "Grant Shizuku"
                else -> "Failed"
            }

            withContext(Dispatchers.Main) {
                updateTileUi(
                    label = label,
                    state = if (report.newActiveState) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE,
                    subtitle = subtitle
                )
            }
        }
    }

    private fun refreshTileFromState() {
        val app = applicationContext as? MacroFlowApp ?: return
        val container = app.container

        serviceScope.launch {
            container.repository.ensureDefaultMacrosSeeded()
            val macro = container.repository.getMacroByTileSlot(slot)
            val privilege = container.shellExecutor.getStatus()

            withContext(Dispatchers.Main) {
                if (macro == null) {
                    updateTileUi(
                        label = defaultLabel,
                        state = Tile.STATE_UNAVAILABLE,
                        subtitle = "No macro"
                    )
                } else if (!macro.enabled) {
                    updateTileUi(
                        label = macro.tileLabel.ifBlank { macro.name },
                        state = Tile.STATE_UNAVAILABLE,
                        subtitle = "Disabled"
                    )
                } else {
                    val subtitle = when {
                        !privilege.shizukuRunning -> "Shizuku off"
                        !privilege.shizukuPermissionGranted -> "Grant Shizuku"
                        macro.isActiveState -> "Running"
                        else -> "Stopped"
                    }
                    updateTileUi(
                        label = macro.tileLabel.ifBlank { macro.name },
                        state = if (macro.isActiveState) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE,
                        subtitle = subtitle
                    )
                }
            }
        }
    }

    private fun updateTileUi(label: String, state: Int, subtitle: String) {
        val tile = qsTile ?: return
        tile.label = label
        tile.state = state
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = subtitle
        }
        tile.updateTile()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }
}
