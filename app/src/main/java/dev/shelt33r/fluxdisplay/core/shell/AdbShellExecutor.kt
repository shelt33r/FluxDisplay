package dev.shelt33r.fluxdisplay.core.shell

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyPair
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.util.concurrent.atomic.AtomicInteger

/**
 * Pure Kotlin local ADB TCP/IP client (127.0.0.1:5555 or Wireless Debugging port)
 * requiring neither Root nor Shizuku.
 */
class AdbShellExecutor(private val context: Context) {

    private val prefs by lazy { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private val ioMutex = Mutex()
    private val localIdCounter = AtomicInteger(1)

    @Volatile
    private var socket: Socket? = null
    @Volatile
    private var input: BufferedInputStream? = null
    @Volatile
    private var output: BufferedOutputStream? = null
    @Volatile
    private var connectedHost: String? = null
    @Volatile
    private var connectedPort: Int = DEFAULT_PORT
    @Volatile
    private var cachedKeyPair: KeyPair? = null

    fun lastPort(): Int = prefs.getInt(KEY_LAST_PORT, DEFAULT_PORT).coerceIn(1, 65535)

    fun isConnected(): Boolean {
        val s = socket ?: return false
        return s.isConnected && !s.isClosed
    }

    fun connectedEndpoint(): String? = if (isConnected() && connectedHost != null) {
        "$connectedHost:$connectedPort"
    } else {
        null
    }

    suspend fun connect(
        host: String = DEFAULT_HOST,
        port: Int = lastPort()
    ): Boolean = ioMutex.withLock {
        withContext(Dispatchers.IO) {
            connectInternal(host, port)
        }
    }

    suspend fun disconnect() = ioMutex.withLock {
        withContext(Dispatchers.IO) {
            closeInternal()
        }
    }

    suspend fun exec(command: String): ShellResult = ioMutex.withLock {
        withContext(Dispatchers.IO) {
            if (!isConnected()) {
                val reconnected = connectInternal(DEFAULT_HOST, lastPort())
                if (!reconnected) {
                    return@withContext ShellResult(-1, "", "ADB not connected")
                }
            }
            try {
                execInternal(command)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                closeInternal()
                ShellResult(-1, "", t.message ?: t.javaClass.simpleName)
            }
        }
    }

    suspend fun startDetachedAndGetPid(innerCommand: String): Int? {
        val escaped = innerCommand.replace("\"", "\\\"")
        val script = "nohup sh -c \"$escaped\" >/dev/null 2>&1 </dev/null & echo \$!"
        val res = exec(script)
        if (!res.isSuccess) return null
        return res.stdout.trim().lines().firstOrNull()?.trim()?.toIntOrNull()
    }

    private fun connectInternal(host: String, port: Int): Boolean {
        closeInternal()
        val safePort = port.coerceIn(1, 65535)
        var pendingSocket: Socket? = null
        try {
            val s = Socket()
            pendingSocket = s
            s.tcpNoDelay = true
            s.connect(InetSocketAddress(host, safePort), CONNECT_TIMEOUT_MS)
            s.soTimeout = AUTH_TIMEOUT_MS

            val inp = BufferedInputStream(s.getInputStream())
            val out = BufferedOutputStream(s.getOutputStream())

            val keyPair = cachedKeyPair ?: AdbCryptoHelper.loadOrCreateKeyPair(context.filesDir)
                .also { cachedKeyPair = it }

            sendMessage(out, A_CNXN, A_VERSION, MAX_DATA, "host::\u0000".toByteArray(Charsets.US_ASCII))

            var sentSignature = false
            var sentPublicKey = false

            while (true) {
                val msg = readMessage(inp)
                when (msg.command) {
                    A_CNXN -> {
                        s.soTimeout = READ_TIMEOUT_MS
                        socket = s
                        input = inp
                        output = out
                        connectedHost = host
                        connectedPort = safePort
                        prefs.edit().putInt(KEY_LAST_PORT, safePort).apply()
                        return true
                    }
                    A_AUTH -> {
                        if (msg.arg0 != AUTH_TOKEN) {
                            closeSocketQuietly(s)
                            return false
                        }
                        if (!sentSignature) {
                            val signature = AdbCryptoHelper.signAdbToken(
                                keyPair.private as RSAPrivateKey,
                                msg.payload
                            )
                            sendMessage(out, A_AUTH, AUTH_SIGNATURE, 0, signature)
                            sentSignature = true
                        } else if (!sentPublicKey) {
                            val pubKeyBytes = AdbCryptoHelper.encodeAdbPublicKey(
                                keyPair.public as RSAPublicKey
                            )
                            sendMessage(out, A_AUTH, AUTH_RSAPUBLICKEY, 0, pubKeyBytes)
                            sentPublicKey = true
                        } else {
                            closeSocketQuietly(s)
                            return false
                        }
                    }
                    else -> {
                        closeSocketQuietly(s)
                        return false
                    }
                }
            }
        } catch (_: Throwable) {
            pendingSocket?.let { closeSocketQuietly(it) }
            closeInternal()
            return false
        }
    }

    private fun execInternal(command: String): ShellResult {
        val inp = input ?: return ShellResult(-1, "", "ADB stream closed")
        val out = output ?: return ShellResult(-1, "", "ADB stream closed")

        val localId = localIdCounter.getAndIncrement()
        var remoteId = 0
        val wrapped = "shell:($command); printf '\\n$EXIT_MARKER%d\\n' \$?\u0000"
        sendMessage(out, A_OPEN, localId, 0, wrapped.toByteArray(Charsets.UTF_8))

        val buffer = ByteArrayOutputStream()
        while (true) {
            val msg = readMessage(inp)
            when (msg.command) {
                A_OKAY -> {
                    if (msg.arg1 == localId) {
                        remoteId = msg.arg0
                    }
                }
                A_WRTE -> {
                    if (msg.arg1 == localId) {
                        remoteId = msg.arg0
                        buffer.write(msg.payload)
                        sendMessage(out, A_OKAY, localId, remoteId, EMPTY_BYTES)
                    }
                }
                A_CLSE -> {
                    if (msg.arg1 == localId || msg.arg0 == remoteId) {
                        if (remoteId != 0) {
                            runCatching { sendMessage(out, A_CLSE, localId, remoteId, EMPTY_BYTES) }
                        }
                        break
                    }
                }
            }
        }

        val rawOutput = buffer.toString(Charsets.UTF_8.name())
        val markerIdx = rawOutput.lastIndexOf(EXIT_MARKER)
        return if (markerIdx >= 0) {
            val stdout = rawOutput.substring(0, markerIdx).trimEnd('\r', '\n')
            val codeStr = rawOutput.substring(markerIdx + EXIT_MARKER.length).trim().lines().firstOrNull()
            val exitCode = codeStr?.trim()?.toIntOrNull() ?: 0
            ShellResult(exitCode, stdout, "")
        } else {
            ShellResult(0, rawOutput.trimEnd('\r', '\n'), "")
        }
    }

    private fun sendMessage(
        out: BufferedOutputStream,
        command: Int,
        arg0: Int,
        arg1: Int,
        payload: ByteArray
    ) {
        val header = ByteBuffer.allocate(HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN)
        header.putInt(command)
        header.putInt(arg0)
        header.putInt(arg1)
        header.putInt(payload.size)
        header.putInt(checksum(payload))
        header.putInt(command xor -1)
        out.write(header.array())
        if (payload.isNotEmpty()) {
            out.write(payload)
        }
        out.flush()
    }

    private fun readMessage(inp: InputStream): AdbMessage {
        val headerBytes = readFully(inp, HEADER_SIZE)
        val header = ByteBuffer.wrap(headerBytes).order(ByteOrder.LITTLE_ENDIAN)
        val command = header.int
        val arg0 = header.int
        val arg1 = header.int
        val dataLength = header.int
        header.int // dataCheck
        header.int // magic
        if (dataLength < 0 || dataLength > MAX_DATA * 2) {
            throw IOException("Invalid ADB payload length: $dataLength")
        }
        val payload = if (dataLength > 0) readFully(inp, dataLength) else EMPTY_BYTES
        return AdbMessage(command, arg0, arg1, payload)
    }

    private fun readFully(inp: InputStream, length: Int): ByteArray {
        val result = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = inp.read(result, offset, length - offset)
            if (read < 0) throw EOFException("ADB socket closed unexpectedly")
            offset += read
        }
        return result
    }

