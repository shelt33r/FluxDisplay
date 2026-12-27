# FluxDisplay ProGuard Rules

# Keep AIDL interfaces & stubs
-keep class dev.shelt33r.fluxdisplay.IShizukuShellService** { *; }
-keep class dev.shelt33r.fluxdisplay.ITaskChangeCallback** { *; }
-keep class dev.shelt33r.fluxdisplay.IRootTaskMonitor** { *; }

# Keep privileged services
-keep class dev.shelt33r.fluxdisplay.core.shell.ShizukuShellService { *; }
-keep class dev.shelt33r.fluxdisplay.core.monitor.RootTaskMonitorService { *; }

# Keep TaskStackListener subclasses
-keep class * extends android.app.TaskStackListener { *; }
-keep class android.app.ITaskStackListener** { *; }
-keep class android.app.IActivityTaskManager** { *; }
-keep class android.os.ServiceManager { *; }
