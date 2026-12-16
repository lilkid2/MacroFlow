package com.macroflow.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddToQueue
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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

@Composable
fun TilesScreen(
    macros: List<Macro>,
    onToggleMacro: (Macro) -> Unit,
    onAssignMacroToSlot: (Long, Int) -> Unit,
    onRequestAddTile: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var slotPickerFor by remember { mutableStateOf<Int?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Quick Settings Tiles",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Bind macros to Android Quick Settings tiles so you can toggle shell automations directly from the status bar shade.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        listOf(1, 2).forEach { slot ->
            val assigned = macros.firstOrNull {
                it.trigger.type == TriggerType.QS_TILE_TOGGLE && it.trigger.tileSlot == slot
            }
            TileSlotCard(
                slot = slot,
                assignedMacro = assigned,
                onToggle = { if (assigned != null) onToggleMacro(assigned) },
                onPickMacro = { slotPickerFor = slot },
                onAddTile = { onRequestAddTile(slot) }
            )
        }
    }

    slotPickerFor?.let { slot ->
        AlertDialog(
            onDismissRequest = { slotPickerFor = null },
            title = { Text("Assign Macro to Tile Slot $slot") },
            text = {
                if (macros.isEmpty()) {
                    Text("Create a macro first in the Macros tab.")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        macros.forEach { macro ->
                            OutlinedButton(
                                onClick = {
                                    onAssignMacroToSlot(macro.id, slot)
                                    slotPickerFor = null
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(macro.name)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { slotPickerFor = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun TileSlotCard(
    slot: Int,
    assignedMacro: Macro?,
    onToggle: () -> Unit,
    onPickMacro: () -> Unit,
    onAddTile: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = if (slot == 1) "Tile Slot 1 (Primary)" else "Tile Slot 2 (Custom)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            if (assignedMacro != null) {
                Text(
                    text = "Assigned: ${assignedMacro.name}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "Label: '${assignedMacro.tileLabel.ifBlank { assignedMacro.name }}' • Current State: ${if (assignedMacro.isActiveState) "ON (Running)" else "OFF (Stopped)"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    text = "Unassigned — tap Change Macro to bind an automation.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (assignedMacro != null) {
                    Button(onClick = onToggle, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.TouchApp, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (assignedMacro.isActiveState) "Turn OFF" else "Turn ON")
                    }
                }
                OutlinedButton(onClick = onPickMacro, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.SwapHoriz, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Assign Macro")
                }
            }

            OutlinedButton(
                onClick = onAddTile,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.AddToQueue, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Add Slot $slot to Quick Settings")
            }
        }
    }
}
