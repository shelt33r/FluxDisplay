package dev.shelt33r.fluxdisplay;

import dev.shelt33r.fluxdisplay.ITaskChangeCallback;

interface IRootTaskMonitor {
    boolean startMonitoring(ITaskChangeCallback callback);
    void stopMonitoring();
    String getTopPackageName();
}
