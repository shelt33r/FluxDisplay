<p align="center"><b><a href="README.md">English</a> | <a href="README_RU.md">Русский</a></b></p>

# FluxDisplay
![FluxDisplay](.github/assets/header.png)

![Android](https://img.shields.io/badge/Android-9.0%2B%20(API%2028%E2%80%9335)-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.1.0-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)
![Shizuku / Root](https://img.shields.io/badge/Privileges-Shizuku%20%7C%20Root%20%7C%20ADB-FF1E56)
[![Release](https://img.shields.io/github/v/release/shelt33r/FluxDisplay?color=FF1E56&label=Release)](https://github.com/shelt33r/FluxDisplay/releases/latest)

An ultra-efficient Android utility built with **Kotlin** and **Jetpack Compose (Material 3)** for precise control over screen resolution, DPI, and per-app adaptive/fixed refresh rates — styled in **True OLED Black & Crimson Telemetry**.

- **Package ID:** `dev.shelt33r.fluxdisplay`
- **Minimum SDK:** Android 9.0 (API 28)
- **Target SDK:** Android 15 (API 35)
- **Tech Stack:** Kotlin 2.1, Jetpack Compose BOM `2025.02.00`, AppCompat `1.7.0`, DataStore `1.1.2`, libsu `6.0.0`, Shizuku API `13.1.5`, LSPosed HiddenApiBypass `6.1`.

---

## Features

### 1. Automatic Display Matrix & Panel Type Detection
- Queries `Display.getSupportedModes()` and `alternativeRefreshRates` (Android 12+) to classify the physical panel automatically:
  - **`LTPO / VRR (min–max Hz)`** when `minHz <= 30`.
  - **`Adaptive Sync (min–max Hz)`** when `minHz > 30` with multiple discrete refresh rates (e.g., `50/60/90 Hz`).
  - **`Fixed (Hz)`** for single-rate displays.
- Displays the detected panel type live inside the matrix preview card and dynamically adapts all UI refresh-rate labels across the app.

### 2. Proportional Resolution & DPI Calculator
- Parses factory `Physical size` and `Physical density` directly via `wm size` and `wm density`.
- Two-way linked calculator (**Width ↔ Height**) with automatic rounding to the nearest even integer to prevent Android rendering artifacts.
- Automatic proportional DPI calculation (`Physical_DPI * (New_Width / Physical_Width)`) with optional manual override and one-tap reset to auto.
- Quick scaling presets: **`100%`** (Native), **`90%`** (Light), **`85%`** (Balanced), **`75%`** (Saver), **`66.6%`** (`1.5×` crisp text divisor), and **`50%`** (`2×` ultra).
- Interactive matrix preview widget scaled to the true physical aspect ratio with dynamic pixel grid density.
- Atomic application in a single command (`wm size WxH && wm density DPI`) to avoid font artifacts and flicker.

### 3. Per-App Refresh Rate & Resolution Profiles (No `AccessibilityService`)
- Configure any installed app (user, system, or **Games** filter, with search and icons) with one of three refresh modes plus optional per-app resolution scaling (**`Default`**, **`85%`**, **`75%`**, **`66.6%`**, **`50%`**) applied with a **200 ms debounce** to avoid flicker on transient windows:
  - **Default** — restores the user's global refresh rate profile.
  - **Adaptive (`min–X Hz`)** — lets the display drop to its minimum supported rate while idle and scale up to `X Hz` (clears OEM fixed-rate locks including `user_refresh_rate` and `oplus_customize_screen_refresh_rate`).
  - **Fixed (`X Hz`)** — locks both `min_refresh_rate` and `peak_refresh_rate` (plus OEM keys) to `X Hz`.
- Event-driven foreground tracking via `TaskStackListener` (`IActivityTaskManager` over Root `RootService` or `ShizukuBinderWrapper`) — **no heavy `AccessibilityService`**.
- Automatic fallback to `UsageStatsManager` (`queryEvents` every 100 ms while screen is on) with a watchdog if an OEM firmware suppresses `TaskStackListener` callbacks.
- Checks required permissions locally and only runs `pm grant` / `appops set` via shell when something is actually missing (no redundant shell calls on `ACTION_SCREEN_ON`).
- Completely pauses all listeners and observers on `Intent.ACTION_SCREEN_OFF` and resumes on `Intent.ACTION_SCREEN_ON`. Boot auto-start (`ACTION_BOOT_COMPLETED`) respects the `monitorEnabled` setting.
- Battery & thermal rules (**Max Hz while charging**, **60 Hz at ≤ 20% battery**, **60 Hz when battery ≥ 42°C**) evaluated immediately on service start and setting changes via sticky `ACTION_BATTERY_CHANGED`, **Quick Settings tiles** to cycle refresh rates and customizable resolution/DPI profiles (percentages or saved `W×H + DPI`), and **JSON settings backup/restore** (including battery rules).
- Live diagnostics strip at the top of the **Apps** tab showing active backend (`TaskStack` / `UsageStats`), current rate profile, and last detected package, plus a **Display Diagnostics** card in the **System** tab (active Hz, `min / peak`, `user_refresh_rate`, OneUI/OPlus modes, `low_power`, and `SurfaceFlinger 1035` lock).

### 4. Universal 60 Hz Battery Saver Bypass
- Monitors `low_power`, `peak_refresh_rate`, `min_refresh_rate`, `user_refresh_rate` (Xiaomi MIUI / HyperOS), `refresh_rate_mode` (Samsung OneUI), and `oplus_customize_screen_refresh_rate` (OnePlus / Realme / Oppo ColorOS / OxygenOS).
- **Zero-flicker 0 ms override:** uses native `ContentResolver` (`Settings.System.putFloat` / `Settings.Secure.putInt`) immediately on change, backed by a 150 ms control verification check.
- **Preemptive `device_config` lock:** when Battery Saver is active with bypass enabled, FluxDisplay applies `device_config set_sync_disabled_for_tests persistent` and `device_config put display_manager peak_refresh_rate_default <targetHz>`.
- Full multi-ROM fallback command packet including `SurfaceFlinger 1035` compositor mode locking, resolving the real `hwcId` from `dumpsys SurfaceFlinger --displays` (with fallback to `Display.getSupportedModes()` and `alternativeRefreshRates`).
- **Note:** while Battery Saver is active, bypass forces a **fixed refresh rate** — adaptive/VRR mode is unavailable due to Android's Battery Saver 60 Hz limit.

### 5. Triple Privilege / Operating Modes
- **Priority 1 — Root (`libsu 6.0`):** full shell access and native `RootService` binder IPC for `TaskStackListener`.
- **Priority 2 — Shizuku API (`13.1.5`):** rootless privileged shell and binder proxying via `UserService`.
- **Standalone PC / ADB Mode (`WRITE_SECURE_SETTINGS`):** fast 0 ms `ContentResolver` refresh-rate writes and `UsageStatsManager` tracking without keeping Shizuku running.

### 6. Multi-Layer Safety System
- **10-second confirmation dialog** with a tabular monospace countdown (`Keep` / `Cancel`).
- **Hardware Dead Man's Switch:** launches an independent detached shell process (`nohup sh -c "sleep 12 && wm size reset && wm density reset" >/dev/null 2>&1 &`) alongside every resolution change. Confirming kills the watchdog PID (`kill -9 <PID>`); timeout, cancel, or UI freeze automatically rolls back to factory defaults.
- **Emergency Reset** button inside the app, **Quick Settings Tiles** (*"FluxDisplay Screen Reset"*, refresh rate cycle, and *"Flux Resolution"*), and dynamic long-press **App Shortcut**.
- **Automatic gesture overlay reload:** restarts the active `navbar.gestural` overlay after applying, keeping, or resetting resolution so SystemUI recalculates gesture navigation bounds without closing apps.

### 7. True OLED UI & Bilingual Localization
- Designed in pure True OLED Black (`#000000`), dark graphite surfaces (`#0D0D0F` / `#141416`), hairline `1.dp` borders (`#242428`), Crimson accents (`#FF1E56`), floating pill navigation bar, and tabular monospace metrics.
- Full **English** (default) and **Russian** localization with an instant in-app language switcher (**System / English / Русский**) and Android 13+ Per-App Language Preferences (`locales_config.xml`).

---

## Installation & Granting Privileges

Download the latest APK from **GitHub Releases** (or build it from source below) and install it on your device.

### Option 1: Root (Magisk / KernelSU / APatch)
Full access immediately after granting permission.
1. Ensure your device is rooted with **Magisk**, **KernelSU**, or **APatch**.
2. Open **FluxDisplay** and grant Root permission when prompted.
3. The top-bar status pill will switch to **`ROOT`**. FluxDisplay automatically grants itself `WRITE_SECURE_SETTINGS`, `WRITE_SETTINGS`, and `PACKAGE_USAGE_STATS`.

### Option 2: Shizuku
Full access without Root.
1. Install and start **Shizuku** (via Wireless Debugging or ADB).
2. Open **FluxDisplay**, go to the **System** tab, and tap **Request Shizuku** (or tap the status pill in the top bar).
3. Approve access. The status pill will switch to **`SHIZUKU`**, and required settings/usage permissions are granted automatically.

### Option 3: ADB from PC (without Root & Shizuku)
FluxDisplay includes a built-in local ADB TCP/IP client (`AdbShellExecutor`) — no third-party Shizuku app required.

- **Variant A — Full access (resolution, DPI, refresh rate & 60 Hz bypass; until reboot):**
  1. Enable **Wireless Debugging** in Developer Options (or connect to a PC and run `adb tcpip 5555`).
  2. Open **FluxDisplay → System → ADB (No Root / Shizuku)**, enter the port (`5555` for TCP/IP or your Wireless Debugging port), and tap **Connect to ADB**.
  3. Approve the RSA debugging prompt on-screen once. The status pill switches to **`ADB`**.

- **Variant B — Standalone mode (refresh rate & 60 Hz bypass only; survives reboot):**
  Run this once from your PC via ADB (or tap **Copy command** inside the app):
  ```bash
  adb shell pm grant dev.shelt33r.fluxdisplay android.permission.WRITE_SECURE_SETTINGS
  adb shell appops set dev.shelt33r.fluxdisplay WRITE_SETTINGS allow
  adb shell pm grant dev.shelt33r.fluxdisplay android.permission.PACKAGE_USAGE_STATS
  ```
  The top-bar status pill switches to **`ADB LITE`**. This works completely offline without keeping a PC or ADB daemon connected.

---

## Troubleshooting & FAQ

### Emergency display reset via PC (ADB)
If a custom resolution or DPI makes the screen unusable, connect your phone to a PC and run:

```bash
adb shell wm size reset && adb shell wm density reset
```

### Navigation gestures (swipe home) stopped working after changing resolution
FluxDisplay automatically reloads the active `navbar.gestural` overlay when applying, keeping, or resetting resolution. If your ROM still fails to recalculate gesture bounds, open the **System** tab and tap **Restart SystemUI** (`am crash com.android.systemui || pkill -x com.android.systemui`).

### Video flickers (alternates sharp/blurry) at non-native resolution
At a custom `wm size` below 100%, Android/SurfaceFlinger switches `SurfaceView` video layers between hardware overlays (**HWC**) and **GPU** composition — and Adaptive refresh rate amplifies those transitions. Outside games, battery savings are minimal, so keeping **100% resolution** is recommended; otherwise use **Fixed Hz** or enable **Disable HW overlays** in Developer Options (higher battery usage).

### Why is Adaptive refresh rate unavailable with Battery Saver Bypass enabled?
Android's `DisplayModeDirector` enforces a 60 Hz `PRIORITY_LOW_POWER_MODE` cap that overrides `peak_refresh_rate`. To keep high refresh rates active during Battery Saver, bypass must lock a fixed mode (`min == peak` and `SurfaceFlinger 1035`).

### Per-app refresh rate (e.g., 60 Hz for Telegram) is not applied
- Open the **Apps** tab and check the diagnostics strip at the top: it should read **`Service: Active (TaskStack)`** or **`Service: Active (UsageStats)`**.
- Make sure the app is not restricted by your OEM's background battery killer so the quiet foreground monitoring service (`FluxDisplay: refresh rate monitor active`) can stay alive.
- On devices with **Battery Saver Bypass** enabled, make sure Root or Shizuku was granted at least once so `WRITE_SECURE_SETTINGS` and `device_config` flags are applied.

### Where can I change the app language?
Go to **System → Language** inside FluxDisplay to switch instantly between **System**, **English**, and **Русский**, or use **Android Settings → Apps → FluxDisplay → Language** on Android 13+.

---

## Building from Source

Requires **JDK 17 or 21** and **Android SDK (API 35)**.

```bash
./gradlew testDebugUnitTest assembleDebug
```

Built APKs follow the naming format `FluxDisplay-<versionName>-debug.apk` in `app/build/outputs/apk/debug/`. GitHub Actions automatically runs tests and builds versioned artifacts (`FluxDisplay-<versionName>-<short_sha>-apk`) on `workflow_dispatch` and `v*` tags.
