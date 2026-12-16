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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.macroflow.app.data.model.ActionType
import com.macroflow.app.data.model.ConstraintType
import com.macroflow.app.data.model.Macro
import com.macroflow.app.data.model.MacroAction
import com.macroflow.app.data.model.MacroConstraint
import com.macroflow.app.data.model.TriggerConfig
import com.macroflow.app.data.model.TriggerType
import com.macroflow.app.ui.theme.MacroAccentColors
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MacroEditorScreen(
    macroId: Long?,
    loadMacro: suspend (Long) -> Macro?,
    onSave: (Macro) -> Unit,
    onBack: () -> Unit
) {
    var loaded by remember { mutableStateOf(macroId == null || macroId <= 0L) }
    var existingMacro by remember { mutableStateOf<Macro?>(null) }

    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var tileLabel by remember { mutableStateOf("") }
    var enabled by remember { mutableStateOf(true) }
    var trigger by remember { mutableStateOf(TriggerConfig(type = TriggerType.QS_TILE_TOGGLE, tileSlot = 2)) }
    val onActions = remember { mutableStateListOf<MacroAction>() }
    val offActions = remember { mutableStateListOf<MacroAction>() }
    val constraints = remember { mutableStateListOf<MacroConstraint>() }

    var editingActionTarget by remember { mutableStateOf<Pair<Boolean, MacroAction?>?>(null) }
    var showAddConstraintDialog by remember { mutableStateOf(false) }

    LaunchedEffect(macroId) {
        if (macroId != null && macroId > 0L) {
            val found = loadMacro(macroId)
            existingMacro = found
            if (found != null) {
                name = found.name
                description = found.description
                tileLabel = found.tileLabel
                enabled = found.enabled
                trigger = found.trigger
                onActions.clear()
                onActions.addAll(found.onActions)
                offActions.clear()
                offActions.addAll(found.offActions)
                constraints.clear()
                constraints.addAll(found.constraints)
            }
            loaded = true
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (existingMacro != null) "Edit Macro" else "New Macro") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            val finalName = name.trim().ifBlank { "Untitled Macro" }
                            val base = existingMacro
                            onSave(
                                Macro(
                                    id = base?.id ?: 0L,
                                    name = finalName,
                                    description = description.trim(),
                                    enabled = enabled,
                                    isActiveState = base?.isActiveState ?: false,
                                    tileLabel = tileLabel.trim().ifBlank { finalName.take(18) },
                                    trigger = trigger,
                                    onActions = onActions.toList(),
                                    offActions = offActions.toList(),
                                    constraints = constraints.toList(),
                                    createdAt = base?.createdAt ?: System.currentTimeMillis(),
                                    updatedAt = System.currentTimeMillis()
                                )
                            )
                        }
                    ) {
                        Icon(Icons.Default.Check, contentDescription = "Save")
                    }
                }
            )
        }
    ) { innerPadding ->
        if (!loaded) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Loading macro...")
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Macro Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("Description (optional)") },
                modifier = Modifier.fillMaxWidth()
            )

            // TRIGGER SECTION
            EditorSectionCard(title = "Trigger", accent = MacroAccentColors.Trigger) {
                TriggerType.entries.forEach { type ->
                    val selected = trigger.type == type
                    FilterChip(
                        selected = selected,
                        onClick = { trigger = trigger.copy(type = type) },
                        label = { Text(triggerTypeLabel(type)) }
                    )
                }

                when (trigger.type) {
                    TriggerType.QS_TILE_TOGGLE -> {
                        Spacer(Modifier.height(8.dp))
                        Text("Quick Settings Tile Slot", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(1, 2).forEach { slot ->
                                FilterChip(
                                    selected = trigger.tileSlot == slot,
                                    onClick = { trigger = trigger.copy(tileSlot = slot) },
                                    label = { Text("Slot $slot") }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = tileLabel,
                            onValueChange = { tileLabel = it },
                            label = { Text("Quick Settings Tile Label") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        FilterChip(
                            selected = trigger.autoTriggerOnUsb,
                            onClick = {
                                trigger = trigger.copy(autoTriggerOnUsb = !trigger.autoTriggerOnUsb)
                            },
                            label = { Text("Also auto-toggle on USB connect/disconnect") }
                        )
                    }

                    TriggerType.BATTERY_LEVEL -> {
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = trigger.batteryBelow,
                                onClick = { trigger = trigger.copy(batteryBelow = true) },
                                label = { Text("Drops <= threshold") }
                            )
                            FilterChip(
                                selected = !trigger.batteryBelow,
                                onClick = { trigger = trigger.copy(batteryBelow = false) },
                                label = { Text("Rises >= threshold") }
                            )
                        }
                        OutlinedTextField(
                            value = trigger.batteryThreshold.toString(),
                            onValueChange = { raw ->
                                raw.toIntOrNull()?.let { v ->
                                    trigger = trigger.copy(batteryThreshold = v.coerceIn(1, 100))
                                }
                            },
                            label = { Text("Battery % (1-100)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    TriggerType.CHARGER_STATE -> {
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = trigger.chargerConnected,
                                onClick = { trigger = trigger.copy(chargerConnected = true) },
                                label = { Text("Charger Connected") }
                            )
                            FilterChip(
                                selected = !trigger.chargerConnected,
                                onClick = { trigger = trigger.copy(chargerConnected = false) },
                                label = { Text("Charger Disconnected") }
                            )
                        }
                    }

                    else -> Unit
                }

                if (trigger.type == TriggerType.USB_CAR_TOGGLE || trigger.autoTriggerOnUsb) {
                    FilterChip(
                        selected = trigger.includeAcChargers,
                        onClick = {
                            trigger = trigger.copy(includeAcChargers = !trigger.includeAcChargers)
                        },
                        label = { Text("Include wall AC chargers (not just USB data)") }
                    )
                }
            }

            val isToggleTrigger = trigger.type == TriggerType.QS_TILE_TOGGLE ||
                trigger.type == TriggerType.USB_CAR_TOGGLE

            // ON ACTIONS SECTION
            EditorSectionCard(
                title = if (isToggleTrigger) "ON Actions (Turned ON / Connected)" else "Actions",
                accent = MacroAccentColors.OnAction
            ) {
                ActionListEditor(
                    actions = onActions,
                    onAdd = { editingActionTarget = true to null },
                    onEdit = { editingActionTarget = true to it },
                    onDelete = { action -> onActions.removeAll { it.id == action.id } }
                )
            }

            // OFF ACTIONS SECTION
            if (isToggleTrigger) {
                EditorSectionCard(
                    title = "OFF Actions (Turned OFF / Disconnected)",
                    accent = MacroAccentColors.OffAction
                ) {
                    ActionListEditor(
                        actions = offActions,
                        onAdd = { editingActionTarget = false to null },
                        onEdit = { editingActionTarget = false to it },
                        onDelete = { action -> offActions.removeAll { it.id == action.id } }
                    )
                }
            }

            // CONSTRAINTS SECTION
            EditorSectionCard(title = "Constraints", accent = MacroAccentColors.Constraint) {
                if (constraints.isEmpty()) {
                    Text(
                        "No constraints — runs unconditionally.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    constraints.forEach { constraint ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(constraintDescription(constraint), style = MaterialTheme.typography.bodyMedium)
                                IconButton(onClick = { constraints.removeAll { it.id == constraint.id } }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Remove constraint")
                                }
                            }
                        }
                    }
                }
                OutlinedButton(
                    onClick = { showAddConstraintDialog = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Add Constraint")
                }
            }

            Button(
                onClick = {
                    val finalName = name.trim().ifBlank { "Untitled Macro" }
                    val base = existingMacro
                    onSave(
                        Macro(
                            id = base?.id ?: 0L,
                            name = finalName,
                            description = description.trim(),
                            enabled = enabled,
                            isActiveState = base?.isActiveState ?: false,
                            tileLabel = tileLabel.trim().ifBlank { finalName.take(18) },
                            trigger = trigger,
                            onActions = onActions.toList(),
                            offActions = offActions.toList(),
                            constraints = constraints.toList(),
                            createdAt = base?.createdAt ?: System.currentTimeMillis(),
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Save Macro")
            }
        }
    }

    editingActionTarget?.let { (isOnList, existingAction) ->
        ActionEditorDialog(
            initial = existingAction,
            onDismiss = { editingActionTarget = null },
            onConfirm = { savedAction ->
                val list = if (isOnList) onActions else offActions
                val idx = list.indexOfFirst { it.id == savedAction.id }
                if (idx >= 0) {
                    list[idx] = savedAction
                } else {
                    list.add(savedAction)
                }
                editingActionTarget = null
            }
        )
    }

    if (showAddConstraintDialog) {
        AddConstraintDialog(
            onDismiss = { showAddConstraintDialog = false },
            onAdd = { c ->
                constraints.add(c)
                showAddConstraintDialog = false
            }
        )
    }
}

@Composable
private fun EditorSectionCard(
    title: String,
    accent: Color,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = accent,
                fontWeight = FontWeight.Bold
            )
            content()
        }
    }
}

