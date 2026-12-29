package dev.shelt33r.fluxdisplay.core.monitor

import android.Manifest
import android.app.AppOpsManager
import android.app.IActivityTaskManager
import android.app.TaskStackListener
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import com.topjohnwu.superuser.ipc.RootService
import dev.shelt33r.fluxdisplay.IRootTaskMonitor
import dev.shelt33r.fluxdisplay.ITaskChangeCallback
import dev.shelt33r.fluxdisplay.R
import dev.shelt33r.fluxdisplay.core.shell.PrivilegeMode
import dev.shelt33r.fluxdisplay.core.shell.ShellExecutor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper

enum class MonitorBackend(
    @StringRes val labelRes: Int,
    @StringRes val shortLabelRes: Int
) {
    IDLE(R.string.backend_idle, R.string.backend_idle),
    TASK_STACK_ROOT(R.string.backend_task_stack_root, R.string.backend_task_stack_root_short),
    TASK_STACK_SHIZUKU(R.string.backend_task_stack_shizuku, R.string.backend_task_stack_shizuku_short),
    USAGE_STATS_FALLBACK(R.string.backend_usage_stats, R.string.backend_usage_stats_short),
    SLEEPING(R.string.backend_sleeping, R.string.backend_sleeping_short)
}

class TaskStackMonitor(
    private val context: Context,
    private val shellExecutor: ShellExecutor,
    private val scope: CoroutineScope,
    private val onForegroundAppChanged: (String) -> Unit
) {

    private val _backend = MutableStateFlow(MonitorBackend.IDLE)
    val backend: StateFlow<MonitorBackend> = _backend.asStateFlow()

    private var rootMonitor: IRootTaskMonitor? = null
    private var rootBound = false
    private var pendingRootBind: CompletableDeferred<IRootTaskMonitor?>? = null

    private var shizukuAtm: IActivityTaskManager? = null
    private var shizukuTaskListener: TaskStackListener? = null
    @Volatile
    private var lastReportedPackage: String? = null
    @Volatile
    private var lastTaskStackCallbackMs: Long = 0L

    private var usageFallbackJob: Job? = null
    private var usageWatchdogJob: Job? = null

    private val rootCallback = object : ITaskChangeCallback.Stub() {
        override fun onForegroundAppChanged(packageName: String?) {
            if (!packageName.isNullOrBlank()) {
                lastTaskStackCallbackMs = SystemClock.elapsedRealtime()
                reportPackage(packageName)
            }
        }
    }

    private val rootServiceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val iface = service?.let { IRootTaskMonitor.Stub.asInterface(it) }
            rootMonitor = iface
            rootBound = iface != null
            pendingRootBind?.complete(iface)
            pendingRootBind = null
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            rootMonitor = null
            rootBound = false
            pendingRootBind?.complete(null)
            pendingRootBind = null
        }
    }

    suspend fun start() {
        stopInternal(markSleeping = false)
        val privilege = shellExecutor.refreshPrivileges()

        if (privilege.mode != PrivilegeMode.NONE) {
            // Grant only missing permissions so ACTION_SCREEN_ON avoids unnecessary shell calls
            val missingCommands = buildList {
                if (!hasUsageStatsPermission()) {
                    add("pm grant ${context.packageName} android.permission.PACKAGE_USAGE_STATS")
                }
                if (!Settings.System.canWrite(context)) {
                    add("appops set ${context.packageName} WRITE_SETTINGS allow")
                }
                if (ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.WRITE_SECURE_SETTINGS
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    add("pm grant ${context.packageName} android.permission.WRITE_SECURE_SETTINGS")
                }
            }
            if (missingCommands.isNotEmpty()) {
                shellExecutor.exec(missingCommands.joinToString("; "))
            }
        }

        when (privilege.mode) {
            PrivilegeMode.ROOT -> {
                val ok = try {
                    startRootTaskStackListener()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    false
                }
                if (ok) {
                    _backend.value = MonitorBackend.TASK_STACK_ROOT
                    startTaskStackWatchdog()
                    return
                }
                stopInternal(markSleeping = false)
                startUsageStatsFallback()
            }
            PrivilegeMode.SHIZUKU -> {
                val ok = try {
                    startShizukuTaskStackListener()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    false
                }
                if (ok) {
                    _backend.value = MonitorBackend.TASK_STACK_SHIZUKU
                    startTaskStackWatchdog()
                    return
                }
                stopInternal(markSleeping = false)
                startUsageStatsFallback()
            }
            PrivilegeMode.ADB_LOCAL,
            PrivilegeMode.WRITE_SECURE_ONLY,
            PrivilegeMode.NONE -> {
                // Attempt UsageStats if permission was granted via ADB or manually
                if (!startUsageStatsFallback()) {
                    _backend.value = MonitorBackend.IDLE
                }
            }
        }
    }

    fun sleepForScreenOff() {
        stopInternal(markSleeping = true)
    }

    fun stop() {
        stopInternal(markSleeping = false)
    }

    private fun stopInternal(markSleeping: Boolean) {
        usageFallbackJob?.cancel()
        usageFallbackJob = null
        usageWatchdogJob?.cancel()
        usageWatchdogJob = null

        runCatching {
            shizukuTaskListener?.let { listener ->
                shizukuAtm?.unregisterTaskStackListener(listener)
            }
        }
        shizukuTaskListener = null
        shizukuAtm = null

        runCatching { rootMonitor?.stopMonitoring() }
        if (rootBound) {
            Handler(Looper.getMainLooper()).post {
                runCatching { RootService.unbind(rootServiceConnection) }
            }
        }
        rootMonitor = null
        rootBound = false
        pendingRootBind = null

        _backend.value = if (markSleeping) MonitorBackend.SLEEPING else MonitorBackend.IDLE
    }

    private suspend fun startRootTaskStackListener(): Boolean {
        return try {
            val deferred = CompletableDeferred<IRootTaskMonitor?>()
            pendingRootBind = deferred
            withContext(Dispatchers.Main) {
                val intent = Intent(context, RootTaskMonitorService::class.java)
                RootService.bind(intent, rootServiceConnection)
            }
            val monitor = try {
                withTimeoutOrNull(4000L) { deferred.await() }
            } finally {
                if (pendingRootBind === deferred) pendingRootBind = null
            } ?: run {
                if (rootBound) {
                    Handler(Looper.getMainLooper()).post {
                        runCatching { RootService.unbind(rootServiceConnection) }
                    }
                    rootBound = false
                }
                return false
            }
            val started = monitor.startMonitoring(rootCallback)
            if (started) {
                val initial = runCatching { monitor.topPackageName }.getOrNull()
                if (!initial.isNullOrBlank()) {
                    lastTaskStackCallbackMs = SystemClock.elapsedRealtime()
                    reportPackage(initial)
                }
            } else {
                runCatching { monitor.stopMonitoring() }
                if (rootBound) {
                    Handler(Looper.getMainLooper()).post {
                        runCatching { RootService.unbind(rootServiceConnection) }
                    }
                    rootBound = false
                }
                rootMonitor = null
            }
            started
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            false
        }
    }

    private fun startShizukuTaskStackListener(): Boolean {
        return try {
            val rawBinder = SystemServiceHelper.getSystemService("activity_task") ?: return false
            val wrapped = ShizukuBinderWrapper(rawBinder)
            val atm = IActivityTaskManager.Stub.asInterface(wrapped) ?: return false

            val listener = object : TaskStackListener() {
                override fun onTaskStackChanged() {
                    val pkg = TaskInfoCompat.extractTopPackage(atm) ?: return
                    lastTaskStackCallbackMs = SystemClock.elapsedRealtime()
                    reportPackage(pkg)
                }
            }

            atm.registerTaskStackListener(listener)
            shizukuAtm = atm
            shizukuTaskListener = listener

            TaskInfoCompat.extractTopPackage(atm)?.let { pkg ->
                lastTaskStackCallbackMs = SystemClock.elapsedRealtime()
                reportPackage(pkg)
            }
            true
        } catch (_: Throwable) {
            runCatching {
                shizukuTaskListener?.let { listener ->
                    shizukuAtm?.unregisterTaskStackListener(listener)
                }
            }
            shizukuAtm = null
            shizukuTaskListener = null
            false
        }
    }

    private fun startTaskStackWatchdog() {
        val usageStatsManager =
            context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return
        usageWatchdogJob?.cancel()
        usageWatchdogJob = scope.launch(Dispatchers.IO) {
            var lastEventTs = 0L
            val event = UsageEvents.Event()
            while (isActive) {
                delay(WATCHDOG_INTERVAL_MS)
                val now = System.currentTimeMillis()
                val detected = queryNewestForegroundPackage(
                    usageStatsManager = usageStatsManager,
                    fromTimeMs = now - 10_000L,
                    toTimeMs = now,
                    lastEventTs = lastEventTs,
                    reusableEvent = event
                )
                if (detected != null) {
                    val (pkg, ts) = detected
                    lastEventTs = ts
                    if (pkg != lastReportedPackage &&
                        SystemClock.elapsedRealtime() - lastTaskStackCallbackMs > STALE_CALLBACK_MS
                    ) {
                        reportPackage(pkg)
                    }
                }
            }
        }
    }

    private fun startUsageStatsFallback(): Boolean {
        val usageStatsManager =
            context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                ?: run {
                    _backend.value = MonitorBackend.IDLE
                    return false
                }

        usageWatchdogJob?.cancel()
        usageWatchdogJob = null
        usageFallbackJob?.cancel()

        _backend.value = MonitorBackend.USAGE_STATS_FALLBACK
        usageFallbackJob = scope.launch(Dispatchers.IO) {
            var firstTick = true
            var lastEventTs = 0L
            val event = UsageEvents.Event()
            while (isActive) {
                val now = System.currentTimeMillis()
                val lookbackMs = if (firstTick) INITIAL_LOOKBACK_MS else QUERY_WINDOW_MS
                firstTick = false

                val detected = queryNewestForegroundPackage(
                    usageStatsManager = usageStatsManager,
                    fromTimeMs = now - lookbackMs,
                    toTimeMs = now,
                    lastEventTs = lastEventTs,
                    reusableEvent = event
                )
                if (detected != null) {
                    val (pkg, ts) = detected
                    lastEventTs = ts
                    reportPackage(pkg)
                }
                delay(USAGE_POLL_INTERVAL_MS)
            }
        }
        return true
    }

    private fun queryNewestForegroundPackage(
        usageStatsManager: UsageStatsManager,
        fromTimeMs: Long,
        toTimeMs: Long,
        lastEventTs: Long,
        reusableEvent: UsageEvents.Event
    ): Pair<String, Long>? {
        return runCatching {
            val events = usageStatsManager.queryEvents(fromTimeMs, toTimeMs)
            var newestPkg: String? = null
            var newestTs = lastEventTs
            while (events.hasNextEvent()) {
                events.getNextEvent(reusableEvent)
                val isForeground = reusableEvent.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                    @Suppress("DEPRECATION")
                    reusableEvent.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
                if (isForeground && reusableEvent.timeStamp >= newestTs && !reusableEvent.packageName.isNullOrBlank()) {
                    newestTs = reusableEvent.timeStamp
                    newestPkg = reusableEvent.packageName
                }
            }
            if (newestPkg != null) newestPkg to newestTs else null
        }.getOrNull()
    }

    private fun hasUsageStatsPermission(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun reportPackage(packageName: String) {
        if (packageName == lastReportedPackage) return
        lastReportedPackage = packageName
        onForegroundAppChanged(packageName)
    }

    companion object {
        private const val USAGE_POLL_INTERVAL_MS = 100L
        private const val INITIAL_LOOKBACK_MS = 60_000L
        private const val QUERY_WINDOW_MS = 2_000L
        private const val WATCHDOG_INTERVAL_MS = 1_000L
        private const val STALE_CALLBACK_MS = 1_500L
    }
}