    private fun checksum(payload: ByteArray): Int {
        var sum = 0
        for (b in payload) {
            sum += b.toInt() and 0xFF
        }
        return sum
    }

    private fun closeInternal() {
        socket?.let { closeSocketQuietly(it) }
        socket = null
        input = null
        output = null
        connectedHost = null
    }

    private fun closeSocketQuietly(s: Socket) {
        runCatching { s.close() }
    }

    private data class AdbMessage(
        val command: Int,
        val arg0: Int,
        val arg1: Int,
        val payload: ByteArray
    )

    companion object {
        const val DEFAULT_HOST = "127.0.0.1"
        const val DEFAULT_PORT = 5555

        private const val PREFS_NAME = "flux_adb_prefs"
        private const val KEY_LAST_PORT = "last_adb_port"

        private const val HEADER_SIZE = 24
        private const val CONNECT_TIMEOUT_MS = 3_000
        private const val AUTH_TIMEOUT_MS = 20_000
        private const val READ_TIMEOUT_MS = 12_000
        private const val MAX_DATA = 256 * 1024

        private const val A_VERSION = 0x01000000
        private const val A_CNXN = 0x4E584E43 // "CNXN"
        private const val A_AUTH = 0x48545541 // "AUTH"
        private const val A_OPEN = 0x4E45504F // "OPEN"
        private const val A_OKAY = 0x59414B4F // "OKAY"
        private const val A_CLSE = 0x45534C43 // "CLSE"
        private const val A_WRTE = 0x45545257 // "WRTE"

        private const val AUTH_TOKEN = 1
        private const val AUTH_SIGNATURE = 2
        private const val AUTH_RSAPUBLICKEY = 3

        private const val EXIT_MARKER = "__FLUX_EXIT:"
        private val EMPTY_BYTES = ByteArray(0)
    }
}
