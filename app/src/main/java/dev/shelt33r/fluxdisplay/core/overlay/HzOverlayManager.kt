package dev.shelt33r.fluxdisplay.core.overlay

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView
import androidx.core.content.ContextCompat
import dev.shelt33r.fluxdisplay.core.shell.PrivilegeMode
import dev.shelt33r.fluxdisplay.core.shell.ShellExecutor
import dev.shelt33r.fluxdisplay.data.OverlayDisplayMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class HzOverlayManager(
    private val context: Context,
    private val shellExecutor: ShellExecutor,
    private val scope: CoroutineScope
) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var badgeView: TextView? = null
    private var windowParams: WindowManager.LayoutParams? = null
    @Volatile
    private var isShowing = false
    private var listenerRegistered = false
    private var screenReceiverRegistered = false
    private var fpsJob: Job? = null

    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> pauseForScreenOff()
                Intent.ACTION_SCREEN_ON -> resumeForScreenOn()
            }
        }
    }

    @Volatile
    private var displayMode: OverlayDisplayMode = OverlayDisplayMode.FPS_ONLY
    @Volatile
    private var currentHz: Int = 0
    @Volatile
    private var currentFps: Int? = null
    @Volatile
    private var savedX: Int = -1
    @Volatile
    private var savedY: Int = -1
    @Volatile
    private var dragMode: Boolean = false
    @Volatile
    private var isDragging: Boolean = false
    @Volatile
    private var onPositionSaved: ((Int, Int) -> Unit)? = null

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) {
                readDisplayHz()
                renderBadgeText()
            }
        }
    }

    fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(context)

    fun isDragModeEnabled(): Boolean = dragMode

    fun setSavedPosition(x: Int, y: Int) {
        savedX = x
        savedY = y
        mainHandler.post {
            val view = badgeView ?: return@post
            val params = windowParams ?: return@post
            if (!isShowing || isDragging) return@post
            val targetX = if (x >= 0) x else dp(DEFAULT_X_DP)
            val targetY = if (y >= 0) y else dp(DEFAULT_Y_DP)
            if (params.x != targetX || params.y != targetY) {
                params.x = targetX
                params.y = targetY
                runCatching { windowManager.updateViewLayout(view, params) }
            }
        }
    }

    fun setOnPositionSaved(callback: (Int, Int) -> Unit) {
        onPositionSaved = callback
    }

    fun setDragMode(enabled: Boolean, onSaved: ((Int, Int) -> Unit)? = null) {
        dragMode = enabled
        if (onSaved != null) {
            onPositionSaved = onSaved
        }
        mainHandler.post {
            val view = badgeView ?: return@post
            val params = windowParams ?: return@post
            if (!isShowing) return@post
            params.flags = buildWindowFlags(enabled)
            updateBadgeBorder(view, enabled)
            attachTouchListener(view, params)
            runCatching { windowManager.updateViewLayout(view, params) }
        }
    }

    fun setDisplayMode(mode: OverlayDisplayMode) {
        if (displayMode == mode) return
        displayMode = mode
        mainHandler.post {
            if (isShowing) {
                if (mode.requiresFps) {
                    startFpsLoopIfPermitted()
                } else {
                    stopFpsLoop()
                }
            }
            renderBadgeText()
        }
    }

    fun show() {
        mainHandler.post {
            if (isShowing || !canDrawOverlays()) return@post
            runCatching {
                val view = createBadgeView()
                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    buildWindowFlags(dragMode),
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = if (savedX >= 0) savedX else dp(DEFAULT_X_DP)
                    y = if (savedY >= 0) savedY else dp(DEFAULT_Y_DP)
                }
                attachTouchListener(view, params)
                updateBadgeBorder(view, dragMode)
                windowManager.addView(view, params)
                badgeView = view
                windowParams = params
                isShowing = true
                registerScreenReceiver()
                if (powerManager.isInteractive) {
                    registerDisplayListener()
                    readDisplayHz()
                    renderBadgeText()
                    if (displayMode.requiresFps) {
                        startFpsLoopIfPermitted()
                    }
                }
            }
        }
    }

    fun hide() {
        mainHandler.post {
            stopFpsLoop()
            unregisterDisplayListener()
            unregisterScreenReceiver()
            val view = badgeView
            badgeView = null
            windowParams = null
            isShowing = false
            isDragging = false
            currentFps = null
            if (view != null) {
                runCatching { windowManager.removeView(view) }
            }
        }
    }

    fun pauseForScreenOff() {
        mainHandler.post {
            stopFpsLoop()
            unregisterDisplayListener()
        }
    }

    fun resumeForScreenOn() {
        mainHandler.post {
            if (!isShowing) return@post
            registerDisplayListener()
            readDisplayHz()
            renderBadgeText()
            if (displayMode.requiresFps) {
                startFpsLoopIfPermitted()
            }
        }
    }

    private fun buildWindowFlags(movable: Boolean): Int {
        // Always touchable so the FPS counter can be dragged anytime without toggling move mode
        return WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachTouchListener(view: TextView, params: WindowManager.LayoutParams) {
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f

        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    isDragging = true
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = (initialX + (event.rawX - initialTouchX)).roundToInt().coerceAtLeast(0)
                    params.y = (initialY + (event.rawY - initialTouchY)).roundToInt().coerceAtLeast(0)
                    runCatching { windowManager.updateViewLayout(view, params) }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    isDragging = false
                    savedX = params.x
                    savedY = params.y
                    onPositionSaved?.invoke(params.x, params.y)
                    true
                }
                else -> false
            }
        }
    }

    private fun startFpsLoopIfPermitted() {
        stopFpsLoop()
        if (!powerManager.isInteractive) return
        fpsJob = scope.launch(Dispatchers.IO) {
            val mode = shellExecutor.privilegeState.value.mode
            if (mode != PrivilegeMode.ROOT &&
                mode != PrivilegeMode.SHIZUKU &&
                mode != PrivilegeMode.ADB_LOCAL
            ) {
                currentFps = null
                mainHandler.post { renderBadgeText() }
                return@launch
            }

            var prevCount: Long? = null
            var prevTimeMs = 0L

            while (isActive && isShowing && displayMode.requiresFps && powerManager.isInteractive) {
                val now = SystemClock.elapsedRealtime()
                val res = shellExecutor.exec(SURFACE_FLINGER_PAGE_FLIP_CMD)
                val count = if (res.isSuccess) SurfaceFlingerFpsParser.parsePageFlipParcel(res.stdout) else null
                if (count != null) {
                    val last = prevCount
                    if (last != null && now > prevTimeMs) {
                        currentFps = SurfaceFlingerFpsParser.computeFps(last, count, now - prevTimeMs)
                        mainHandler.post { renderBadgeText() }
                    }
                    prevCount = count
                    prevTimeMs = now
                }
                delay(FPS_POLL_INTERVAL_MS)
            }
        }
    }

    private fun stopFpsLoop() {
        fpsJob?.cancel()
        fpsJob = null
    }

    private fun readDisplayHz() {
        val hz = runCatching {
            displayManager.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate?.roundToInt() ?: 0
        }.getOrDefault(0)
        if (hz > 0) {
            currentHz = hz
        }
    }

    private fun renderBadgeText() {
        val view = badgeView ?: return
        val hzText = if (currentHz > 0) "$currentHz Hz" else "— Hz"
        val fpsText = currentFps?.let { "$it FPS" } ?: "— FPS"
        view.text = when (displayMode) {
            OverlayDisplayMode.HZ_ONLY -> hzText
            OverlayDisplayMode.FPS_ONLY -> fpsText
            OverlayDisplayMode.HZ_AND_FPS -> "$hzText · $fpsText"
        }
    }

    private fun createBadgeView(): TextView {
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(50).toFloat()
            setColor(COLOR_BG)
            setStroke(dp(1), COLOR_ACCENT)
        }
        return TextView(context).apply {
            background = bg
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            fontFeatureSettings = "tnum"
            setTextColor(COLOR_ACCENT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(dp(8), dp(4), dp(8), dp(4))
            width = dp(68)
            gravity = Gravity.CENTER
            maxLines = 1
            text = "— FPS"
        }
    }

    private fun updateBadgeBorder(view: TextView, movable: Boolean) {
        val bg = view.background as? GradientDrawable ?: return
        bg.setStroke(dp(1), COLOR_ACCENT)
    }

    private fun registerDisplayListener() {
        if (listenerRegistered) return
        displayManager.registerDisplayListener(displayListener, mainHandler)
        listenerRegistered = true
    }

    private fun unregisterDisplayListener() {
        if (!listenerRegistered) return
        runCatching { displayManager.unregisterDisplayListener(displayListener) }
        listenerRegistered = false
    }

    private fun registerScreenReceiver() {
        if (screenReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        screenReceiverRegistered = runCatching {
            ContextCompat.registerReceiver(
                context,
                screenStateReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            true
        }.getOrDefault(false)
    }

    private fun unregisterScreenReceiver() {
        if (!screenReceiverRegistered) return
        runCatching { context.unregisterReceiver(screenStateReceiver) }
        screenReceiverRegistered = false
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        context.resources.displayMetrics
    ).roundToInt()

    companion object {
        private const val SURFACE_FLINGER_PAGE_FLIP_CMD = "service call SurfaceFlinger 1013"
        private const val FPS_POLL_INTERVAL_MS = 1000L
        private const val DEFAULT_X_DP = 12
        private const val DEFAULT_Y_DP = 40
        private val COLOR_BG = Color.parseColor("#E00E0E11")
        private val COLOR_BORDER = Color.parseColor("#FF1C1C21")
        private val COLOR_ACCENT = Color.parseColor("#FFFF1E56")
    }
}
