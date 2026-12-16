package com.macroflow.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.macroflow.app.MacroFlowApp
import com.macroflow.app.data.model.TriggerType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return

        if (AutomationForegroundService.isBackgroundServiceEnabled(context)) {
            runCatching { AutomationForegroundService.start(context) }
        }

        val app = context.applicationContext as? MacroFlowApp ?: return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                app.container.macroEngine.handleSystemTrigger(TriggerType.BOOT_COMPLETED)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
