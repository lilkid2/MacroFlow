package com.macroflow.app.shizuku

import android.content.Context
import androidx.annotation.Keep
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Privileged Shizuku UserService executed in a companion process (UID 2000 shell or UID 0 root).
 */
@Keep
class ShellUserService() : IShellUserService.Stub() {

    @Suppress("unused")
    constructor(@Suppress("UNUSED_PARAMETER") context: Context) : this()

    override fun execute(command: String?): String {
        val cmd = command?.trim().orEmpty()
        if (cmd.isEmpty()) {
            return "-1\nEmpty shell command"
        }

        return try {
            val process = ProcessBuilder("sh", "-c", cmd)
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
                    // Stream closed on process termination.
                }
            }.apply {
                isDaemon = true
                start()
            }

            val finished = process.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                readerThread.join(1_000)
                val partial = outputBuilder.toString().trim()
                val timeoutMsg = "Command timed out after ${COMMAND_TIMEOUT_SECONDS}s"
                return if (partial.isEmpty()) {
                    "-2\n$timeoutMsg"
                } else {
                    "-2\n$timeoutMsg\n$partial"
                }
            }

            readerThread.join(1_000)
            val exitCode = process.exitValue()
            "$exitCode\n${outputBuilder.toString().trim()}"
        } catch (t: Throwable) {
            "-1\n${t.javaClass.simpleName}: ${t.message ?: "Execution error"}"
        }
    }

    override fun destroy() {
        exitProcess(0)
    }

    private companion object {
        const val COMMAND_TIMEOUT_SECONDS = 30L
    }
}
