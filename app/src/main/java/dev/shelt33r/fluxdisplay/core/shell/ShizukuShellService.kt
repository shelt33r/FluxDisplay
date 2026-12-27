package dev.shelt33r.fluxdisplay.core.shell

import dev.shelt33r.fluxdisplay.IShizukuShellService
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.system.exitProcess

class ShizukuShellService : IShizukuShellService.Stub() {

    override fun exec(command: String): Array<String> {
        var process: Process? = null
        return try {
            process = ProcessBuilder("sh", "-c", command).start()
            process.outputStream.close()
            val stderrBuf = StringBuilder()
            val errThread = Thread {
                try {
                    stderrBuf.append(readStream(process.errorStream))
                } catch (_: Throwable) {
                }
            }.apply { start() }
            val stdout = readStream(process.inputStream)
            errThread.join(5000L)
            val exitCode = process.waitFor()
            arrayOf(exitCode.toString(), stdout, stderrBuf.toString())
        } catch (t: Throwable) {
            arrayOf("-1", "", t.message ?: t.javaClass.simpleName)
        } finally {
            process?.destroy()
        }
    }

    override fun startDetached(command: String): Int {
        var process: Process? = null
        return try {
            val escaped = command.replace("\"", "\\\"")
            val script = "nohup sh -c \"$escaped\" >/dev/null 2>&1 </dev/null & echo \$!"
            process = ProcessBuilder("sh", "-c", script).start()
            process.outputStream.close()
            val pidLine = readStream(process.inputStream).trim().lines().firstOrNull()?.trim()
            process.errorStream.close()
            process.waitFor()
            pidLine?.toIntOrNull() ?: -1
        } catch (_: Throwable) {
            -1
        } finally {
            process?.destroy()
        }
    }

    override fun destroy() {
        exitProcess(0)
    }

    private fun readStream(stream: java.io.InputStream): String {
        return BufferedReader(InputStreamReader(stream)).use { reader ->
            reader.readText().trimEnd('\r', '\n')
        }
    }
}
