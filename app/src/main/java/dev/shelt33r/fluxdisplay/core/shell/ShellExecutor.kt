package dev.shelt33r.fluxdisplay.core.shell

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.topjohnwu.superuser.Shell
import dev.shelt33r.fluxdisplay.BuildConfig
import dev.shelt33r.fluxdisplay.IShizukuShellService
import dev.shelt33r.fluxdisplay.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

class ShellExecutor(private val context: Context) {

    val adbExecutor = AdbShellExecutor(context)

    private val _privilegeState = MutableStateFlow(PrivilegeState())
    val privilegeState: StateFlow<PrivilegeState> = _privilegeState.asStateFlow()

    private val shizukuMutex = Mutex()
    @Volatile
    private var settingsPermissionsGranted = false
    @Volatile
    private var grantingSelfPermissions = false
    @Volatile
    private var shizukuService: IShizukuShellService? = null
    @Volatile
    private var pendingConnection: CompletableDeferred<IShizukuShellService?>? = null

    private val serviceArgs: Shizuku.UserServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(context.packageName, ShizukuShellService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("shell")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val shizukuConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val bound = if (service != null && service.pingBinder()) {
                IShizukuShellService.Stub.asInterface(service)
            } else {
                null
            }
            shizukuService = bound
            pendingConnection?.complete(bound)
            pendingConnection = null
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            shizukuService = null
            pendingConnection?.complete(null)
            pendingConnection = null
        }
    }

    private val permissionListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == SHIZUKU_REQUEST_CODE &&
                grantResult == PackageManager.PERMISSION_GRANTED
            ) {
                updateStateFromProbe()
            } else if (requestCode == SHIZUKU_REQUEST_CODE) {
                _privilegeState.value = _privilegeState.value.copy(
                    shizukuPermissionGranted = false,
                    statusDetailRes = R.string.privilege_shizuku_denied
                )
            }
        }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        updateStateFromProbe()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        shizukuService = null
        pendingConnection?.complete(null)
        pendingConnection = null
        updateStateFromProbe()
    }

    init {
        runCatching {
            Shizuku.addRequestPermissionResultListener(permissionListener)
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
        }
    }

    fun lastAdbPort(): Int = adbExecutor.lastPort()

    suspend fun refreshPrivileges(): PrivilegeState = withContext(Dispatchers.IO) {
        val rootGranted = checkRootAccess()
        val shizukuRunning = isShizukuBinderAlive()
        val shizukuGranted = shizukuRunning && isShizukuPermissionGranted()
        val adbConnected = adbExecutor.isConnected()
        val writeSecureGranted = hasWriteSecureSettings()

        val mode = when {
            rootGranted -> PrivilegeMode.ROOT
            shizukuGranted -> PrivilegeMode.SHIZUKU
            adbConnected -> PrivilegeMode.ADB_LOCAL
            writeSecureGranted -> PrivilegeMode.WRITE_SECURE_ONLY
            else -> PrivilegeMode.NONE
        }

        val detailRes = when (mode) {
            PrivilegeMode.ROOT -> R.string.privilege_root_active
            PrivilegeMode.SHIZUKU -> R.string.privilege_shizuku_active
            PrivilegeMode.ADB_LOCAL -> R.string.privilege_adb_active
            PrivilegeMode.WRITE_SECURE_ONLY -> R.string.privilege_secure_only_active
            PrivilegeMode.NONE -> when {
                shizukuRunning -> R.string.privilege_shizuku_needs_perm
                else -> R.string.privilege_none
            }
        }

        val state = PrivilegeState(
            mode = mode,
            shizukuAvailable = shizukuRunning,
            shizukuPermissionGranted = shizukuGranted,
            rootGranted = rootGranted,
            adbConnected = adbConnected,
            adbPort = adbExecutor.lastPort(),
            writeSecureGranted = writeSecureGranted,
            statusDetailRes = detailRes
        )
        _privilegeState.value = state
        if (mode == PrivilegeMode.ROOT ||
            mode == PrivilegeMode.SHIZUKU ||
            mode == PrivilegeMode.ADB_LOCAL
        ) {
            ensureSelfSettingsPermissions()
        }
        state
    }

    suspend fun connectAdb(port: Int): Boolean {
        val ok = adbExecutor.connect(AdbShellExecutor.DEFAULT_HOST, port)
        if (ok) {
            refreshPrivileges()
            ensureSelfSettingsPermissions()
            exec("pm grant ${context.packageName} android.permission.PACKAGE_USAGE_STATS")
        }
        return ok
    }

    suspend fun disconnectAdb() {
        adbExecutor.disconnect()
        refreshPrivileges()
    }

    suspend fun ensureSelfSettingsPermissions() {
        if (settingsPermissionsGranted || grantingSelfPermissions) return
        grantingSelfPermissions = true
        try {
            val pkg = context.packageName
            val cmd = "pm grant $pkg android.permission.WRITE_SECURE_SETTINGS; " +
                "appops set $pkg WRITE_SETTINGS allow; " +
                "appops set $pkg SYSTEM_ALERT_WINDOW allow"
            val res = exec(cmd)
            if (res.isSuccess) {
                settingsPermissionsGranted = true
            }
        } finally {
            grantingSelfPermissions = false
        }
    }

    suspend fun grantOverlayPermission(): Boolean {
        val pkg = context.packageName
        val res = exec("appops set $pkg SYSTEM_ALERT_WINDOW allow")
        return res.isSuccess
    }

    private fun updateStateFromProbe() {
        val current = _privilegeState.value
        val shizukuRunning = isShizukuBinderAlive()
        val shizukuGranted = shizukuRunning && isShizukuPermissionGranted()
        val adbConnected = adbExecutor.isConnected()
        val writeSecureGranted = hasWriteSecureSettings()
        val mode = when {
            current.rootGranted -> PrivilegeMode.ROOT
            shizukuGranted -> PrivilegeMode.SHIZUKU
            adbConnected -> PrivilegeMode.ADB_LOCAL
            writeSecureGranted -> PrivilegeMode.WRITE_SECURE_ONLY
            else -> PrivilegeMode.NONE
        }
        val detailRes = when (mode) {
            PrivilegeMode.ROOT -> R.string.privilege_root_active
            PrivilegeMode.SHIZUKU -> R.string.privilege_shizuku_active
            PrivilegeMode.ADB_LOCAL -> R.string.privilege_adb_active
            PrivilegeMode.WRITE_SECURE_ONLY -> R.string.privilege_secure_only_active
            PrivilegeMode.NONE -> if (shizukuRunning) {
                R.string.privilege_shizuku_needs_perm
            } else {
                R.string.privilege_none
            }
        }
        _privilegeState.value = current.copy(
            mode = mode,
            shizukuAvailable = shizukuRunning,
            shizukuPermissionGranted = shizukuGranted,
            adbConnected = adbConnected,
            writeSecureGranted = writeSecureGranted,
            statusDetailRes = detailRes
        )
    }

    fun requestShizukuPermission(): Boolean {
        return try {
            if (!isShizukuBinderAlive()) return false
            if (isShizukuPermissionGranted()) {
                updateStateFromProbe()
                return true
            }
            Shizuku.requestPermission(SHIZUKU_REQUEST_CODE)
            true
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun exec(command: String): ShellResult = withContext(Dispatchers.IO) {
        val mode = ensurePrivilegeMode()
        if (!settingsPermissionsGranted && !grantingSelfPermissions &&
            (mode == PrivilegeMode.ROOT || mode == PrivilegeMode.SHIZUKU || mode == PrivilegeMode.ADB_LOCAL)
        ) {
            ensureSelfSettingsPermissions()
        }
        when (mode) {
            PrivilegeMode.ROOT -> execRoot(command)
            PrivilegeMode.SHIZUKU -> execShizuku(command)
            PrivilegeMode.ADB_LOCAL -> adbExecutor.exec(command)
            PrivilegeMode.WRITE_SECURE_ONLY,
            PrivilegeMode.NONE -> ShellResult(-1, "", context.getString(R.string.error_no_privileges))
        }
    }

    suspend fun startDetachedAndGetPid(innerCommand: String): Int? = withContext(Dispatchers.IO) {
        val mode = ensurePrivilegeMode()
        if (!settingsPermissionsGranted && !grantingSelfPermissions &&
            (mode == PrivilegeMode.ROOT || mode == PrivilegeMode.SHIZUKU || mode == PrivilegeMode.ADB_LOCAL)
        ) {
            ensureSelfSettingsPermissions()
        }
        when (mode) {
            PrivilegeMode.ROOT -> {
                val escaped = innerCommand.replace("\"", "\\\"")
                val script = "nohup sh -c \"$escaped\" >/dev/null 2>&1 </dev/null & echo \$!"
                val result = execRoot(script)
                result.stdout.trim().lines().firstOrNull()?.trim()?.toIntOrNull()
            }
            PrivilegeMode.SHIZUKU -> {
                val svc = ensureShizukuService() ?: return@withContext null
                val pid = runCatching { svc.startDetached(innerCommand) }.getOrNull() ?: -1
                if (pid > 0) pid else null
            }
            PrivilegeMode.ADB_LOCAL -> adbExecutor.startDetachedAndGetPid(innerCommand)
            PrivilegeMode.WRITE_SECURE_ONLY,
            PrivilegeMode.NONE -> null
        }
    }

    private suspend fun ensurePrivilegeMode(): PrivilegeMode {
        val current = _privilegeState.value.mode
        if (current == PrivilegeMode.ROOT && Shell.isAppGrantedRoot() == true) {
            return PrivilegeMode.ROOT
        }
        if (current == PrivilegeMode.SHIZUKU && isShizukuBinderAlive() && isShizukuPermissionGranted()) {
            return PrivilegeMode.SHIZUKU
        }
        if (current == PrivilegeMode.ADB_LOCAL && adbExecutor.isConnected()) {
            return PrivilegeMode.ADB_LOCAL
        }
        return refreshPrivileges().mode
    }

    private fun checkRootAccess(): Boolean {
        return try {
            val cached = Shell.isAppGrantedRoot()
            if (cached != null) return cached
            Shell.getShell().isRoot
        } catch (_: Throwable) {
            false
        }
    }

    private fun hasWriteSecureSettings(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_SECURE_SETTINGS
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun execRoot(command: String): ShellResult {
        return try {
            val res = Shell.cmd(command).exec()
            ShellResult(
                exitCode = res.code,
                stdout = res.out.joinToString("\n"),
                stderr = res.err.joinToString("\n")
            )
        } catch (t: Throwable) {
            ShellResult(-1, "", t.message ?: t.javaClass.simpleName)
        }
    }

    private suspend fun execShizuku(command: String): ShellResult {
        val svc = ensureShizukuService()
            ?: return ShellResult(-1, "", context.getString(R.string.error_shizuku_service_connect))
        return try {
            val raw = svc.exec(command)
            val code = raw.getOrNull(0)?.toIntOrNull() ?: -1
            val out = raw.getOrNull(1).orEmpty()
            val err = raw.getOrNull(2).orEmpty()
            ShellResult(code, out, err)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            shizukuService = null
            ShellResult(-1, "", t.message ?: t.javaClass.simpleName)
        }
    }

    private suspend fun ensureShizukuService(): IShizukuShellService? = shizukuMutex.withLock {
        val existing = shizukuService
        if (existing != null && runCatching { existing.asBinder().pingBinder() }.getOrDefault(false)) {
            return@withLock existing
        }
        if (!isShizukuBinderAlive() || !isShizukuPermissionGranted()) {
            return@withLock null
        }
        val deferred = CompletableDeferred<IShizukuShellService?>()
        pendingConnection = deferred
        try {
            Shizuku.bindUserService(serviceArgs, shizukuConnection)
        } catch (e: CancellationException) {
            pendingConnection = null
            throw e
        } catch (_: Throwable) {
            pendingConnection = null
            return@withLock null
        }
        try {
            withTimeoutOrNull(SHIZUKU_BIND_TIMEOUT_MS) {
                deferred.await()
            }
        } finally {
            if (pendingConnection === deferred) {
                pendingConnection = null
            }
        }
    }

    private fun isShizukuBinderAlive(): Boolean {
        return runCatching { Shizuku.pingBinder() }.getOrDefault(false)
    }

    private fun isShizukuPermissionGranted(): Boolean {
        return runCatching {
            !Shizuku.isPreV11() &&
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    companion object {
        const val SHIZUKU_REQUEST_CODE = 10042
        private const val SHIZUKU_BIND_TIMEOUT_MS = 5000L
    }
}
