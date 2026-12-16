package com.macroflow.app

import android.app.Application
import android.content.ComponentName
import android.service.quicksettings.TileService
import com.macroflow.app.data.db.MacroDatabase
import com.macroflow.app.data.repository.MacroRepository
import com.macroflow.app.data.repository.RoomMacroRepository
import com.macroflow.app.engine.AndroidSystemStateProvider
import com.macroflow.app.engine.MacroEngine
import com.macroflow.app.engine.SystemStateProvider
import com.macroflow.app.service.AaHeadUnitTileService
import com.macroflow.app.service.CustomMacroTileService
import com.macroflow.app.shizuku.AndroidShellExecutor
import com.macroflow.app.shizuku.ShellExecutor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
    val database: MacroDatabase = MacroDatabase.getInstance(application)
    val repository: MacroRepository = RoomMacroRepository(
        macroDao = database.macroDao(),
        logDao = database.executionLogDao()
    )
    val shellExecutor: ShellExecutor = AndroidShellExecutor(application)
    val systemStateProvider: SystemStateProvider = AndroidSystemStateProvider(application)

    val tileStateRefresher: (Int) -> Unit = { slot ->
        val tileClass = when (slot) {
            1 -> AaHeadUnitTileService::class.java
            2 -> CustomMacroTileService::class.java
            else -> null
        }
        if (tileClass != null) {
            runCatching {
                TileService.requestListeningState(
                    application,
                    ComponentName(application, tileClass)
                )
            }
        }
    }

    val macroEngine: MacroEngine = MacroEngine(
        repository = repository,
        shellExecutor = shellExecutor,
        systemStateProvider = systemStateProvider,
        tileStateRefresher = tileStateRefresher
    )
}

class MacroFlowApp : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        appScope.launch {
            container.repository.ensureDefaultMacrosSeeded()
            container.tileStateRefresher(1)
            container.tileStateRefresher(2)
        }
    }
}
