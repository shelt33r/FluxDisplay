package dev.shelt33r.fluxdisplay.core.shell

import androidx.annotation.StringRes
import dev.shelt33r.fluxdisplay.R

enum class PrivilegeMode {
    ROOT,
    SHIZUKU,
    ADB_LOCAL,
    WRITE_SECURE_ONLY,
    NONE
}

data class PrivilegeState(
    val mode: PrivilegeMode = PrivilegeMode.NONE,
    val shizukuAvailable: Boolean = false,
    val shizukuPermissionGranted: Boolean = false,
    val rootGranted: Boolean = false,
    val adbConnected: Boolean = false,
    val adbPort: Int = AdbShellExecutor.DEFAULT_PORT,
    val writeSecureGranted: Boolean = false,
    @StringRes val statusDetailRes: Int = R.string.privilege_checking
)

data class ShellResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String
) {
    val isSuccess: Boolean get() = exitCode == 0
}
