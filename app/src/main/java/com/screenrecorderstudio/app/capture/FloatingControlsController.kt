package com.screenrecorderstudio.app.capture

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

class FloatingControlsController(
    context: Context,
    private val onPause: () -> Unit,
    private val onResume: () -> Unit,
    private val onMark: () -> Unit,
    private val onStop: () -> Unit
) {
    private val appContext = context.applicationContext
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private var window: LinearLayout? = null
    private var expanded = false
    private var paused = false
    private var params: WindowManager.LayoutParams? = null
    private var pauseButton: TextView? = null

    fun show() {
        if (window != null || !Settings.canDrawOverlays(appContext)) return
        val root = LinearLayout(appContext).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(BACKGROUND, 18)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            elevation = dp(8).toFloat()
        }
        val header = TextView(appContext).apply {
            text = "●  REC  ·  Controls"
            contentDescription = "Recording controls. Double tap to expand or collapse. Drag to move."
            setTextColor(WHITE)
            textSize = 13f
            minHeight = dp(48)
            minWidth = dp(48)
            isFocusable = true
            isClickable = true
            setPadding(dp(12), dp(10), dp(12), dp(10))
            gravity = Gravity.CENTER
            background = rounded(ACCENT, 14)
            setOnTouchListener(dragListener())
            setOnClickListener { toggleExpanded() }
        }
        root.addView(header, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        val actions = LinearLayout(appContext).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, dp(6), 0, 0)
        }
        pauseButton = actionButton(if (paused) "Resume" else "Pause", ACCENT) {
            if (paused) onResume() else onPause()
        }
        actions.addView(pauseButton)
        actions.addView(actionButton("Add marker", DARK) { onMark() })
        actions.addView(actionButton("Stop recording", DARK) { onStop() })
        root.addView(actions)
        root.tag = actions
        val layout = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            y = dp(160)
        }
        try {
            windowManager.addView(root, layout)
            window = root
            params = layout
        } catch (_: SecurityException) {
            window = null
            params = null
        } catch (_: IllegalStateException) {
            window = null
            params = null
        } catch (_: RuntimeException) {
            window = null
            params = null
        }
    }

    fun setPaused(value: Boolean) {
        paused = value
        pauseButton?.let {
            it.text = if (paused) "Resume" else "Pause"
            it.contentDescription = if (paused) "Resume screen recording" else "Pause screen recording"
        }
    }

    fun hide() {
        val current = window ?: return
        runCatching { windowManager.removeView(current) }
        window = null
        params = null
        pauseButton = null
        expanded = false
    }

    private fun toggleExpanded() {
        val root = window ?: return
        val actions = root.tag as? LinearLayout ?: return
        expanded = !expanded
        actions.visibility = if (expanded) View.VISIBLE else View.GONE
    }

    private fun actionButton(label: String, color: Int, action: () -> Unit): TextView =
        TextView(appContext).apply {
            text = label
            contentDescription = when (label) {
                "Pause" -> "Pause screen recording"
                "Resume" -> "Resume screen recording"
                "Add marker" -> "Add recording marker"
                "Stop recording" -> "Stop screen recording"
                else -> label
            }
            textSize = 13f
            setTextColor(WHITE)
            minHeight = dp(48)
            isFocusable = true
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = rounded(color, 12)
            isClickable = true
            setOnClickListener { action() }
            val margins = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(5) }
            layoutParams = margins
        }

    private fun dragListener() = View.OnTouchListener { view, event ->
        val layout = params ?: return@OnTouchListener false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                startX = layout.x
                startY = layout.y
                moved = false
                true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = (event.rawX - downRawX).toInt()
                val dy = (event.rawY - downRawY).toInt()
                if (abs(dx) > dp(5) || abs(dy) > dp(5)) moved = true
                if (moved) {
                    val metrics = appContext.resources.displayMetrics
                    val margin = dp(12)
                    val maxX = (metrics.widthPixels - view.width - margin).coerceAtLeast(margin)
                    val maxY = (metrics.heightPixels - view.height - margin).coerceAtLeast(margin)
                    layout.x = (startX + dx).coerceIn(margin, maxX)
                    layout.y = (startY + dy).coerceIn(margin, maxY)
                    runCatching { windowManager.updateViewLayout(view, layout) }
                }
                true
            }
            MotionEvent.ACTION_UP -> {
                if (!moved) {
                    view.performClick()
                } else {
                    val metrics = appContext.resources.displayMetrics
                    val margin = dp(12)
                    val maxX = (metrics.widthPixels - view.width - margin).coerceAtLeast(margin)
                    layout.x = if (layout.x + view.width / 2 < metrics.widthPixels / 2) margin else maxX
                    layout.y = layout.y.coerceIn(
                        margin,
                        (metrics.heightPixels - view.height - margin).coerceAtLeast(margin)
                    )
                    runCatching { windowManager.updateViewLayout(view, layout) }
                }
                true
            }
            MotionEvent.ACTION_CANCEL -> true
            else -> false
        }
    }

    private var downRawX = 0f
    private var downRawY = 0f
    private var startX = 0
    private var startY = 0
    private var moved = false

    private fun dp(value: Int): Int = (value * appContext.resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radiusDp: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
    }

    companion object {
        private const val ACCENT = 0xFFB52D27.toInt()
        private const val BACKGROUND = 0xF2222222.toInt()
        private const val DARK = 0xFF45484C.toInt()
        private const val WHITE = 0xFFFFFFFF.toInt()
    }
}
