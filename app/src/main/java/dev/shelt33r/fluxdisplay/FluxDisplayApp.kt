package dev.shelt33r.fluxdisplay

import android.app.Application
import android.content.Context
import android.os.Build
import com.topjohnwu.superuser.Shell
import dev.shelt33r.fluxdisplay.core.display.ResolutionManager
import dev.shelt33r.fluxdisplay.core.overlay.HzOverlayManager
import dev.shelt33r.fluxdisplay.core.refresh.RefreshRateManager
import dev.shelt33r.fluxdisplay.core.safety.SafetyManager
import dev.shelt33r.fluxdisplay.core.safety.ShortcutHelper
import dev.shelt33r.fluxdisplay.core.shell.ShellExecutor
import dev.shelt33r.fluxdisplay.data.FluxPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.lsposed.hiddenapibypass.HiddenApiBypass

class AppContainer(
    context: Context,
    appScope: CoroutineScope
) {
    val preferencesRepository = FluxPreferencesRepository(context)
    val shellExecutor = ShellExecutor(context)
    val resolutionManager = ResolutionManager(context, shellExecutor)
    val safetyManager = SafetyManager(context, shellExecutor, resolutionManager, appScope)
    val refreshRateManager = RefreshRateManager(context, shellExecutor, preferencesRepository)
    val hzOverlayManager = HzOverlayManager(context, shellExecutor, appScope).apply {
        setOnPositionSaved { x, y ->
            appScope.launch {
                preferencesRepository.setOverlayPosition(x, y)
            }
        }
    }
}

class FluxDisplayApp : Application() {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var container: AppContainer
        private set

    override fun attachBaseContext(base: Context?) {
        super.attachBaseContext(base)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                HiddenApiBypass.addHiddenApiExemptions("")
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        Shell.setDefaultBuilder(
            Shell.Builder.create()
                .setFlags(Shell.FLAG_MOUNT_MASTER)
                .setTimeout(3)
        )
        container = AppContainer(applicationContext, appScope)
        appScope.launch(Dispatchers.IO) {
            ShortcutHelper.publishEmergencyResetShortcut(this@FluxDisplayApp)
            container.shellExecutor.refreshPrivileges()
        }
    }
}