@Composable
private fun ActionListEditor(
    actions: List<MacroAction>,
    onAdd: () -> Unit,
    onEdit: (MacroAction) -> Unit,
    onDelete: (MacroAction) -> Unit
) {
    if (actions.isEmpty()) {
        Text(
            "No actions added yet.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    } else {
        actions.forEach { action ->
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surface,
                onClick = { onEdit(action) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = action.type.name,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        val detail = when (action.type) {
                            ActionType.SHIZUKU_SHELL,
                            ActionType.ROOT_SHELL,
                            ActionType.AUTO_SHELL -> action.command
                            ActionType.SHOW_NOTIFICATION -> "${action.title}: ${action.message}"
                            ActionType.DELAY -> "Wait ${action.delaySeconds}s"
                        }
                        Text(
                            text = detail,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            maxLines = 3
                        )
                    }
                    IconButton(onClick = { onDelete(action) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Remove action")
                    }
                }
            }
        }
    }

    OutlinedButton(onClick = onAdd, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Default.Add, contentDescription = null)
        Spacer(Modifier.width(6.dp))
        Text("Add Action")
    }
}

@Composable
private fun ActionEditorDialog(
    initial: MacroAction?,
    onDismiss: () -> Unit,
    onConfirm: (MacroAction) -> Unit
) {
    var type by remember { mutableStateOf(initial?.type ?: ActionType.SHIZUKU_SHELL) }
    var command by remember { mutableStateOf(initial?.command ?: "") }
    var title by remember { mutableStateOf(initial?.title ?: "MacroFlow") }
    var message by remember { mutableStateOf(initial?.message ?: "") }
    var delayText by remember { mutableStateOf((initial?.delaySeconds ?: 1).toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Action" else "Edit Action") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActionType.entries.forEach { entry ->
                    FilterChip(
                        selected = type == entry,
                        onClick = { type = entry },
                        label = { Text(entry.name) }
                    )
                }

                when (type) {
                    ActionType.SHIZUKU_SHELL,
                    ActionType.ROOT_SHELL,
                    ActionType.AUTO_SHELL -> {
                        OutlinedTextField(
                            value = command,
                            onValueChange = { command = it },
                            label = { Text("Shell Command") },
                            minLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    ActionType.SHOW_NOTIFICATION -> {
                        OutlinedTextField(
                            value = title,
                            onValueChange = { title = it },
                            label = { Text("Notification Title") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = message,
                            onValueChange = { message = it },
                            label = { Text("Notification Message") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    ActionType.DELAY -> {
                        OutlinedTextField(
                            value = delayText,
                            onValueChange = { delayText = it },
                            label = { Text("Delay (seconds)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(
                        MacroAction(
                            id = initial?.id ?: UUID.randomUUID().toString(),
                            type = type,
                            command = command.trim(),
                            title = title.trim(),
                            message = message.trim(),
                            delaySeconds = delayText.toIntOrNull()?.coerceAtLeast(1) ?: 1
                        )
                    )
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun AddConstraintDialog(
    onDismiss: () -> Unit,
    onAdd: (MacroConstraint) -> Unit
) {
    var selectedType by remember { mutableStateOf(ConstraintType.SHIZUKU_READY) }
    var batteryMin by remember { mutableIntStateOf(15) }
    var mustBeCharging by remember { mutableStateOf(true) }
    var screenMustBeOn by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Constraint") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ConstraintType.entries.forEach { type ->
                    FilterChip(
                        selected = selectedType == type,
                        onClick = { selectedType = type },
                        label = { Text(type.name) }
                    )
                }
                when (selectedType) {
                    ConstraintType.BATTERY_MIN -> {
                        OutlinedTextField(
                            value = batteryMin.toString(),
                            onValueChange = { raw ->
                                raw.toIntOrNull()?.let { batteryMin = it.coerceIn(1, 100) }
                            },
                            label = { Text("Minimum Battery %") },
                            singleLine = true
                        )
                    }
                    ConstraintType.CHARGING_STATE -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = mustBeCharging,
                                onClick = { mustBeCharging = true },
                                label = { Text("Charging") }
                            )
                            FilterChip(
                                selected = !mustBeCharging,
                                onClick = { mustBeCharging = false },
                                label = { Text("Not Charging") }
                            )
                        }
                    }
                    ConstraintType.SCREEN_STATE -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = screenMustBeOn,
                                onClick = { screenMustBeOn = true },
                                label = { Text("Screen ON") }
                            )
                            FilterChip(
                                selected = !screenMustBeOn,
                                onClick = { screenMustBeOn = false },
                                label = { Text("Screen OFF") }
                            )
                        }
                    }
                    ConstraintType.SHIZUKU_READY -> Unit
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onAdd(
                        MacroConstraint(
                            type = selectedType,
                            batteryMin = batteryMin,
                            mustBeCharging = mustBeCharging,
                            screenMustBeOn = screenMustBeOn
                        )
                    )
                }
            ) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun triggerTypeLabel(type: TriggerType): String = when (type) {
    TriggerType.QS_TILE_TOGGLE -> "Quick Settings Tile Toggle"
    TriggerType.USB_CAR_TOGGLE -> "USB Car Connect / Disconnect"
    TriggerType.MANUAL -> "Manual Run"
    TriggerType.BATTERY_LEVEL -> "Battery Level Threshold"
    TriggerType.CHARGER_STATE -> "Charger Connected / Disconnected"
    TriggerType.BOOT_COMPLETED -> "Device Boot Completed"
}

private fun constraintDescription(c: MacroConstraint): String = when (c.type) {
    ConstraintType.BATTERY_MIN -> "Battery >= ${c.batteryMin}%"
    ConstraintType.CHARGING_STATE -> if (c.mustBeCharging) "Device is charging" else "Device is on battery"
    ConstraintType.SCREEN_STATE -> if (c.screenMustBeOn) "Screen is ON" else "Screen is OFF"
    ConstraintType.SHIZUKU_READY -> "Shizuku running & permitted"
}
