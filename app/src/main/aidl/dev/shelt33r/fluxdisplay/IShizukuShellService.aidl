package dev.shelt33r.fluxdisplay;

interface IShizukuShellService {
    String[] exec(String command);
    int startDetached(String command);
    void destroy();
}
