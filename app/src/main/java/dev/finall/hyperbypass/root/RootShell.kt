package dev.finall.hyperbypass.root

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.atomic.AtomicLong

data class ShellResult(
    val ok: Boolean,
    val stdout: String,
    val exitCode: Int
)

/**
 * Single persistent `su` session so foreground polling & sysfs reads do not fork `su` repeatedly.
 */
class RootShell {

    private val lock = Any()
    private val seq = AtomicLong(0L)
    private var process: Process? = null
    private var writer: BufferedWriter? = null
    private var reader: BufferedReader? = null

    fun isRootAvailable(): Boolean {
        val res = exec("id -u")
        return res.ok && res.stdout.trim() == "0"
    }

    fun exec(command: String, timeoutMs: Long = 8000L): ShellResult = synchronized(lock) {
        try {
            ensureStarted()
            val w = writer ?: return ShellResult(ok = false, stdout = "", exitCode = -1)
            val r = reader ?: return ShellResult(ok = false, stdout = "", exitCode = -1)
            val token = "__HB_DONE_${seq.incrementAndGet()}__"

            val completed = java.util.concurrent.atomic.AtomicBoolean(false)
            val timedOut = java.util.concurrent.atomic.AtomicBoolean(false)
            val watchdog = Thread({
                try {
                    Thread.sleep(timeoutMs)
                    if (!completed.get()) {
                        timedOut.set(true)
                        closeLocked()
                    }
                } catch (_: InterruptedException) {
                }
            }, "RootShell-watchdog").apply {
                isDaemon = true
                start()
            }

            try {
                w.write(command)
                w.newLine()
                w.write("printf '\\n%s:%d\\n' '$token' \$?")
                w.newLine()
                w.flush()

                val out = StringBuilder()
                var exitCode = -1
                while (true) {
                    val line = r.readLine() ?: throw IllegalStateException("su EOF")
                    if (line.startsWith("$token:")) {
                        exitCode = line.substringAfter(':').toIntOrNull() ?: -1
                        break
                    }
                    if (out.isNotEmpty()) out.append('\n')
                    out.append(line)
                }
                if (timedOut.get()) {
                    ShellResult(ok = false, stdout = "", exitCode = -1)
                } else {
                    ShellResult(ok = exitCode == 0, stdout = out.toString().trim(), exitCode = exitCode)
                }
            } catch (_: Exception) {
                closeLocked()
                ShellResult(ok = false, stdout = "", exitCode = -1)
            } finally {
                completed.set(true)
                watchdog.interrupt()
            }
        } catch (_: Exception) {
            closeLocked()
            ShellResult(ok = false, stdout = "", exitCode = -1)
        }
    }

    fun close() = synchronized(lock) {
        closeLocked()
    }

    private fun ensureStarted() {
        val p = process
        if (p != null && p.isAlive && writer != null && reader != null) return
        closeLocked()
        val started = ProcessBuilder("su")
            .redirectErrorStream(true)
            .start()
        process = started
        writer = BufferedWriter(OutputStreamWriter(started.outputStream))
        reader = BufferedReader(InputStreamReader(started.inputStream))
    }

    private fun closeLocked() {
        try {
            writer?.write("exit\n")
            writer?.flush()
        } catch (_: Exception) {
        }
        try {
            writer?.close()
        } catch (_: Exception) {
        }
        try {
            reader?.close()
        } catch (_: Exception) {
        }
        try {
            process?.destroy()
        } catch (_: Exception) {
        }
        writer = null
        reader = null
        process = null
    }
}
