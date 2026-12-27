package dev.shelt33r.fluxdisplay.core.safety

import android.content.Context
import android.os.SystemClock
import dev.shelt33r.fluxdisplay.core.display.ResolutionManager
import dev.shelt33r.fluxdisplay.core.shell.ShellExecutor
import dev.shelt33r.fluxdisplay.core.shell.ShellResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class SafetyDialogState(
    val isVisible: Boolean = false,
    val secondsRemaining: Int = 10,
    val totalSeconds: Int = 10,
    val targetWidth: Int = 0,
    val targetHeight: Int = 0,
    val targetDpi: Int = 0,
    val watchdogPid: Int? = null
)

class SafetyManager(
    context: Context,
    private val shellExecutor: ShellExecutor,
    private val resolutionManager: ResolutionManager,
    private val appScope: CoroutineScope
) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _dialogState = MutableStateFlow(SafetyDialogState())
    val dialogState: StateFlow<SafetyDialogState> = _dialogState.asStateFlow()

    private var countdownJob: Job? = null

    suspend fun applyWithSafety(width: Int, height: Int, dpi: Int): ShellResult {
        cancelCountdown()
        killStoredWatchdog()

        val display = resolutionManager.displayState.value
        val isNative = width == display.physicalWidth &&
            height == display.physicalHeight &&
            dpi == display.physicalDpi

        // Start Dead Man's Switch in an independent background shell process (12s)
        val watchdogPid = shellExecutor.startDetachedAndGetPid(
            "sleep $WATCHDOG_DELAY_SECONDS && wm size reset && wm density reset"
        )
        storeWatchdogPid(watchdogPid)

        // Apply resolution and DPI atomically + reload gesture navbar overlay
        val result = resolutionManager.applyResolution(width, height, dpi, isNative = isNative)
        if (!result.isSuccess) {
            killPid(watchdogPid)
            storeWatchdogPid(null)
            return result
        }

        if (isNative) {
            resolutionManager.refreshDisplayInfo()
        }

        _dialogState.value = SafetyDialogState(
            isVisible = true,
            secondsRemaining = CONFIRM_TIMEOUT_SECONDS,
            totalSeconds = CONFIRM_TIMEOUT_SECONDS,
            targetWidth = width,
            targetHeight = height,
            targetDpi = dpi,
            watchdogPid = watchdogPid
        )

        startCountdown()
        return result
    }

    private fun startCountdown() {
        countdownJob?.cancel()
        val deadline = SystemClock.elapsedRealtime() + CONFIRM_TIMEOUT_SECONDS * 1000L
        countdownJob = appScope.launch {
            while (isActive) {
                val remainingMs = deadline - SystemClock.elapsedRealtime()
                val remainingSec = ((remainingMs + 999L) / 1000L).toInt().coerceAtLeast(0)
                _dialogState.value = _dialogState.value.copy(secondsRemaining = remainingSec)
                if (remainingMs <= 0L) {
                    revertChanges()
                    break
                }
                delay(200L)
            }
        }
    }

    fun confirmChanges() {
        cancelCountdown()
        val pid = _dialogState.value.watchdogPid ?: getStoredWatchdogPid()
        _dialogState.value = SafetyDialogState()
        appScope.launch {
            try {
                killPid(pid)
            } finally {
                storeWatchdogPid(null)
            }
            resolutionManager.clearPerAppResolutionTracking()
            resolutionManager.reloadGestureOverlay()
            resolutionManager.refreshDisplayInfo()
        }
    }

    fun revertChanges() {
        cancelCountdown()
        val pid = _dialogState.value.watchdogPid ?: getStoredWatchdogPid()
        _dialogState.value = SafetyDialogState()
        appScope.launch {
            try {
                killPid(pid)
            } finally {
                storeWatchdogPid(null)
            }
            resolutionManager.clearPerAppResolutionTracking()
            resolutionManager.resetResolution()
            resolutionManager.refreshDisplayInfo()
        }
    }

    suspend fun emergencyReset(): ShellResult {
        cancelCountdown()
        val pid = _dialogState.value.watchdogPid ?: getStoredWatchdogPid()
        _dialogState.value = SafetyDialogState()
        killPid(pid)
        storeWatchdogPid(null)
        resolutionManager.clearPerAppResolutionTracking()
        val result = resolutionManager.resetResolution()
        // Also restore all refresh-rate keys & SurfaceFlinger mode lock to factory defaults
        shellExecutor.exec(
            "settings delete system min_refresh_rate; " +
                "settings delete system peak_refresh_rate; " +
                "settings delete system user_refresh_rate; " +
                "settings delete secure refresh_rate_mode; " +
                "settings delete secure oplus_customize_screen_refresh_rate; " +
                "device_config delete display_manager peak_refresh_rate_default; " +
                "service call SurfaceFlinger 1035 i32 -1"
        )
        resolutionManager.refreshDisplayInfo()
        return result
    }

    private suspend fun killStoredWatchdog() {
        val pid = getStoredWatchdogPid()
        if (pid != null) {
            killPid(pid)
            storeWatchdogPid(null)
        }
    }

    private suspend fun killPid(pid: Int?) {
        if (pid != null && pid > 0) {
            shellExecutor.exec("pkill -9 -P $pid 2>/dev/null; kill -9 $pid 2>/dev/null; true")
        }
    }

    private fun cancelCountdown() {
        countdownJob?.cancel()
        countdownJob = null
    }

    private fun storeWatchdogPid(pid: Int?) {
        if (pid != null && pid > 0) {
            prefs.edit().putInt(KEY_WATCHDOG_PID, pid).apply()
        } else {
            prefs.edit().remove(KEY_WATCHDOG_PID).apply()
        }
    }

    private fun getStoredWatchdogPid(): Int? {
        val pid = prefs.getInt(KEY_WATCHDOG_PID, -1)
        return if (pid > 0) pid else null
    }

    companion object {
        private const val PREFS_NAME = "flux_safety_prefs"
        private const val KEY_WATCHDOG_PID = "watchdog_pid"
        private const val CONFIRM_TIMEOUT_SECONDS = 10
        private const val WATCHDOG_DELAY_SECONDS = 12
    }
}
