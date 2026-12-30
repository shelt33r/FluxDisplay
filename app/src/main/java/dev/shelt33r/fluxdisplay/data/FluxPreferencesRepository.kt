package dev.shelt33r.fluxdisplay.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.fluxDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "flux_display_prefs",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

class FluxPreferencesRepository(private val context: Context) {

    private val dataStore = context.fluxDataStore

    val globalSettingsFlow: Flow<GlobalSettingsState> = dataStore.data.map { prefs ->
        val overlayMode = prefs[KEY_OVERLAY_DISPLAY_MODE]
            ?.let { raw -> runCatching { OverlayDisplayMode.valueOf(raw) }.getOrNull() }
            ?: OverlayDisplayMode.FPS_ONLY
        GlobalSettingsState(
            globalProfile = AppRefreshProfile.deserialize(prefs[KEY_GLOBAL_PROFILE], 120),
            monitorEnabled = prefs[KEY_MONITOR_ENABLED] ?: false,
            batterySaverBypassEnabled = prefs[KEY_BATTERY_SAVER_BYPASS] ?: false,
            hzOverlayEnabled = prefs[KEY_HZ_OVERLAY_ENABLED] ?: false,
            overlayDisplayMode = overlayMode,
            overlayOnlyInConfiguredApps = prefs[KEY_OVERLAY_ONLY_CONFIGURED] ?: false,
            overlayX = prefs[KEY_OVERLAY_X] ?: -1,
            overlayY = prefs[KEY_OVERLAY_Y] ?: -1,
            chargeMaxHzEnabled = prefs[KEY_CHARGE_MAX_HZ] ?: false,
            lowBattery60HzEnabled = prefs[KEY_LOW_BATTERY_60_HZ] ?: false,
            thermalLimit60HzEnabled = prefs[KEY_THERMAL_LIMIT_60_HZ] ?: false,
            resolutionTileProfiles = ResolutionTileProfile.deserializeList(prefs[KEY_RESOLUTION_TILE_PROFILES])
        )
    }

    val appProfilesFlow: Flow<Map<String, AppRefreshProfile>> = dataStore.data.map { prefs ->
        val result = mutableMapOf<String, AppRefreshProfile>()
        prefs.asMap().forEach { (key, value) ->
            if (key.name.startsWith(PREFIX_APP_PROFILE) && value is String) {
                val pkg = key.name.removePrefix(PREFIX_APP_PROFILE)
                result[pkg] = AppRefreshProfile.deserialize(value)
            }
        }
        result
    }

    suspend fun setAppProfile(packageName: String, profile: AppRefreshProfile) {
        val key = stringPreferencesKey(PREFIX_APP_PROFILE + packageName)
        dataStore.edit { prefs ->
            if (!profile.isConfigured) {
                prefs.remove(key)
            } else {
                prefs[key] = profile.serialize()
            }
        }
    }

    suspend fun clearAllAppProfiles(): Int {
        var removed = 0
        dataStore.edit { prefs ->
            val keys = prefs.asMap().keys.filter { it.name.startsWith(PREFIX_APP_PROFILE) }
            removed = keys.size
            keys.forEach { prefs.remove(it) }
        }
        return removed
    }

    suspend fun setGlobalProfile(profile: AppRefreshProfile) {
        dataStore.edit { prefs ->
            prefs[KEY_GLOBAL_PROFILE] = profile.serialize()
        }
    }

