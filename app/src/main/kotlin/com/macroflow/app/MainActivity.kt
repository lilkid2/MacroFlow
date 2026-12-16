package com.macroflow.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.macroflow.app.ui.MainViewModel
import com.macroflow.app.ui.screens.HomeScreen
import com.macroflow.app.ui.screens.LogsScreen
import com.macroflow.app.ui.screens.MacroEditorScreen
import com.macroflow.app.ui.screens.MacrosScreen
import com.macroflow.app.ui.screens.TilesScreen
import com.macroflow.app.ui.theme.MacroFlowTheme

private sealed class BottomTab(val route: String, val label: String, val icon: ImageVector) {
    data object Home : BottomTab("home", "Home", Icons.Default.Home)
    data object Macros : BottomTab("macros", "Macros", Icons.Default.Bolt)
    data object Tiles : BottomTab("tiles", "Tiles", Icons.Default.Tune)
    data object Logs : BottomTab("logs", "Logs", Icons.Default.History)
}

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MacroFlowTheme {
                MacroFlowAppScaffold(viewModel = viewModel)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.ensureServiceRunningIfPreferred()
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPrivileges()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MacroFlowAppScaffold(viewModel: MainViewModel) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val privilegeStatus by viewModel.privilegeStatus.collectAsStateWithLifecycle()
    val macros by viewModel.macros.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val bgServiceRunning by viewModel.bgServiceRunning.collectAsStateWithLifecycle()
    val lastReport by viewModel.lastCommandResult.collectAsStateWithLifecycle()
    val isExecuting by viewModel.isExecuting.collectAsStateWithLifecycle()
    val uiMessage by viewModel.uiMessage.collectAsStateWithLifecycle()
    val legacyTileGuideLabel by viewModel.showLegacyTileGuide.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(uiMessage) {
        val message = uiMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.clearUiMessage()
    }

    val tabs = listOf(BottomTab.Home, BottomTab.Macros, BottomTab.Tiles, BottomTab.Logs)
    val showChrome = tabs.any { it.route == currentRoute }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (showChrome) {
                TopAppBar(title = { Text("MacroFlow") })
            }
        },
        bottomBar = {
            if (showChrome) {
                NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = {
                                if (currentRoute != tab.route) {
                                    navController.navigate(tab.route) {
                                        popUpTo(BottomTab.Home.route) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = BottomTab.Home.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(BottomTab.Home.route) {
                HomeScreen(
                    privilegeStatus = privilegeStatus,
                    macros = macros,
                    bgServiceRunning = bgServiceRunning,
                    lastReport = lastReport,
                    isExecuting = isExecuting,
                    onRequestShizukuPermission = viewModel::requestShizukuPermission,
                    onRefreshPrivileges = viewModel::refreshPrivileges,
                    onRunMacroOn = viewModel::runMacroOn,
                    onRunMacroOff = viewModel::runMacroOff,
                    onAddTile = viewModel::requestAddTile,
                    onToggleBgService = viewModel::toggleBackgroundService,
                    onUpdateAutoUsb = viewModel::updateAutoUsbTrigger,
                    onEditMacro = { id -> navController.navigate("macro_editor/$id") }
                )
            }

            composable(BottomTab.Macros.route) {
                MacrosScreen(
                    macros = macros,
                    onToggleEnabled = viewModel::setMacroEnabled,
                    onRunOn = viewModel::runMacroOn,
                    onRunOff = viewModel::runMacroOff,
                    onEditMacro = { id -> navController.navigate("macro_editor/$id") },
                    onCreateMacro = { navController.navigate("macro_editor/0") },
                    onDeleteMacro = viewModel::deleteMacro
                )
            }

            composable(BottomTab.Tiles.route) {
                TilesScreen(
                    macros = macros,
                    onToggleMacro = viewModel::toggleMacroActive,
                    onAssignMacroToSlot = viewModel::assignMacroToSlot,
                    onRequestAddTile = viewModel::requestAddTile
                )
            }

            composable(BottomTab.Logs.route) {
                LogsScreen(
                    logs = logs,
                    onClearLogs = viewModel::clearLogs
                )
            }

            composable(
                route = "macro_editor/{macroId}",
                arguments = listOf(navArgument("macroId") { type = NavType.LongType })
            ) { entry ->
                val macroId = entry.arguments?.getLong("macroId")?.takeIf { it > 0L }
                MacroEditorScreen(
                    macroId = macroId,
                    loadMacro = viewModel::getMacroById,
                    onSave = { updated ->
                        viewModel.saveMacro(updated) {
                            navController.popBackStack()
                        }
                    },
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }

    legacyTileGuideLabel?.let { tileLabel ->
        AlertDialog(
            onDismissRequest = viewModel::dismissLegacyTileGuide,
            title = { Text("Add Quick Settings Tile") },
            text = {
                Text(
                    "Swipe down twice from the top of your screen to expand Quick Settings, tap the Edit (pencil) icon, and drag '$tileLabel' into your active tiles."
                )
            },
            confirmButton = {
                TextButton(onClick = viewModel::dismissLegacyTileGuide) {
                    Text("Got it")
                }
            }
        )
    }
}
