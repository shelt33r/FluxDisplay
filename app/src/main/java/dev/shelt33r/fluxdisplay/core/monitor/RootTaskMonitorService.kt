package dev.shelt33r.fluxdisplay.core.monitor

import android.app.ActivityManager
import android.app.IActivityTaskManager
import android.app.TaskStackListener
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.ServiceManager
import com.topjohnwu.superuser.ipc.RootService
import dev.shelt33r.fluxdisplay.IRootTaskMonitor
import dev.shelt33r.fluxdisplay.ITaskChangeCallback
import org.lsposed.hiddenapibypass.HiddenApiBypass

class RootTaskMonitorService : RootService() {

    private val binder = object : IRootTaskMonitor.Stub() {
        private var atm: IActivityTaskManager? = null
        private var callback: ITaskChangeCallback? = null
        private var lastPkg: String? = null

        private val taskListener = object : TaskStackListener() {
            override fun onTaskStackChanged() {
                notifyIfChanged(resolveTopPackage(atm))
            }
        }

        private fun notifyIfChanged(pkg: String?) {
            if (pkg.isNullOrBlank() || pkg == lastPkg) return
            lastPkg = pkg
            runCatching { callback?.onForegroundAppChanged(pkg) }
        }

        override fun startMonitoring(callback: ITaskChangeCallback?): Boolean {
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    runCatching { HiddenApiBypass.addHiddenApiExemptions("") }
                }
                this.callback = callback
                val raw = ServiceManager.getService("activity_task") ?: return false
                val service = IActivityTaskManager.Stub.asInterface(raw) ?: return false
                atm = service
                service.registerTaskStackListener(taskListener)
                val initial = resolveTopPackage(service)
                if (initial != null) {
                    lastPkg = initial
                    runCatching { callback?.onForegroundAppChanged(initial) }
                }
                true
            } catch (_: Throwable) {
                false
            }
        }

        override fun stopMonitoring() {
            runCatching { atm?.unregisterTaskStackListener(taskListener) }
            atm = null
            callback = null
            lastPkg = null
        }

        override fun getTopPackageName(): String? {
            return try {
                val service = atm ?: ServiceManager.getService("activity_task")
                    ?.let { IActivityTaskManager.Stub.asInterface(it) }
                resolveTopPackage(service)
            } catch (_: Throwable) {
                null
            }
        }
    }

    override fun onBind(intent: Intent): IBinder = binder

    override fun onDestroy() {
        runCatching { binder.stopMonitoring() }
        super.onDestroy()
    }

    private fun resolveTopPackage(service: IActivityTaskManager?): String? {
        if (service == null) return null
        return TaskInfoCompat.extractTopPackage(service)
    }
}

internal object TaskInfoCompat {

    fun extractTopPackage(service: IActivityTaskManager): String? {
        // Direct call (works on most Android 10-16 builds)
        runCatching {
            val tasks = service.getTasks(1)
            val pkg = tasks?.firstOrNull()?.topActivity?.packageName
            if (!pkg.isNullOrBlank()) return pkg
        }

        // Reflection fallback for OEM / Android version getTasks(...) overloads
        return runCatching {
            val method = service.javaClass.methods.firstOrNull { m ->
                m.name == "getTasks" && m.parameterTypes.isNotEmpty()
            } ?: return@runCatching null

            val args = when (method.parameterTypes.size) {
                1 -> arrayOf<Any?>(1)
                2 -> arrayOf<Any?>(1, false)
                3 -> arrayOf<Any?>(1, false, false)
                4 -> arrayOf<Any?>(1, false, false, -1)
                else -> return@runCatching null
            }

            @Suppress("UNCHECKED_CAST")
            val list = method.invoke(service, *args) as? List<ActivityManager.RunningTaskInfo>
            list?.firstOrNull()?.topActivity?.packageName
        }.getOrNull()
    }
}
