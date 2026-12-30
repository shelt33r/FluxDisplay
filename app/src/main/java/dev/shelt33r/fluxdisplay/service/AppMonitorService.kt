package dev.shelt33r.fluxdisplay.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.view.Display
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.shelt33r.fluxdisplay.FluxDisplayApp
import dev.shelt33r.fluxdisplay.R
import dev.shelt33r.fluxdisplay.core.monitor.BatterySaverBypass
import dev.shelt33r.fluxdisplay.core.monitor.MonitorBackend
import dev.shelt33r.fluxdisplay.core.monitor.TaskStackMonitor
import dev.shelt33r.fluxdisplay.data.AppRefreshProfile
import dev.shelt33r.fluxdisplay.data.AppResolutionScale
import dev.shelt33r.fluxdisplay.data.GlobalSettingsState
import dev.shelt33r.fluxdisplay.data.RefreshMode
import dev.shelt33r.fluxdisplay.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AppMonitorService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var taskStackMonitor: TaskStackMonitor
    private lateinit var batterySaverBypass: BatterySaverBypass
    private var receiverRegistered = false

    @Volatile
    private var currentForegroundPkg: String? = null
    @Volatile
    private var latestSettings: GlobalSettingsState = GlobalSettingsState()
    @Volatile
    private var latestAppProfiles: Map<String, AppRefreshProfile> = emptyMap()
    @Volatile
    private var lastBatteryOverride: String? = null
    @Volatile
    private var isScreenOn: Boolean = true
    private var resolutionSwitchJob: Job? = null
    private var displayListenerRegistered = false
    private var lastDisplaySignature: Triple<Int, Int, Int>? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (!isScreenOn || displayId != Display.DEFAULT_DISPLAY) return
            val dm = getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return
            val display = dm.getDisplay(Display.DEFAULT_DISPLAY) ?: return
            val sig = Triple(
                display.mode.physicalWidth,
                display.mode.physicalHeight,
                display.supportedModes.size
            )
            if (lastDisplaySignature == null) {
                lastDisplaySignature = sig
                return
            }
            if (sig != lastDisplaySignature) {
                lastDisplaySignature = sig
                val container = (application as FluxDisplayApp).container
                container.refreshRateManager.refreshSupportedRates()
                serviceScope.launch {
                    container.resolutionManager.refreshDisplayInfo()
                }
            }
        }
    }

    private fun needsTaskStackMonitor(
        settings: GlobalSettingsState = latestSettings,
        profiles: Map<String, AppRefreshProfile> = latestAppProfiles
    ): Boolean {
        return profiles.values.any { it.isConfigured } || settings.overlayOnlyInConfiguredApps
    }

    private fun syncTaskStackMonitorState() {
        if (isScreenOn && needsTaskStackMonitor()) {
            taskStackMonitor.startAsync()
        } else if (!isScreenOn) {
            taskStackMonitor.sleepForScreenOff()
        } else {
            taskStackMonitor.stop()
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenOn = false
                    unregisterDisplayListener()
                    batterySaverBypass.pause()
                    taskStackMonitor.sleepForScreenOff()
                    (application as FluxDisplayApp).container.hzOverlayManager.pauseForScreenOff()
                }
                Intent.ACTION_SCREEN_ON -> {
                    isScreenOn = true
                    registerDisplayListener()
                    batterySaverBypass.start()
                    (application as FluxDisplayApp).container.hzOverlayManager.resumeForScreenOn()
                    syncTaskStackMonitorState()
                    if (latestSettings.chargeMaxHzEnabled ||
                        latestSettings.lowBattery60HzEnabled ||
                        latestSettings.thermalLimit60HzEnabled
                    ) {
                        val stickyBattery = runCatching {
                            registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                        }.getOrNull()
                        if (stickyBattery != null) {
                            handleBatteryChanged(stickyBattery)
                        }
                    }
                }
                Intent.ACTION_BATTERY_CHANGED -> {
                    if (isScreenOn) {
                        handleBatteryChanged(intent)
                    }
                }
            }
        }
    }

    private fun handleBatteryChanged(intent: Intent) {
        val rm = (application as FluxDisplayApp).container.refreshRateManager
        val settings = latestSettings
        if (!settings.chargeMaxHzEnabled &&
            !settings.lowBattery60HzEnabled &&
            !settings.thermalLimit60HzEnabled
        ) {
            rm.isLowBattery60OverrideActive = false
            if (lastBatteryOverride != null) {
                lastBatteryOverride = null
                serviceScope.launch {
                    rm.reapplyCurrentProfile(force = false)
                }
            }
            return
        }

        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val pct = if (level >= 0) (level * 100) / scale else 100
        val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)
        val thermalHot = settings.thermalLimit60HzEnabled && (
            tempTenths >= THERMAL_LIMIT_ON_TENTHS ||
                (lastBatteryOverride == "THERMAL_60" && tempTenths >= THERMAL_LIMIT_OFF_TENTHS)
            )

        val overrideKey = when {
            thermalHot -> "THERMAL_60"
            settings.lowBattery60HzEnabled && !plugged && pct <= 20 -> "LOW_BATTERY_60"
            settings.chargeMaxHzEnabled && plugged -> "CHARGE_MAX"
            else -> null
        }

        rm.isLowBattery60OverrideActive =
            (overrideKey == "LOW_BATTERY_60" || overrideKey == "THERMAL_60")

        if (overrideKey == lastBatteryOverride) return
        lastBatteryOverride = overrideKey

        serviceScope.launch {
            val rates = rm.supportedRates.value.sorted()
            when (overrideKey) {
                "CHARGE_MAX" -> {
                    val maxHz = rates.lastOrNull() ?: rm.panelInfo.value.maxHz
                    rm.applyProfile(AppRefreshProfile(RefreshMode.FIXED, maxHz), force = false)
                }
                "LOW_BATTERY_60", "THERMAL_60" -> {
                    val minHz = (rates.firstOrNull() ?: 60).coerceAtMost(60)
                    rm.applyProfile(AppRefreshProfile(RefreshMode.FIXED, minHz), force = false)
                }
                null -> rm.reapplyCurrentProfile(force = false)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val container = (application as FluxDisplayApp).container

        taskStackMonitor = TaskStackMonitor(
            context = this,
            shellExecutor = container.shellExecutor,
            scope = serviceScope,
            onForegroundAppChanged = { pkg ->
                serviceScope.launch {
                    currentForegroundPkg = pkg
                    val profile = latestAppProfiles[pkg]
                        ?: container.preferencesRepository.appProfilesFlow.first()[pkg]
                    if (lastBatteryOverride == null) {
                        container.refreshRateManager.onForegroundAppChanged(pkg)
                    } else {
                        container.refreshRateManager.setActivePackage(pkg)
                    }
                    val targetScale = profile?.resolutionScale ?: AppResolutionScale.DEFAULT
                    resolutionSwitchJob?.cancel()
                    resolutionSwitchJob = serviceScope.launch {
                        delay(RESOLUTION_DEBOUNCE_MS)
                        container.resolutionManager.onForegroundAppChanged(targetScale)
                    }
                    refreshOverlayVisibility(container)
                }
            }
        )

        batterySaverBypass = BatterySaverBypass(
            context = this,
            refreshRateManager = container.refreshRateManager,
            preferencesRepository = container.preferencesRepository,
            scope = serviceScope
        )

        serviceScope.launch {
            taskStackMonitor.backend.collect { backend ->
                _backendState.value = backend
            }
        }

        serviceScope.launch {
            var batteryInitialized = false
            container.preferencesRepository.globalSettingsFlow.collect { settings ->
                val batteryRulesChanged = settings.chargeMaxHzEnabled != latestSettings.chargeMaxHzEnabled ||
                    settings.lowBattery60HzEnabled != latestSettings.lowBattery60HzEnabled ||
                    settings.thermalLimit60HzEnabled != latestSettings.thermalLimit60HzEnabled
                latestSettings = settings
                if (!batteryInitialized || batteryRulesChanged) {
                    batteryInitialized = true
                    if (isScreenOn) {
                        val stickyBattery = runCatching {
                            registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                        }.getOrNull()
                        if (stickyBattery != null) {
                            handleBatteryChanged(stickyBattery)
                        }
                    }
                }
                syncTaskStackMonitorState()
                refreshOverlayVisibility(container)
            }
        }

        serviceScope.launch {
            container.preferencesRepository.appProfilesFlow.collect { profiles ->
                latestAppProfiles = profiles
                syncTaskStackMonitorState()
                refreshOverlayVisibility(container)
            }
        }

        ensureNotificationChannel()
        if (!startForegroundWithType()) {
            stopSelf()
            return
        }
        registerScreenReceiver()
        _isRunning.value = true

        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        isScreenOn = powerManager.isInteractive
        if (isScreenOn) {
            registerDisplayListener()
            batterySaverBypass.start()
            syncTaskStackMonitorState()
        } else {
            _backendState.value = MonitorBackend.SLEEPING
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!startForegroundWithType()) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun refreshOverlayVisibility(container: dev.shelt33r.fluxdisplay.AppContainer) {
        val settings = latestSettings
        val overlay = container.hzOverlayManager
        overlay.setDisplayMode(settings.overlayDisplayMode)
        overlay.setSavedPosition(settings.overlayX, settings.overlayY)

        if (!settings.hzOverlayEnabled) {
            overlay.hide()
            return
        }
        if (overlay.isDragModeEnabled()) {
            overlay.show()
            return
        }
        if (settings.overlayOnlyInConfiguredApps) {
            val pkg = currentForegroundPkg
            val hasRule = pkg != null && latestAppProfiles[pkg]?.isConfigured == true
            if (hasRule) overlay.show() else overlay.hide()
        } else {
            overlay.show()
        }
    }

    override fun onDestroy() {
        resolutionSwitchJob?.cancel()
        resolutionSwitchJob = null
        unregisterScreenReceiver()
        unregisterDisplayListener()
        batterySaverBypass.pause()
        taskStackMonitor.stop()
        val app = application as FluxDisplayApp
        app.appScope.launch {
            app.container.resolutionManager.onForegroundAppChanged(AppResolutionScale.DEFAULT)
        }
        _isRunning.value = false
        _backendState.value = MonitorBackend.IDLE
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startForegroundWithType(): Boolean = runCatching {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }.isSuccess

    private fun ensureNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { manager.deleteNotificationChannel(LEGACY_CHANNEL_ID) }
        runCatching { manager.deleteNotificationChannel(LEGACY_HIDDEN_CHANNEL_ID) }
        runCatching { manager.deleteNotificationChannel(LEGACY_ACTIVE_CHANNEL_ID) }

        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_monitor),
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = getString(R.string.notification_channel_monitor_desc)
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_SECRET
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_reset)
            .setContentTitle(getString(R.string.notification_monitor_title))
            .setContentText(getString(R.string.notification_monitor_text))
            .setContentIntent(openIntent)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setLocalOnly(true)
            .setOngoing(true)
            .setShowWhen(false)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_DEFERRED)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun registerScreenReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        receiverRegistered = true
    }

    private fun unregisterScreenReceiver() {
        if (!receiverRegistered) return
        runCatching { unregisterReceiver(screenReceiver) }
        receiverRegistered = false
    }

    private fun registerDisplayListener() {
        if (displayListenerRegistered) return
        val dm = getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return
        runCatching {
            val display = dm.getDisplay(Display.DEFAULT_DISPLAY)
            if (display != null) {
                lastDisplaySignature = Triple(
                    display.mode.physicalWidth,
                    display.mode.physicalHeight,
                    display.supportedModes.size
                )
            }
            dm.registerDisplayListener(displayListener, mainHandler)
            displayListenerRegistered = true
        }
    }

    private fun unregisterDisplayListener() {
        if (!displayListenerRegistered) return
        val dm = getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        runCatching { dm?.unregisterDisplayListener(displayListener) }
        displayListenerRegistered = false
    }

    companion object {
        private const val LEGACY_CHANNEL_ID = "flux_monitor_channel"
        private const val LEGACY_HIDDEN_CHANNEL_ID = "flux_monitor_hidden_v2"
        private const val LEGACY_ACTIVE_CHANNEL_ID = "flux_monitor_active_v3"
        private const val CHANNEL_ID = "flux_monitor_hidden_v4"
        private const val NOTIFICATION_ID = 4021
        private const val RESOLUTION_DEBOUNCE_MS = 200L
        private const val THERMAL_LIMIT_ON_TENTHS = 420
        private const val THERMAL_LIMIT_OFF_TENTHS = 400

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _backendState = MutableStateFlow(MonitorBackend.IDLE)
        val backendState: StateFlow<MonitorBackend> = _backendState.asStateFlow()

        fun start(context: Context): Boolean {
            val intent = Intent(context, AppMonitorService::class.java)
            return runCatching {
                ContextCompat.startForegroundService(context, intent)
            }.isSuccess
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, AppMonitorService::class.java))
        }
    }
}
