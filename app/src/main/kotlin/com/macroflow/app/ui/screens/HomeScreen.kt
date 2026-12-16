package com.macroflow.app.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddToQueue
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Power
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.macroflow.app.data.model.ActionType
import com.macroflow.app.data.model.Macro
import com.macroflow.app.data.model.TriggerType
import com.macroflow.app.engine.ExecutionReport
import com.macroflow.app.shizuku.PrivilegeStatus
import com.macroflow.app.ui.theme.MacroAccentColors

@Composable
fun HomeScreen(
    privilegeStatus: PrivilegeStatus,
    macros: List<Macro>,
    bgServiceRunning: Boolean,
    lastReport: ExecutionReport?,
    isExecuting: Boolean,
    onRequestShizukuPermission: () -> Unit,
    onRefreshPrivileges: () -> Unit,
    onRunMacroOn: (Macro) -> Unit,
    onRunMacroOff: (Macro) -> Unit,
    onAddTile: (Int) -> Unit,
    onToggleBgService: (Boolean) -> Unit,
    onUpdateAutoUsb: (Macro, Boolean, Boolean) -> Unit,
    onEditMacro: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var pendingNotificationAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        pendingNotificationAction?.invoke()
        pendingNotificationAction = null
    }

    fun runWithNotificationPermission(action: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                pendingNotificationAction = action
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        action()
    }

    val slot1Macro = macros.firstOrNull {
        it.trigger.type == TriggerType.QS_TILE_TOGGLE && it.trigger.tileSlot == 1
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        ShizukuStatusCard(
            status = privilegeStatus,
            onRequestPermission = onRequestShizukuPermission,
            onRefresh = onRefreshPrivileges,
            onOpenShizuku = {
                val launchIntent = context.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
                if (launchIntent != null) {
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(launchIntent)
                }
            }
        )

        if (slot1Macro != null) {
            QuickTileControlCard(
                macro = slot1Macro,
                bgServiceRunning = bgServiceRunning,
                lastReport = lastReport,
                isExecuting = isExecuting,
                onStartClick = { onRunMacroOn(slot1Macro) },
                onStopClick = { onRunMacroOff(slot1Macro) },
                onAddTileClick = { onAddTile(1) },
                onToggleAutoUsb = { enabled ->
                    if (enabled && !bgServiceRunning) {
                        runWithNotificationPermission {
                            onUpdateAutoUsb(slot1Macro, true, slot1Macro.trigger.includeAcChargers)
                        }
                    } else {
                        onUpdateAutoUsb(slot1Macro, enabled, slot1Macro.trigger.includeAcChargers)
                    }
                },
                onToggleIncludeAcChargers = { includeAc ->
                    if (slot1Macro.trigger.autoTriggerOnUsb && !bgServiceRunning) {
                        runWithNotificationPermission {
                            onUpdateAutoUsb(slot1Macro, slot1Macro.trigger.autoTriggerOnUsb, includeAc)
                        }
                    } else {
                        onUpdateAutoUsb(slot1Macro, slot1Macro.trigger.autoTriggerOnUsb, includeAc)
                    }
                },
                onStartMonitorClick = {
                    runWithNotificationPermission { onToggleBgService(true) }
                },
                onEditClick = { onEditMacro(slot1Macro.id) }
            )
        }

        BackgroundEngineCard(
            running = bgServiceRunning,
            enabledMacroCount = macros.count { it.enabled },
            onToggle = { enable ->
                if (enable) {
                    runWithNotificationPermission { onToggleBgService(true) }
                } else {
                    onToggleBgService(false)
                }
            }
        )
    }
}

