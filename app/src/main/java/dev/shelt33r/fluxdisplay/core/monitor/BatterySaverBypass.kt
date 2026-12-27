package dev.shelt33r.fluxdisplay.core.monitor

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import dev.shelt33r.fluxdisplay.core.refresh.RefreshRateManager
import dev.shelt33r.fluxdisplay.core.refresh.ResolvedRefreshProfile
import dev.shelt33r.fluxdisplay.data.FluxPreferencesRepository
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
    private var overrideJob: Job? = null
    private var settingsWatchJob: Job? = null

    @Volatile
    private var isApplyingBypass = false

    @Volatile
    private var bypassEnabledCached = false

    private val observer = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            handleSettingChanged(uri)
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

        runCatching {
            val lowPowerUri = Settings.Global.getUriFor(KEY_LOW_POWER)
            val peakUri = Settings.System.getUriFor(KEY_PEAK_REFRESH_RATE)
            val minUri = Settings.System.getUriFor(KEY_MIN_REFRESH_RATE)
            val userRateUri = Settings.System.getUriFor(KEY_USER_REFRESH_RATE)
            val oneUiModeUri = Settings.Secure.getUriFor(KEY_ONEUI_REFRESH_RATE_MODE)
            val oplusRateUri = Settings.Secure.getUriFor(KEY_OPLUS_REFRESH_RATE)

            resolver.registerContentObserver(lowPowerUri, false, observer)
            resolver.registerContentObserver(peakUri, false, observer)
            resolver.registerContentObserver(minUri, false, observer)
            resolver.registerContentObserver(userRateUri, false, observer)
            resolver.registerContentObserver(oneUiModeUri, false, observer)
            resolver.registerContentObserver(oplusRateUri, false, observer)
            registered = true
        }

        scope.launch {
            val enabled = preferencesRepository.globalSettingsFlow.first().batterySaverBypassEnabled
            bypassEnabledCached = enabled
            if (enabled) {
                refreshRateManager.applyPreemptiveDeviceConfig()
                val lowPowerActive = runCatching {
                    Settings.Global.getInt(resolver, KEY_LOW_POWER, 0) == 1
                }.getOrDefault(false)
                if (lowPowerActive) {
                    handleSettingChanged(Settings.Global.getUriFor(KEY_LOW_POWER))
                }
            }
        }
    }

    fun pause() {
        overrideJob?.cancel()
        overrideJob = null
        settingsWatchJob?.cancel()
        settingsWatchJob = null
        if (!registered) return
        runCatching { resolver.unregisterContentObserver(observer) }
        registered = false
    }

    private fun handleSettingChanged(uri: Uri?) {
        if (isApplyingBypass || refreshRateManager.isRecentSelfWrite(SELF_WRITE_GUARD_MS)) {
            return
        }

        // 0 ms instant native ContentResolver write (no shell spawn overhead)
        var instantOk = false
        if (bypassEnabledCached) {
            isApplyingBypass = true
            try {
                instantOk = refreshRateManager.applyInstantContentResolver(forceMinToTarget = false)
            } finally {
                isApplyingBypass = false
            }
        }

        overrideJob?.cancel()
        overrideJob = scope.launch {
            val bypassEnabled = preferencesRepository.globalSettingsFlow.first().batterySaverBypassEnabled
            bypassEnabledCached = bypassEnabled
            if (!bypassEnabled) return@launch

            val profile = refreshRateManager.resolveCurrentProfile()
            if (!instantOk) {
                applyUniversalPacket(profile)
            }

            // Control verification check after 150 ms
            delay(VERIFY_DELAY_MS)

            val lowPowerActive = runCatching {
                Settings.Global.getInt(resolver, KEY_LOW_POWER, 0) == 1
            }.getOrDefault(false)

            val peakDropped = runCatching {
                val peak = Settings.System.getFloat(resolver, KEY_PEAK_REFRESH_RATE, 0f)
                peak > 0f && peak < profile.targetHz - 1f
            }.getOrDefault(false)

            if (lowPowerActive || peakDropped || isResetTo60HzDetected(profile.targetHz)) {
                isApplyingBypass = true
                try {
                    refreshRateManager.applyInstantContentResolver(
                        targetHz = profile.targetHz,
                        mode = profile.mode,
                        forceMinToTarget = false
                    )
                } finally {
                    isApplyingBypass = false
                }
                applyUniversalPacket(profile)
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

    private suspend fun applyUniversalPacket(profile: ResolvedRefreshProfile) {
        isApplyingBypass = true
        try {
            refreshRateManager.executeUniversalBypass(profile)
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