    suspend fun setMonitorEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_MONITOR_ENABLED] = enabled
        }
    }

    suspend fun setBatterySaverBypassEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_BATTERY_SAVER_BYPASS] = enabled
        }
    }

    suspend fun setHzOverlayEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_HZ_OVERLAY_ENABLED] = enabled
        }
    }

    suspend fun setOverlayDisplayMode(mode: OverlayDisplayMode) {
        dataStore.edit { prefs ->
            prefs[KEY_OVERLAY_DISPLAY_MODE] = mode.name
        }
    }

    suspend fun setOverlayOnlyInConfiguredApps(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_OVERLAY_ONLY_CONFIGURED] = enabled
        }
    }

    suspend fun setOverlayPosition(x: Int, y: Int) {
        dataStore.edit { prefs ->
            prefs[KEY_OVERLAY_X] = x
            prefs[KEY_OVERLAY_Y] = y
        }
    }

    suspend fun setChargeMaxHzEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_CHARGE_MAX_HZ] = enabled
        }
    }

    suspend fun setLowBattery60HzEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_LOW_BATTERY_60_HZ] = enabled
        }
    }

    suspend fun setThermalLimit60HzEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_THERMAL_LIMIT_60_HZ] = enabled
        }
    }

    suspend fun setResolutionTileProfiles(profiles: List<ResolutionTileProfile>) {
        val normalized = if (profiles.any { it.isNative }) {
            profiles
        } else {
            listOf(ResolutionTileProfile.nativeProfile()) + profiles
        }
        dataStore.edit { prefs ->
            prefs[KEY_RESOLUTION_TILE_PROFILES] = ResolutionTileProfile.serializeList(normalized)
        }
    }

    suspend fun exportBackupJson(): String {
        val global = globalSettingsFlow.first()
        val apps = appProfilesFlow.first()
        return ProfileBackupSerializer.toJson(FluxBackupPayload(global = global, apps = apps))
    }

    suspend fun importBackupJson(json: String): Int {
        val payload = ProfileBackupSerializer.fromJson(json)
        dataStore.edit { prefs ->
            val oldAppKeys = prefs.asMap().keys.filter { it.name.startsWith(PREFIX_APP_PROFILE) }
            oldAppKeys.forEach { prefs.remove(it) }

            prefs[KEY_GLOBAL_PROFILE] = payload.global.globalProfile.serialize()
            prefs[KEY_MONITOR_ENABLED] = payload.global.monitorEnabled
            prefs[KEY_BATTERY_SAVER_BYPASS] = payload.global.batterySaverBypassEnabled
            prefs[KEY_HZ_OVERLAY_ENABLED] = payload.global.hzOverlayEnabled
            prefs[KEY_OVERLAY_DISPLAY_MODE] = payload.global.overlayDisplayMode.name
            prefs[KEY_OVERLAY_ONLY_CONFIGURED] = payload.global.overlayOnlyInConfiguredApps
            prefs[KEY_OVERLAY_X] = payload.global.overlayX
            prefs[KEY_OVERLAY_Y] = payload.global.overlayY
            prefs[KEY_CHARGE_MAX_HZ] = payload.global.chargeMaxHzEnabled
            prefs[KEY_LOW_BATTERY_60_HZ] = payload.global.lowBattery60HzEnabled
            prefs[KEY_THERMAL_LIMIT_60_HZ] = payload.global.thermalLimit60HzEnabled
            prefs[KEY_RESOLUTION_TILE_PROFILES] = ResolutionTileProfile.serializeList(
                payload.global.resolutionTileProfiles
            )

            payload.apps.forEach { (pkg, profile) ->
                if (profile.isConfigured) {
                    prefs[stringPreferencesKey(PREFIX_APP_PROFILE + pkg)] = profile.serialize()
                }
            }
        }
        return payload.apps.size
    }

    companion object {
        private const val PREFIX_APP_PROFILE = "app_profile_"
        private val KEY_GLOBAL_PROFILE = stringPreferencesKey("global_refresh_profile")
        private val KEY_MONITOR_ENABLED = booleanPreferencesKey("monitor_enabled")
        private val KEY_BATTERY_SAVER_BYPASS = booleanPreferencesKey("battery_saver_bypass_enabled")
        private val KEY_HZ_OVERLAY_ENABLED = booleanPreferencesKey("hz_overlay_enabled")
        private val KEY_OVERLAY_DISPLAY_MODE = stringPreferencesKey("overlay_display_mode")
        private val KEY_OVERLAY_ONLY_CONFIGURED = booleanPreferencesKey("overlay_only_configured_apps")
        private val KEY_OVERLAY_X = intPreferencesKey("overlay_x")
        private val KEY_OVERLAY_Y = intPreferencesKey("overlay_y")
        private val KEY_CHARGE_MAX_HZ = booleanPreferencesKey("charge_max_hz_enabled")
        private val KEY_LOW_BATTERY_60_HZ = booleanPreferencesKey("low_battery_60_hz_enabled")
        private val KEY_THERMAL_LIMIT_60_HZ = booleanPreferencesKey("thermal_limit_60_hz_enabled")
        private val KEY_RESOLUTION_TILE_PROFILES = stringPreferencesKey("resolution_tile_profiles")
    }
}
