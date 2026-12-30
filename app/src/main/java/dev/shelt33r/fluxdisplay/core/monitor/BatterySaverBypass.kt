package dev.shelt33r.fluxdisplay.core.monitor

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import dev.shelt33r.fluxdisplay.core.refresh.RefreshRateManager
import dev.shelt33r.fluxdisplay.core.refresh.ResolvedRefreshProfile
import dev.shelt33r.fluxdisplay.data.AppRefreshProfile
import dev.shelt33r.fluxdisplay.data.FluxPreferencesRepository
import dev.shelt33r.fluxdisplay.data.RefreshMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BatterySaverBypass(
    private val context: Context,
    private val refreshRateManager: RefreshRateManager,
    private val preferencesRepository: FluxPreferencesRepository,
    private val scope: CoroutineScope
) {

    private val resolver = context.contentResolver
    private val mainHandler = Handler(Looper.getMainLooper())

    private var registered = false
    private var receiverRegistered = false
    private var overrideJob: Job? = null
    private var settingsWatchJob: Job? = null
    private var initJob: Job? = null

    @Volatile
    private var isApplyingBypass = false

    @Volatile
    private var bypassEnabledCached = false

    @Volatile
    private var wasPowerSaveActive = false

    private val observer = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            handleSettingChanged(uri)
        }
    }

    private val powerSaveReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) {
                onPowerSaveStateChanged()
            }
        }
    }

    fun start() {
        if (registered) return

        settingsWatchJob?.cancel()
        settingsWatchJob = scope.launch {
            preferencesRepository.globalSettingsFlow.collect { settings ->
                bypassEnabledCached = settings.batterySaverBypassEnabled
            }
        }

        val uris = listOfNotNull(
            Settings.Global.getUriFor(KEY_LOW_POWER),
            Settings.System.getUriFor(KEY_PEAK_REFRESH_RATE),
            Settings.System.getUriFor(KEY_MIN_REFRESH_RATE),
            Settings.System.getUriFor(KEY_USER_REFRESH_RATE),
            Settings.Secure.getUriFor(KEY_ONEUI_REFRESH_RATE_MODE),
            Settings.Secure.getUriFor(KEY_OPLUS_REFRESH_RATE)
        )
        var anyRegistered = false
        for (uri in uris) {
            if (runCatching { resolver.registerContentObserver(uri, false, observer) }.isSuccess) {
                anyRegistered = true
            }
        }
        registered = anyRegistered

        if (!receiverRegistered) {
            val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            receiverRegistered = runCatching {
                ContextCompat.registerReceiver(
                    context,
                    powerSaveReceiver,
                    filter,
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                true
            }.getOrDefault(false)
        }

        initJob?.cancel()
        initJob = scope.launch {
            val enabled = preferencesRepository.globalSettingsFlow.first().batterySaverBypassEnabled
            bypassEnabledCached = enabled
            val powerSaveNow = refreshRateManager.isPowerSaveModeActive()
            wasPowerSaveActive = powerSaveNow
            if (enabled && powerSaveNow && !refreshRateManager.isLowBattery60OverrideActive && registered) {
                refreshRateManager.applyPreemptiveDeviceConfig()
                handleSettingChanged(Settings.Global.getUriFor(KEY_LOW_POWER))
            }
        }
    }

    fun pause() {
        initJob?.cancel()
        initJob = null
        overrideJob?.cancel()
        overrideJob = null
        settingsWatchJob?.cancel()
        settingsWatchJob = null
        if (receiverRegistered) {
            runCatching { context.unregisterReceiver(powerSaveReceiver) }
            receiverRegistered = false
        }
        if (!registered) return
        runCatching { resolver.unregisterContentObserver(observer) }
        registered = false
    }

    private fun onPowerSaveStateChanged() {
        if (!registered) return
        handleSettingChanged(Settings.Global.getUriFor(KEY_LOW_POWER), bypassSelfWriteGuard = true)
    }

    private fun handleSettingChanged(uri: Uri?, bypassSelfWriteGuard: Boolean = false) {
        if (!registered || isApplyingBypass) return
        if (!bypassSelfWriteGuard && refreshRateManager.isRecentSelfWrite(SELF_WRITE_GUARD_MS)) {
            return
        }

        val powerSaveNow = refreshRateManager.isPowerSaveModeActive()

        // Battery Saver is OFF: never force min_refresh_rate = 120 or lock SurfaceFlinger.
        // If it just transitioned from ON -> OFF, release any active bypass lock and restore the profile.
        if (!powerSaveNow) {
            if (wasPowerSaveActive) {
                wasPowerSaveActive = false
                overrideJob?.cancel()
                overrideJob = scope.launch {
                    isApplyingBypass = true
                    try {
                        if (bypassEnabledCached) {
                            val maxHz = refreshRateManager.supportedRates.value.maxOrNull()
                                ?: refreshRateManager.panelInfo.value.maxHz
                            preferencesRepository.setGlobalProfile(
                                AppRefreshProfile(RefreshMode.ADAPTIVE, maxHz)
                            )
                        }
                        refreshRateManager.releaseBypassAndRestoreProfile()
                    } finally {
                        isApplyingBypass = false
                    }
                }
            }
            return
        }

        wasPowerSaveActive = true

        // Respect "60 Hz when battery <= 20%" override and disabled bypass toggle
        if (!bypassEnabledCached || refreshRateManager.isLowBattery60OverrideActive) {
            return
        }

        // 0 ms instant native ContentResolver write (no shell spawn overhead)
        isApplyingBypass = true
        try {
            refreshRateManager.applyInstantContentResolver(forceMinToTarget = true)
        } finally {
            isApplyingBypass = false
        }

        overrideJob?.cancel()
        overrideJob = scope.launch {
            val bypassEnabled = preferencesRepository.globalSettingsFlow.first().batterySaverBypassEnabled
            bypassEnabledCached = bypassEnabled
            if (!bypassEnabled || !refreshRateManager.isPowerSaveModeActive() || refreshRateManager.isLowBattery60OverrideActive) {
                return@launch
            }

            val profile = refreshRateManager.resolveCurrentProfile()
            if (profile.targetHz <= 60) return@launch

            // Always apply full bypass packet (device_config + SurfaceFlinger 1035):
            // ContentResolver alone returns true even when DisplayModeDirector still caps at 60 Hz.
            refreshRateManager.applyPreemptiveDeviceConfig(profile.targetHz)
            applyUniversalPacket(profile, forceCompositorLock = true)

            // Control verification check after 150 ms
            delay(VERIFY_DELAY_MS)

            if (!refreshRateManager.isPowerSaveModeActive() || refreshRateManager.isLowBattery60OverrideActive) {
                return@launch
            }

            val peakDropped = runCatching {
                val peak = Settings.System.getFloat(resolver, KEY_PEAK_REFRESH_RATE, 0f)
                peak > 0f && peak < profile.targetHz - 1f
            }.getOrDefault(false)

            if (peakDropped || isResetTo60HzDetected(profile.targetHz)) {
                isApplyingBypass = true
                try {
                    refreshRateManager.applyInstantContentResolver(
                        targetHz = profile.targetHz,
                        mode = profile.mode,
                        forceMinToTarget = true
                    )
                } finally {
                    isApplyingBypass = false
                }
                applyUniversalPacket(profile, forceCompositorLock = true)
            }
        }
    }

    private fun isResetTo60HzDetected(targetHz: Int): Boolean {
        if (targetHz <= 60) return false

        val peakReset = runCatching {
            val peak = Settings.System.getFloat(resolver, KEY_PEAK_REFRESH_RATE, 0f)
            peak in 1f..60.5f
        }.getOrDefault(false)

        val miuiReset = runCatching {
            val userRate = Settings.System.getInt(resolver, KEY_USER_REFRESH_RATE, -1)
            userRate in 1..60
        }.getOrDefault(false)

        val oneUiReset = runCatching {
            val mode = Settings.Secure.getInt(resolver, KEY_ONEUI_REFRESH_RATE_MODE, -1)
            mode == 0
        }.getOrDefault(false)

        val oplusReset = runCatching {
            val oplus = Settings.Secure.getInt(resolver, KEY_OPLUS_REFRESH_RATE, -1)
            oplus == 1
        }.getOrDefault(false)

        return peakReset || miuiReset || oneUiReset || oplusReset
    }

    private suspend fun applyUniversalPacket(
        profile: ResolvedRefreshProfile,
        forceCompositorLock: Boolean = false
    ) {
        isApplyingBypass = true
        try {
            refreshRateManager.executeUniversalBypass(profile, forceCompositorLock = forceCompositorLock)
        } finally {
            isApplyingBypass = false
        }
    }

    companion object {
        private const val KEY_LOW_POWER = "low_power"
        private const val KEY_PEAK_REFRESH_RATE = "peak_refresh_rate"
        private const val KEY_MIN_REFRESH_RATE = "min_refresh_rate"
        private const val KEY_USER_REFRESH_RATE = "user_refresh_rate"
        private const val KEY_ONEUI_REFRESH_RATE_MODE = "refresh_rate_mode"
        private const val KEY_OPLUS_REFRESH_RATE = "oplus_customize_screen_refresh_rate"

        private const val VERIFY_DELAY_MS = 150L
        private const val SELF_WRITE_GUARD_MS = 350L
    }
}
