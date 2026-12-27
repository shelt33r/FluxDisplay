package dev.shelt33r.fluxdisplay;

oneway interface ITaskChangeCallback {
    void onForegroundAppChanged(String packageName);
}
