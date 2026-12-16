package com.macroflow.app.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.DeadObjectException
import android.os.IBinder
import android.os.RemoteException
import com.macroflow.app.BuildConfig
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

enum class ShellMode {
    SHIZUKU_ONLY,
    ROOT_ONLY,
    SHIZUKU_WITH_ROOT_FALLBACK
}

data class ShellResult(
    val success: Boolean,
    val exitCode: Int,
    val output: String,
    val backend: String
)

data class PrivilegeStatus(
    val shizukuRunning: Boolean = false,
    val shizukuPermissionGranted: Boolean = false,
    val shizukuUid: Int? = null,
    val shizukuVersion: Int? = null,
    val rootAvailable: Boolean = false
) {
    val shizukuReady: Boolean
        get() = shizukuRunning && shizukuPermissionGranted
}

interface ShellExecutor {
    val privilegeStatus: StateFlow<PrivilegeStatus>

    fun getStatus(): PrivilegeStatus
    fun refreshStatus()
    fun requestShizukuPermission(requestCode: Int = DEFAULT_PERMISSION_REQUEST_CODE)
    suspend fun execute(command: String, mode: ShellMode): ShellResult

    companion object {
        const val DEFAULT_PERMISSION_REQUEST_CODE = 1001
    }
}

class AndroidShellExecutor(context: Context) : ShellExecutor {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val shizukuBindMutex = Mutex()

    @Volatile
    private var cachedUserService: IShellUserService? = null

    @Volatile
    private var cachedRootAvailable: Boolean = hasSuBinary()

    private val _privilegeStatus = MutableStateFlow(computeStatusSnapshot())
    override val privilegeStatus: StateFlow<PrivilegeStatus> = _privilegeStatus.asStateFlow()

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshStatus()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        cachedUserService = null
        refreshStatus()
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { _, _ ->
            refreshStatus()
        }

