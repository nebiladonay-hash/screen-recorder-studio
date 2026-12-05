package com.screenrecorderstudio.app.capture

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.provider.Settings
import kotlin.math.max
import com.screenrecorderstudio.app.R

/**
 * Full-screen transparent annotation layer. In pass-through mode the overlay is not
 * touchable, so the underlying app and recorder controls continue to receive taps.
 * Drawing mode is explicitly entered and exited by the user.
 */
class ScreenDrawingOverlayController(
    context: Context,
    private val onError: (String) -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val windowManager = appContext.getSystemService(WindowManager::class.java)
    private val density = appContext.resources.displayMetrics.density
    private val drawingView = DrawingView(appContext)
    private val toolbar = LinearLayout(appContext).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(6), dp(5), dp(6), dp(5))
        background = GradientDrawable().apply {
            setColor(0xE6222227.toInt())
            cornerRadius = dp(18).toFloat()
        }
    }
    private val root = FrameLayout(appContext).apply {
        setBackgroundColor(Color.TRANSPARENT)
        addView(drawingView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
        addView(
            toolbar,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            ).apply {
                topMargin = dp(18)
            }
        )
    }
    private var layoutParams: WindowManager.LayoutParams? = null
    private var attached = false
    private var drawingEnabled = false
    private var selectedColor = Color.RED
    private var eraserEnabled = false
    private var eraserButton: ImageButton? = null

    init {
        addTool("Red", 0xFFE53935.toInt()) { selectColor(Color.RED) }
        addTool("Yellow", 0xFFFFD54F.toInt()) { selectColor(0xFFFFD54F.toInt()) }
        addTool("Cyan", 0xFF4DD0E1.toInt()) { selectColor(0xFF4DD0E1.toInt()) }
        addAction("Undo") { drawingView.undo() }
        addEraserAction()
        addAction("Clear") { drawingView.clear() }
        addAction("Done") { setDrawingEnabled(false) }
    }

    fun show(): Boolean {
        if (attached) return true
        if (!Settings.canDrawOverlays(appContext)) {
            onError("Allow Screen Recorder Studio to display over other apps before using screen drawing.")
            return false
        }
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
        }
        return try {
            windowManager.addView(root, params)
            layoutParams = params
            attached = true
            setDrawingEnabled(true)
            true
        } catch (error: Exception) {
            onError("Unable to open drawing overlay: ${error.message ?: error.javaClass.simpleName}")
            false
        }
    }

    fun toggleDrawingMode() {
        if (!attached) {
            show()
            return
        }
        setDrawingEnabled(!drawingEnabled)
    }

    fun setDrawingEnabled(enabled: Boolean) {
        if (!attached || drawingEnabled == enabled) return
        drawingEnabled = enabled
        toolbar.visibility = if (enabled) View.VISIBLE else View.GONE
        val params = layoutParams ?: return
        if (enabled) {
            params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            params.alpha = 1f
        } else {
            // Android 12 blocks touch pass-through through opaque, non-touchable
            // application overlays. Keep annotations visible but below its 0.8
            // obscuring-opacity threshold while the drawing surface is inactive.
            params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            params.alpha = 0.75f
        }
        runCatching { windowManager.updateViewLayout(root, params) }
            .onFailure { onError("Unable to change drawing mode: ${it.message ?: it.javaClass.simpleName}") }
    }

    fun hide() {
        if (!attached) return
        drawingEnabled = false
        runCatching { windowManager.removeView(root) }
        layoutParams = null
        attached = false
    }

    private fun selectColor(color: Int) {
        selectedColor = color
        drawingView.setColor(color)
    }

    private fun addTool(label: String, color: Int, onClick: () -> Unit) {
        val chip = textChip(label, color, Color.BLACK, onClick)
        toolbar.addView(chip, LinearLayout.LayoutParams(dp(42), dp(34)).apply {
            marginEnd = dp(3)
        })
    }

    private fun addEraserAction() {
        val button = ImageButton(appContext).apply {
            contentDescription = "Enable eraser"
            setImageResource(R.drawable.ic_eraser)
            setColorFilter(Color.WHITE)
            setPadding(dp(8), dp(5), dp(8), dp(5))
            background = GradientDrawable().apply {
                setColor(0xFF424248.toInt())
                cornerRadius = dp(9).toFloat()
            }
            setOnClickListener {
                eraserEnabled = !eraserEnabled
                drawingView.setEraserEnabled(eraserEnabled)
                contentDescription = if (eraserEnabled) "Disable eraser" else "Enable eraser"
                background = GradientDrawable().apply {
                    setColor(if (eraserEnabled) 0xFFE53935.toInt() else 0xFF424248.toInt())
                    cornerRadius = dp(9).toFloat()
                }
            }
        }
        eraserButton = button
        toolbar.addView(button, LinearLayout.LayoutParams(dp(38), dp(34)).apply {
            marginEnd = dp(3)
        })
    }

    private fun addAction(label: String, onClick: () -> Unit) {
        val action = textChip(label, 0xFF424248.toInt(), Color.WHITE, onClick)
        toolbar.addView(action, LinearLayout.LayoutParams(dp(if (label == "Done") 48 else 44), dp(34)).apply {
            marginEnd = dp(3)
        })
    }

    private fun textChip(label: String, backgroundColor: Int, foregroundColor: Int, onClick: () -> Unit) =
        TextView(appContext).apply {
            text = label
            textSize = 11f
            setTextColor(foregroundColor)
            gravity = Gravity.CENTER
            setPadding(dp(4), 0, dp(4), 0)
            background = GradientDrawable().apply {
                setColor(backgroundColor)
                cornerRadius = dp(9).toFloat()
            }
            setOnClickListener { onClick() }
        }

    private fun dp(value: Int): Int = (value * density).toInt().coerceAtLeast(1)

    private class DrawingView(context: Context) : View(context) {
        private data class Stroke(val path: Path, val paint: Paint)
        private val strokes = mutableListOf<Stroke>()
        private var eraserEnabled = false
        private var currentPath: Path? = null
        private var currentPaint: Paint? = null
        private var color = Color.RED
        private val strokeWidthPx = max(3f, context.resources.displayMetrics.density * 4f)

        init {
            // CLEAR must operate on the annotation layer only, never the captured screen.
            setLayerType(View.LAYER_TYPE_SOFTWARE, null)
        }

        fun setEraserEnabled(enabled: Boolean) {
            eraserEnabled = enabled
        }

        fun setColor(value: Int) {
            color = value
        }

        fun undo() {
            if (strokes.isNotEmpty()) {
                strokes.removeAt(strokes.lastIndex)
                invalidate()
            }
        }

        fun clear() {
            strokes.clear()
            currentPath = null
            currentPaint = null
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            strokes.forEach { canvas.drawPath(it.path, it.paint) }
            val path = currentPath
            val paint = currentPaint
            if (path != null && paint != null) canvas.drawPath(path, paint)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val path = Path().apply { moveTo(event.x, event.y) }
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeCap = Paint.Cap.ROUND
                        strokeJoin = Paint.Join.ROUND
                        strokeWidth = strokeWidthPx
                        this.color = this@DrawingView.color
                        xfermode = if (eraserEnabled) PorterDuffXfermode(PorterDuff.Mode.CLEAR) else null
                    }
                    currentPath = path
                    currentPaint = paint
                    strokes += Stroke(path, paint)
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    currentPath?.lineTo(event.x, event.y)
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    currentPath = null
                    currentPaint = null
                    invalidate()
                    return true
                }
            }
            return true
        }
    }
}
