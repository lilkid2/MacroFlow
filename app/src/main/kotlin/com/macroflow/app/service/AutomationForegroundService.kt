package com.macroflow.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.hardware.usb.UsbManager
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.macroflow.app.MacroFlowApp
import com.macroflow.app.MainActivity
import com.macroflow.app.R
import com.macroflow.app.data.model.TriggerType
import com.macroflow.app.engine.MacroEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AutomationForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lastBatteryLevel: Int? = null
    private var lastUsbCableState: Boolean? = null
    private var lastAnyPowerState: Boolean? = null
    private var receiverRegistered = false

    private val systemEventReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            val app = applicationContext as? MacroFlowApp ?: return
            val engine = app.container.macroEngine

            when (action) {
                ACTION_USB_STATE -> {
                    val connected = intent.getBooleanExtra(EXTRA_USB_CONNECTED, false)
                    val previousUsb = lastUsbCableState
                    if (connected) {
                        lastUsbCableState = true
                        if (previousUsb == false) {
                            dispatchUsbConnectionChanged(
                                engine = engine,
                                connected = true,
                                isUsbConnection = true
                            )
                        }
                    } else {
                        lastUsbCableState = false
                        if (previousUsb == true) {
                            dispatchUsbConnectionChanged(
                                engine = engine,
                                connected = false,
                                isUsbConnection = true
                            )
                        }
                    }
                }

                UsbManager.ACTION_USB_ACCESSORY_ATTACHED -> {
                    val previousUsb = lastUsbCableState
                    lastUsbCableState = true
                    if (previousUsb == false) {
                        dispatchUsbConnectionChanged(
                            engine = engine,
                            connected = true,
                            isUsbConnection = true
                        )
                    }
                }

                UsbManager.ACTION_USB_ACCESSORY_DETACHED -> {
                    val previousUsb = lastUsbCableState
                    lastUsbCableState = false
                    if (previousUsb == true) {
                        dispatchUsbConnectionChanged(
                            engine = engine,
                            connected = false,
                            isUsbConnection = true
                        )
                    }
                }

                Intent.ACTION_BATTERY_CHANGED -> {
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                    if (level >= 0 && scale > 0) {
                        val percent = (level * 100) / scale
                        if (percent != lastBatteryLevel) {
                            lastBatteryLevel = percent
                            serviceScope.launch {
                                engine.handleSystemTrigger(
                                    type = TriggerType.BATTERY_LEVEL,
                                    batteryPercent = percent
                                )
                            }
                        }
                    }

                    val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
                    val isUsbPlugged = (plugged and BatteryManager.BATTERY_PLUGGED_USB) != 0
                    val isNonUsbPlugged = (plugged and (
                        BatteryManager.BATTERY_PLUGGED_AC or BatteryManager.BATTERY_PLUGGED_WIRELESS
                        )) != 0
                    val isAnyPlugged = plugged != 0

                    val previousUsb = lastUsbCableState
                    val previousPower = lastAnyPowerState

                    if (isUsbPlugged) {
                        lastUsbCableState = true
                        lastAnyPowerState = true
                        if (previousUsb == false) {
                            dispatchUsbConnectionChanged(
                                engine = engine,
                                connected = true,
                                isUsbConnection = true
                            )
                        }
                    } else if (isNonUsbPlugged || isAnyPlugged) {
                        lastAnyPowerState = true
                        if (previousPower == false && lastUsbCableState != true) {
                            dispatchUsbConnectionChanged(
                                engine = engine,
                                connected = true,
                                isUsbConnection = false
                            )
                        }
                    } else {
                        lastAnyPowerState = false
                        if (previousPower == true) {
                            lastUsbCableState = false
                            dispatchUsbConnectionChanged(
                                engine = engine,
                                connected = false,
                                isUsbConnection = true
                            )
                        }
                    }
                }

                Intent.ACTION_POWER_CONNECTED -> {
                    serviceScope.launch {
                        engine.handleSystemTrigger(
                            type = TriggerType.CHARGER_STATE,
                            isCharging = true
                        )
                    }

                    val batterySticky = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    val plugged = batterySticky?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
                    val usbSticky = registerReceiver(null, IntentFilter(ACTION_USB_STATE))
                    val usbDataConnected = usbSticky?.getBooleanExtra(EXTRA_USB_CONNECTED, false) == true

                    val isUsb = usbDataConnected || (plugged and BatteryManager.BATTERY_PLUGGED_USB) != 0
                    val isNonUsb = (plugged and (
                        BatteryManager.BATTERY_PLUGGED_AC or BatteryManager.BATTERY_PLUGGED_WIRELESS
                        )) != 0

                    val previousUsb = lastUsbCableState
                    val previousPower = lastAnyPowerState

                    if (isUsb) {
                        lastUsbCableState = true
                        lastAnyPowerState = true
                        if (previousUsb == false) {
                            dispatchUsbConnectionChanged(
                                engine = engine,
                                connected = true,
                                isUsbConnection = true
                            )
                        }
                    } else if (isNonUsb) {
                        lastAnyPowerState = true
                        if (previousPower == false && lastUsbCableState != true) {
                            dispatchUsbConnectionChanged(
                                engine = engine,
                                connected = true,
                                isUsbConnection = false
                            )
                        }
                    }
                }

                Intent.ACTION_POWER_DISCONNECTED -> {
                    serviceScope.launch {
                        engine.handleSystemTrigger(
                            type = TriggerType.CHARGER_STATE,
                            isCharging = false
                        )
                    }

                    val wasConnected = lastUsbCableState == true || lastAnyPowerState == true
                    lastUsbCableState = false
                    lastAnyPowerState = false
                    if (wasConnected) {
                        dispatchUsbConnectionChanged(
                            engine = engine,
                            connected = false,
                            isUsbConnection = true
                        )
                    }
                }
            }
        }
    }

    private fun dispatchUsbConnectionChanged(
        engine: MacroEngine,
        connected: Boolean,
        isUsbConnection: Boolean
    ) {
        serviceScope.launch {
            engine.handleUsbConnectionChanged(
                connected = connected,
                isUsbConnection = isUsbConnection
            )
        }
    }

    private fun initializeConnectionStates() {
        val batterySticky = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val plugged = batterySticky?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val isBatteryUsb = (plugged and BatteryManager.BATTERY_PLUGGED_USB) != 0
        val isBatteryAnyPower = plugged != 0

        val usbSticky = registerReceiver(null, IntentFilter(ACTION_USB_STATE))
        val isUsbDataConnected = usbSticky?.getBooleanExtra(EXTRA_USB_CONNECTED, false) == true

        lastUsbCableState = isUsbDataConnected || isBatteryUsb
        lastAnyPowerState = isBatteryAnyPower
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        val notification = buildForegroundNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        initializeConnectionStates()

        val filter = IntentFilter().apply {
            addAction(ACTION_USB_STATE)
            addAction(UsbManager.ACTION_USB_ACCESSORY_ATTACHED)
            addAction(UsbManager.ACTION_USB_ACCESSORY_DETACHED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        ContextCompat.registerReceiver(
            this,
            systemEventReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        receiverRegistered = true
        _isRunning.value = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            setBackgroundServiceEnabled(this, false)
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        _isRunning.value = false
        if (receiverRegistered) {
            runCatching { unregisterReceiver(systemEventReceiver) }
            receiverRegistered = false
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannels() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val serviceChannel = NotificationChannel(
            SERVICE_CHANNEL_ID,
            "MacroFlow Trigger Engine",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps USB car connection, battery, power, and system automation triggers active"
        }
        manager.createNotificationChannel(serviceChannel)
    }

    private fun buildForegroundNotification(): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, AutomationForegroundService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, SERVICE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_macro)
            .setContentTitle("MacroFlow Engine Active")
            .setContentText("Monitoring USB car connection & device triggers")
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    companion object {
        const val SERVICE_CHANNEL_ID = "macroflow_service"
        const val NOTIFICATION_ID = 1001
        const val ACTION_STOP = "com.macroflow.app.ACTION_STOP_ENGINE"
        const val ACTION_USB_STATE = "android.hardware.usb.action.USB_STATE"
        private const val EXTRA_USB_CONNECTED = "connected"
        private const val PREFS_NAME = "macroflow_prefs"
        private const val KEY_BG_ENABLED = "bg_service_enabled"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun isBackgroundServiceEnabled(context: Context): Boolean {
            return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_BG_ENABLED, false)
        }

        fun setBackgroundServiceEnabled(context: Context, enabled: Boolean) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_BG_ENABLED, enabled)
                .apply()
        }

        fun start(context: Context) {
            setBackgroundServiceEnabled(context, true)
            val intent = Intent(context, AutomationForegroundService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            setBackgroundServiceEnabled(context, false)
            context.stopService(Intent(context, AutomationForegroundService::class.java))
        }
    }
}