    init {
        try {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionResultListener)
        } catch (_: Throwable) {
            // Safe fallback in environments without Shizuku binder initialized yet.
        }
        refreshStatus()
    }

    override fun getStatus(): PrivilegeStatus {
        val snapshot = computeStatusSnapshot()
        _privilegeStatus.value = snapshot
        return snapshot
    }

    override fun refreshStatus() {
        _privilegeStatus.value = computeStatusSnapshot()
        scope.launch {
            cachedRootAvailable = checkRootAccess()
            _privilegeStatus.value = computeStatusSnapshot()
        }
    }

    override fun requestShizukuPermission(requestCode: Int) {
        try {
            if (!Shizuku.pingBinder()) {
                refreshStatus()
                return
            }
            if (Shizuku.isPreV11()) {
                refreshStatus()
                return
            }
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                Shizuku.requestPermission(requestCode)
            } else {
                refreshStatus()
            }
        } catch (_: Throwable) {
            refreshStatus()
        }
    }

    override suspend fun execute(command: String, mode: ShellMode): ShellResult {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) {
            return ShellResult(
                success = false,
                exitCode = -1,
                output = "Shell command is empty.",
                backend = "None"
            )
        }

        return when (mode) {
            ShellMode.SHIZUKU_ONLY -> executeViaShizuku(trimmed)
            ShellMode.ROOT_ONLY -> executeViaRoot(trimmed)
            ShellMode.SHIZUKU_WITH_ROOT_FALLBACK -> {
                val status = getStatus()
                if (status.shizukuReady) {
                    val shizukuResult = executeViaShizuku(trimmed)
                    if (shizukuResult.success) {
                        shizukuResult
                    } else if (shizukuResult.exitCode == CODE_SHIZUKU_UNAVAILABLE && checkRootAccess()) {
                        executeViaRoot(trimmed)
                    } else {
                        shizukuResult
                    }
                } else if (checkRootAccess()) {
                    executeViaRoot(trimmed)
                } else {
                    executeViaShizuku(trimmed)
                }
            }
        }
    }

    private suspend fun executeViaShizuku(command: String): ShellResult {
        val running = try {
            Shizuku.pingBinder()
        } catch (_: Throwable) {
            false
        }
        if (!running) {
            refreshStatus()
            return ShellResult(
                success = false,
                exitCode = CODE_SHIZUKU_UNAVAILABLE,
                output = "Shizuku service is not running. Open Shizuku and start it via Wireless Debugging or ADB.",
                backend = "Shizuku (Unavailable)"
            )
        }

        val isPreV11 = try {
            Shizuku.isPreV11()
        } catch (_: Throwable) {
            true
        }
        if (isPreV11) {
            return ShellResult(
                success = false,
                exitCode = CODE_SHIZUKU_UNAVAILABLE,
                output = "Shizuku API v11+ is required. Please update Shizuku.",
                backend = "Shizuku (Outdated)"
            )
        }

        val granted = try {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }
        if (!granted) {
            refreshStatus()
            return ShellResult(
                success = false,
                exitCode = CODE_SHIZUKU_UNAVAILABLE,
                output = "Shizuku permission not granted. Open MacroFlow and tap 'Grant Shizuku Permission'.",
                backend = "Shizuku (Permission Denied)"
            )
        }

        val uid = try {
            Shizuku.getUid()
        } catch (_: Throwable) {
            -1
        }
        val backendName = if (uid >= 0) "Shizuku (UID $uid)" else "Shizuku"

        return withContext(Dispatchers.IO) {
            try {
                val service = getOrBindUserService()
                    ?: return@withContext ShellResult(
                        success = false,
                        exitCode = CODE_SHIZUKU_UNAVAILABLE,
                        output = "Failed to bind Shizuku UserService.",
                        backend = backendName
                    )

                val rawResult = try {
                    service.execute(command)
                } catch (e: DeadObjectException) {
                    cachedUserService = null
                    val rebound = getOrBindUserService()
                    rebound?.execute(command)
                        ?: return@withContext ShellResult(
                            success = false,
                            exitCode = -1,
                            output = "Shizuku UserService binder died: ${e.message}",
                            backend = backendName
                        )
                } catch (e: RemoteException) {
                    cachedUserService = null
                    return@withContext ShellResult(
                        success = false,
                        exitCode = -1,
                        output = "Shizuku remote call failed: ${e.message}",
                        backend = backendName
                    )
                }

                parseUserServiceOutput(rawResult, backendName)
            } catch (t: Throwable) {
                ShellResult(
                    success = false,
                    exitCode = -1,
                    output = "Shizuku execution failed: ${t.message ?: t.javaClass.simpleName}",
                    backend = backendName
                )
            }
        }
    }

    private suspend fun getOrBindUserService(): IShellUserService? {
        return shizukuBindMutex.withLock {
            val existing = cachedUserService
            if (existing != null && existing.asBinder().pingBinder()) {
                return@withLock existing
            }
            cachedUserService = null

            val serviceArgs = Shizuku.UserServiceArgs(
                ComponentName(appContext.packageName, ShellUserService::class.java.name)
            )
                .daemon(false)
                .processNameSuffix("shizuku_shell")
                .debuggable(BuildConfig.DEBUG)
                .version(BuildConfig.VERSION_CODE)

            withTimeout(BIND_TIMEOUT_MS) {
                suspendCancellableCoroutine<IShellUserService?> { cont ->
                    var resumed = false
                    lateinit var connection: ServiceConnection
                    connection = object : ServiceConnection {
                        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                            if (resumed) return
                            resumed = true
                            val iface = if (service != null && service.pingBinder()) {
                                IShellUserService.Stub.asInterface(service)
                            } else {
                                null
                            }
                            cachedUserService = iface
                            if (cont.isActive) {
                                cont.resume(iface)
                            }
                        }

                        override fun onServiceDisconnected(name: ComponentName?) {
                            cachedUserService = null
                            if (!resumed && cont.isActive) {
                                resumed = true
                                cont.resume(null)
                            }
                        }
                    }

                    cont.invokeOnCancellation {
                        try {
                            Shizuku.unbindUserService(serviceArgs, connection, false)
                        } catch (_: Throwable) {
                            // Ignore unbind errors during cancellation.
                        }
                    }

                    try {
                        Shizuku.bindUserService(serviceArgs, connection)
                    } catch (t: Throwable) {
                        if (!resumed && cont.isActive) {
                            resumed = true
                            cont.resume(null)
                        }
                    }
                }
            }
        }
    }

    private suspend fun executeViaRoot(command: String): ShellResult = withContext(Dispatchers.IO) {
        try {
            val process = ProcessBuilder("su", "-c", command)
                .redirectErrorStream(true)
                .start()

            val outputBuilder = StringBuilder()
            val readerThread = Thread {
                try {
                    BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                        var line: String?
                        while (reader.readLine().also { line = it } != null) {
                            outputBuilder.append(line).append('\n')
                        }
                    }
                } catch (_: Throwable) {
                }
            }.apply {
                isDaemon = true
                start()
            }

            val finished = process.waitFor(ROOT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                readerThread.join(1_000)
                return@withContext ShellResult(
                    success = false,
                    exitCode = -2,
                    output = "Root command timed out after ${ROOT_TIMEOUT_SECONDS}s\n${outputBuilder.toString().trim()}".trim(),
                    backend = "Root (su)"
                )
            }

            readerThread.join(1_000)
            val exitCode = process.exitValue()
            val out = outputBuilder.toString().trim()
            ShellResult(
                success = exitCode == 0,
                exitCode = exitCode,
                output = if (out.isEmpty()) "(no output, exit code $exitCode)" else out,
                backend = "Root (su)"
            )
        } catch (t: Throwable) {
            ShellResult(
                success = false,
                exitCode = -1,
                output = "Root execution unavailable: ${t.message ?: t.javaClass.simpleName}",
                backend = "Root (su)"
            )
        }
    }

    private fun parseUserServiceOutput(raw: String?, backend: String): ShellResult {
        if (raw.isNullOrEmpty()) {
            return ShellResult(
                success = false,
                exitCode = -1,
                output = "Empty response from Shizuku UserService",
                backend = backend
            )
        }
        val newlineIdx = raw.indexOf('\n')
        val exitCode = if (newlineIdx >= 0) {
            raw.substring(0, newlineIdx).trim().toIntOrNull() ?: -1
        } else {
            raw.trim().toIntOrNull() ?: -1
        }
        val body = if (newlineIdx >= 0) raw.substring(newlineIdx + 1).trim() else ""
        return ShellResult(
            success = exitCode == 0,
            exitCode = exitCode,
            output = if (body.isEmpty()) "(no output, exit code $exitCode)" else body,
            backend = backend
        )
    }

    private fun computeStatusSnapshot(): PrivilegeStatus {
        val running = try {
            Shizuku.pingBinder()
        } catch (_: Throwable) {
            false
        }
        if (!running) {
            return PrivilegeStatus(
                shizukuRunning = false,
                shizukuPermissionGranted = false,
                shizukuUid = null,
                shizukuVersion = null,
                rootAvailable = cachedRootAvailable
            )
        }

        val version = try {
            Shizuku.getVersion()
        } catch (_: Throwable) {
            null
        }
        val uid = try {
            Shizuku.getUid()
        } catch (_: Throwable) {
            null
        }
        val granted = try {
            !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }

        return PrivilegeStatus(
            shizukuRunning = true,
            shizukuPermissionGranted = granted,
            shizukuUid = uid,
            shizukuVersion = version,
            rootAvailable = cachedRootAvailable
        )
    }

    private fun hasSuBinary(): Boolean {
        val paths = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su", "/magisk/.core/bin/su")
        return paths.any { File(it).exists() }
    }

    private fun checkRootAccess(): Boolean {
        if (!hasSuBinary()) return false
        return try {
            val process = ProcessBuilder("su", "-c", "id")
                .redirectErrorStream(true)
                .start()
            val finished = process.waitFor(3, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                false
            } else {
                process.exitValue() == 0
            }
        } catch (_: Throwable) {
            false
        }
    }

    private companion object {
        const val BIND_TIMEOUT_MS = 8_000L
        const val ROOT_TIMEOUT_SECONDS = 30L
        const val CODE_SHIZUKU_UNAVAILABLE = -100
    }
}