@Composable
private fun ShizukuStatusCard(
    status: PrivilegeStatus,
    onRequestPermission: () -> Unit,
    onRefresh: () -> Unit,
    onOpenShizuku: () -> Unit
) {
    val isReady = status.shizukuReady
    val containerColor = if (isReady) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (isReady) Icons.Default.CheckCircle else Icons.Default.Security,
                        contentDescription = null,
                        tint = if (isReady) MacroAccentColors.Constraint else MacroAccentColors.Warning
                    )
                    Column {
                        Text(
                            text = "Shizuku & Shell Privileges",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = when {
                                isReady -> "Connected • UID ${status.shizukuUid ?: "?"} (v${status.shizukuVersion ?: "?"})"
                                status.shizukuRunning -> "Shizuku running • Permission required"
                                else -> "Shizuku service not running"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                IconButton(onClick = onRefresh) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh status")
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill(
                    label = if (status.shizukuRunning) "Shizuku: Running" else "Shizuku: Stopped",
                    ok = status.shizukuRunning
                )
                StatusPill(
                    label = if (status.shizukuPermissionGranted) "Permission: Granted" else "Permission: Missing",
                    ok = status.shizukuPermissionGranted
                )
                StatusPill(
                    label = if (status.rootAvailable) "Root: Yes" else "Root: No",
                    ok = status.rootAvailable
                )
            }

            if (!isReady) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (status.shizukuRunning && !status.shizukuPermissionGranted) {
                        Button(
                            onClick = onRequestPermission,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Grant Shizuku Permission")
                        }
                    } else {
                        FilledTonalButton(
                            onClick = onOpenShizuku,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Open Shizuku App")
                        }
                        OutlinedButton(onClick = onRefresh) {
                            Text("Re-check")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickTileControlCard(
    macro: Macro,
    bgServiceRunning: Boolean,
    lastReport: ExecutionReport?,
    isExecuting: Boolean,
    onStartClick: () -> Unit,
    onStopClick: () -> Unit,
    onAddTileClick: () -> Unit,
    onToggleAutoUsb: (Boolean) -> Unit,
    onToggleIncludeAcChargers: (Boolean) -> Unit,
    onStartMonitorClick: () -> Unit,
    onEditClick: () -> Unit
) {
    val onCmd = macro.onActions.firstOrNull {
        it.type == ActionType.SHIZUKU_SHELL || it.type == ActionType.ROOT_SHELL || it.type == ActionType.AUTO_SHELL
    }?.command.orEmpty()
    val offCmd = macro.offActions.firstOrNull {
        it.type == ActionType.SHIZUKU_SHELL || it.type == ActionType.ROOT_SHELL || it.type == ActionType.AUTO_SHELL
    }?.command.orEmpty()

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(
                                if (macro.isActiveState) {
                                    MacroAccentColors.OnAction.copy(alpha = 0.2f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.DirectionsCar,
                            contentDescription = null,
                            tint = if (macro.isActiveState) {
                                MacroAccentColors.OnAction
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    Column {
                        Text(
                            text = macro.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Tile Slot 1 • ${if (macro.isActiveState) "State: RUNNING (ON)" else "State: STOPPED (OFF)"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (macro.isActiveState) {
                                MacroAccentColors.Constraint
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }

                OutlinedButton(onClick = onEditClick) {
                    Text("Edit")
                }
            }

            if (onCmd.isNotBlank()) {
                CommandPreviewBox(label = "ON (Tile Active)", command = onCmd, accent = MacroAccentColors.OnAction)
            }
            if (offCmd.isNotBlank()) {
                CommandPreviewBox(label = "OFF (Tile Inactive)", command = offCmd, accent = MacroAccentColors.OffAction)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onStartClick,
                    enabled = !isExecuting,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = MacroAccentColors.OnAction)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Start (ON)")
                }

                FilledTonalButton(
                    onClick = onStopClick,
                    enabled = !isExecuting,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Stop (OFF)")
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Usb,
                                contentDescription = null,
                                tint = if (macro.trigger.autoTriggerOnUsb) {
                                    MacroAccentColors.Trigger
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                            Column {
                                Text(
                                    text = "Auto-toggle on USB Car Connect",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Plug into car USB -> Start (ON) • Unplug -> Stop (OFF)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = macro.trigger.autoTriggerOnUsb,
                            onCheckedChange = onToggleAutoUsb
                        )
                    }

                    if (macro.trigger.autoTriggerOnUsb) {
                        FilterChip(
                            selected = macro.trigger.includeAcChargers,
                            onClick = { onToggleIncludeAcChargers(!macro.trigger.includeAcChargers) },
                            label = { Text("Also trigger on wall chargers") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Power,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            StatusPill(
                                label = if (bgServiceRunning) {
                                    "USB Monitor: Active"
                                } else {
                                    "USB Monitor: Not running"
                                },
                                ok = bgServiceRunning
                            )
                            if (!bgServiceRunning) {
                                FilledTonalButton(
                                    onClick = onStartMonitorClick,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                ) {
                                    Text("Start Monitor", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onAddTileClick,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.AddToQueue, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Add Quick Settings Tile")
            }

            if (lastReport != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (lastReport.success) {
                        MacroAccentColors.Constraint.copy(alpha = 0.12f)
                    } else {
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (lastReport.success) Icons.Default.CheckCircle else Icons.Default.Warning,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = if (lastReport.success) MacroAccentColors.Constraint else MaterialTheme.colorScheme.error
                            )
                            Text(
                                text = lastReport.summary,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (lastReport.output.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = lastReport.output,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 5
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommandPreviewBox(
    label: String,
    command: String,
    accent: androidx.compose.ui.graphics.Color
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = command,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun BackgroundEngineCard(
    running: Boolean,
    enabledMacroCount: Int,
    onToggle: (Boolean) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Background Trigger Engine",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (running) {
                        "Listening for car USB, battery & charger triggers ($enabledMacroCount active macros)"
                    } else {
                        "Required for car USB auto-toggle, battery & charger triggers (Quick Settings Tile works even when off)"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = running,
                onCheckedChange = onToggle
            )
        }
    }
}

@Composable
private fun StatusPill(label: String, ok: Boolean) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (ok) {
            MacroAccentColors.Constraint.copy(alpha = 0.16f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        }
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (ok) MacroAccentColors.Constraint else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}
