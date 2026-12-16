package com.macroflow.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.macroflow.app.data.model.Macro
import com.macroflow.app.data.model.TriggerType
import com.macroflow.app.ui.theme.MacroAccentColors

@Composable
fun MacrosScreen(
    macros: List<Macro>,
    onToggleEnabled: (Long, Boolean) -> Unit,
    onRunOn: (Macro) -> Unit,
    onRunOff: (Macro) -> Unit,
    onEditMacro: (Long) -> Unit,
    onCreateMacro: () -> Unit,
    onDeleteMacro: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingDelete by remember { mutableStateOf<Macro?>(null) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        floatingActionButton = {
            FloatingActionButton(onClick = onCreateMacro) {
                Icon(Icons.Default.Add, contentDescription = "Create Macro")
            }
        }
    ) { innerPadding ->
        if (macros.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("No macros configured yet.", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Tap + to build a Trigger -> Action -> Constraint automation.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(macros, key = { it.id }) { macro ->
                    MacroCard(
                        macro = macro,
                        onToggleEnabled = { onToggleEnabled(macro.id, it) },
                        onRunOn = { onRunOn(macro) },
                        onRunOff = { onRunOff(macro) },
                        onEdit = { onEditMacro(macro.id) },
                        onDelete = { pendingDelete = macro }
                    )
                }
                item { Spacer(Modifier.height(64.dp)) }
            }
        }
    }

    pendingDelete?.let { macro ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete Macro?") },
            text = { Text("Remove '${macro.name}' and its configuration?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteMacro(macro.id)
                        pendingDelete = null
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MacroCard(
    macro: Macro,
    onToggleEnabled: (Boolean) -> Unit,
    onRunOn: () -> Unit,
    onRunOff: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = macro.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (macro.description.isNotBlank()) {
                        Text(
                            text = macro.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Switch(checked = macro.enabled, onCheckedChange = onToggleEnabled)
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MacroBadge(
                    text = triggerBadgeText(macro),
                    color = MacroAccentColors.Trigger
                )
                if (macro.trigger.autoTriggerOnUsb && macro.trigger.type != TriggerType.USB_CAR_TOGGLE) {
                    MacroBadge(
                        text = "USB Auto",
                        color = MacroAccentColors.Trigger
                    )
                }
                MacroBadge(
                    text = "ON: ${macro.onActions.size} action(s)",
                    color = MacroAccentColors.OnAction
                )
                if (macro.offActions.isNotEmpty()) {
                    MacroBadge(
                        text = "OFF: ${macro.offActions.size} action(s)",
                        color = MacroAccentColors.OffAction
                    )
                }
                MacroBadge(
                    text = "${macro.constraints.size} constraint(s)",
                    color = MacroAccentColors.Constraint
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onRunOn) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (macro.offActions.isNotEmpty()) "Run ON" else "Run")
                    }
                    if (macro.offActions.isNotEmpty()) {
                        OutlinedButton(onClick = onRunOff) {
                            Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Run OFF")
                        }
                    }
                }

                Row {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit macro")
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete macro")
                    }
                }
            }
        }
    }
}

@Composable
private fun MacroBadge(text: String, color: androidx.compose.ui.graphics.Color) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.14f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

private fun triggerBadgeText(macro: Macro): String {
    return when (macro.trigger.type) {
        TriggerType.QS_TILE_TOGGLE -> "Quick Tile Slot ${macro.trigger.tileSlot}"
        TriggerType.USB_CAR_TOGGLE -> "USB Car Connect/Disconnect"
        TriggerType.MANUAL -> "Manual"
        TriggerType.BATTERY_LEVEL -> {
            val dir = if (macro.trigger.batteryBelow) "<=" else ">="
            "Battery $dir ${macro.trigger.batteryThreshold}%"
        }
        TriggerType.CHARGER_STATE -> {
            if (macro.trigger.chargerConnected) "Charger Connected" else "Charger Disconnected"
        }
        TriggerType.BOOT_COMPLETED -> "Device Boot"
    }
}
