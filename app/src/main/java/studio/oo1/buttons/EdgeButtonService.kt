package studio.oo1.buttons

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.media.AudioManager
import android.os.Build
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class EdgeButtonService : AccessibilityService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager
    private lateinit var audioManager: AudioManager
    private val overlays = mutableMapOf<String, OverlayEntry>()

    private data class OverlayEntry(
        val view: EdgeHandleView,
        val params: WindowManager.LayoutParams
    )

    override fun onServiceConnected() {
        super.onServiceConnected()
        EdgeButtonStore.init(this)
        windowManager = getSystemService(WindowManager::class.java)
        audioManager = getSystemService(AudioManager::class.java)

        serviceScope.launch {
            EdgeButtonStore.state.collect { settings ->
                syncOverlays(settings)
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::windowManager.isInitialized) {
            syncOverlays(EdgeButtonStore.state.value)
        }
    }

    override fun onDestroy() {
        removeAllOverlays()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun syncOverlays(settings: EdgeButtonSettings) {
        val enabledButtons = settings.buttons.filter { it.enabled }
        val activeIds = enabledButtons.mapTo(mutableSetOf()) { it.id }

        val toRemove = overlays.keys.filter { it !in activeIds }
        for (id in toRemove) {
            removeOverlay(id)
        }

        val screenHeightPx = getScreenHeightPx()
        val widthPx = dpToPx(settings.widthDp)

        for (button in enabledButtons) {
            val heightPx = dpToPx(button.heightDp)
            val yPx = (button.positionPercent * screenHeightPx - heightPx / 2f)
                .roundToInt()
                .coerceIn(0, (screenHeightPx - heightPx).coerceAtLeast(0))
            val gravity = edgeGravity(button.edge)

            val existing = overlays[button.id]
            if (existing != null) {
                existing.view.updateConfig(
                    edge = button.edge,
                    action = button.action,
                    showIndicator = settings.showIndicator,
                    indicatorOpacity = settings.indicatorOpacity
                )
                existing.params.width = widthPx
                existing.params.height = heightPx
                existing.params.gravity = gravity
                existing.params.y = yPx
                try {
                    windowManager.updateViewLayout(existing.view, existing.params)
                } catch (_: Exception) {
                    removeOverlay(button.id)
                }
            } else {
                val params = createLayoutParams(widthPx, heightPx, gravity, yPx)
                val view = EdgeHandleView(
                    context = this,
                    onTrigger = ::executeAction
                )
                view.updateConfig(
                    edge = button.edge,
                    action = button.action,
                    showIndicator = settings.showIndicator,
                    indicatorOpacity = settings.indicatorOpacity
                )
                try {
                    windowManager.addView(view, params)
                    overlays[button.id] = OverlayEntry(view, params)
                } catch (_: Exception) {
                    // window manager may reject overlays during transient window teardown
                }
            }
        }
    }

    private fun createLayoutParams(
        widthPx: Int,
        heightPx: Int,
        gravity: Int,
        yPx: Int
    ): WindowManager.LayoutParams {
        val params = WindowManager.LayoutParams(
            widthPx,
            heightPx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = gravity
        params.x = 0
        params.y = yPx
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            params.fitInsetsTypes = 0
            params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else {
            params.flags = params.flags or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        return params
    }

    @SuppressLint("RtlHardcoded")
    private fun edgeGravity(edge: EdgeSide): Int {
        // physical buttons stay on the same side regardless of rtl layout direction
        val horizontal = if (edge == EdgeSide.LEFT) Gravity.LEFT else Gravity.RIGHT
        return Gravity.TOP or horizontal
    }

    private fun executeAction(action: ButtonAction) {
        when (action) {
            ButtonAction.POWER_DIALOG -> performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)
            ButtonAction.LOCK_SCREEN -> performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
            ButtonAction.VOLUME_UP -> audioManager.adjustVolume(AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            ButtonAction.VOLUME_DOWN -> audioManager.adjustVolume(AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
        }
    }

    private fun getScreenHeightPx(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.maximumWindowMetrics.bounds.height()
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
            metrics.heightPixels
        }
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * resources.displayMetrics.density).roundToInt().coerceAtLeast(1)
    }

    private fun removeOverlay(id: String) {
        val entry = overlays.remove(id) ?: return
        try {
            windowManager.removeView(entry.view)
        } catch (_: Exception) {
            // view may already be detached
        }
    }

    private fun removeAllOverlays() {
        val ids = overlays.keys.toList()
        for (id in ids) {
            removeOverlay(id)
        }
    }
}

private class EdgeHandleView(
    context: Context,
    private val onTrigger: (ButtonAction) -> Unit
) : View(context) {
    private val density = context.resources.displayMetrics.density
    private val swipeThresholdPx = 28f * density
    private val holdInitialDelayMs = ViewConfiguration.getKeyRepeatTimeout().toLong().coerceAtLeast(1L)
    private val holdRepeatIntervalMs = ViewConfiguration.getKeyRepeatDelay().toLong().coerceAtLeast(1L)
    private val exclusionRect = Rect()
    private val indicatorRect = RectF()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private var edge: EdgeSide = EdgeSide.RIGHT
    private var action: ButtonAction = ButtonAction.POWER_DIALOG
    private var showIndicator: Boolean = true
    private var indicatorOpacity: Float = 1.0f

    private var downRawX = 0f
    private var downRawY = 0f
    private var isTouching = false
    private var triggered = false
    private var holdFired = false
    private var canceled = false

    private val holdRunnable = object : Runnable {
        override fun run() {
            if (!isTouching || !triggered) return
            when (action) {
                ButtonAction.VOLUME_UP, ButtonAction.VOLUME_DOWN -> {
                    holdFired = true
                    onTrigger(action)
                    postDelayed(this, holdRepeatIntervalMs)
                }

                ButtonAction.LOCK_SCREEN -> {
                    holdFired = true
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    onTrigger(ButtonAction.POWER_DIALOG)
                }

                ButtonAction.POWER_DIALOG -> Unit
            }
        }
    }

    fun updateConfig(
        edge: EdgeSide,
        action: ButtonAction,
        showIndicator: Boolean,
        indicatorOpacity: Float
    ) {
        if (this.action != action) {
            stopHold()
        }
        this.edge = edge
        this.action = action
        this.showIndicator = showIndicator
        this.indicatorOpacity = indicatorOpacity
        invalidate()
        requestLayout()
    }

    override fun onDetachedFromWindow() {
        stopHold()
        super.onDetachedFromWindow()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (width > 0 && height > 0) {
            exclusionRect.set(0, 0, width, height)
            systemGestureExclusionRects = listOf(exclusionRect)
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (!showIndicator || width <= 0 || height <= 0) return

        val barWidth = (4f * density).coerceAtMost(width.toFloat())
        val verticalInset = (2f * density).coerceAtMost(height / 4f)
        val radius = barWidth / 2f
        val left = if (edge == EdgeSide.LEFT) 0f else width - barWidth
        val right = if (edge == EdgeSide.LEFT) barWidth else width.toFloat()
        val top = verticalInset
        val bottom = (height - verticalInset).coerceAtLeast(top)

        indicatorRect.set(left, top, right, bottom)
        val alpha = if (isTouching) (indicatorOpacity + 0.25f).coerceAtMost(1f) else indicatorOpacity
        fillPaint.color = Color.argb((alpha * 255).roundToInt(), 0, 0, 0)
        canvas.drawRoundRect(indicatorRect, radius, radius, fillPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                stopHold()
                downRawX = event.rawX
                downRawY = event.rawY
                isTouching = true
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!triggered && !canceled) {
                    val inwardDx = if (edge == EdgeSide.RIGHT) {
                        downRawX - event.rawX
                    } else {
                        event.rawX - downRawX
                    }
                    val absDy = abs(event.rawY - downRawY)
                    if (inwardDx >= swipeThresholdPx && inwardDx > absDy * 1.2f) {
                        triggered = true
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        when (action) {
                            ButtonAction.VOLUME_UP, ButtonAction.VOLUME_DOWN -> {
                                onTrigger(action)
                                postDelayed(holdRunnable, holdInitialDelayMs)
                            }

                            ButtonAction.LOCK_SCREEN -> {
                                // wait briefly so swipe and hold opens power menu instead of locking
                                postDelayed(holdRunnable, holdInitialDelayMs)
                            }

                            ButtonAction.POWER_DIALOG -> {
                                onTrigger(action)
                            }
                        }
                    } else if (absDy > swipeThresholdPx * 1.5f) {
                        canceled = true
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (triggered && !holdFired && action == ButtonAction.LOCK_SCREEN) {
                    onTrigger(ButtonAction.LOCK_SCREEN)
                }
                stopHold()
                invalidate()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                stopHold()
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        return super.performClick()
    }

    private fun stopHold() {
        removeCallbacks(holdRunnable)
        isTouching = false
        triggered = false
        holdFired = false
        canceled = false
    }
}
