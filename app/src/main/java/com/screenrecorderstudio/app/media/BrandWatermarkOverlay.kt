package com.screenrecorderstudio.app.media

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.Typeface
import androidx.media3.effect.CanvasOverlay

/**
 * Discreet, timestamp-driven brand watermark. Each export frame is rendered independently,
 * and placement changes only at fixed time intervals to avoid flicker or random movement.
 */
internal object WatermarkPositionPolicy {
    const val POSITION_INTERVAL_US = 6_000_000L

    fun cornerIndex(presentationTimeUs: Long): Int {
        val safeTimestamp = presentationTimeUs.coerceAtLeast(0L)
        return ((safeTimestamp / POSITION_INTERVAL_US) % 4L).toInt()
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class BrandWatermarkOverlay : CanvasOverlay(true) {
    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(112, 0, 0, 0)
        style = Paint.Style.FILL
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(206, 255, 255, 255)
        style = Paint.Style.FILL
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val bounds = RectF()

    override fun onDraw(canvas: Canvas, presentationTimeUs: Long) {
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        val width = canvas.width.toFloat()
        val height = canvas.height.toFloat()
        if (width <= 0f || height <= 0f) return

        val textSize = (minOf(width, height) * 0.023f).coerceIn(14f, 32f)
        textPaint.textSize = textSize
        val paddingX = textSize * 0.72f
        val paddingY = textSize * 0.42f
        val boxWidth = textPaint.measureText(LABEL) + paddingX * 2f
        val boxHeight = textSize + paddingY * 2f
        val marginX = (width * 0.045f).coerceAtLeast(12f)
        val marginY = (height * 0.045f).coerceAtLeast(12f)

        val left = when (WatermarkPositionPolicy.cornerIndex(presentationTimeUs)) {
            0, 3 -> marginX
            else -> width - marginX - boxWidth
        }
        val top = when (WatermarkPositionPolicy.cornerIndex(presentationTimeUs)) {
            0, 2 -> marginY
            else -> height - marginY - boxHeight
        }

        bounds.set(left, top, left + boxWidth, top + boxHeight)
        canvas.drawRoundRect(bounds, boxHeight * 0.42f, boxHeight * 0.42f, backgroundPaint)
        val baseline = top + paddingY + textSize * 0.79f
        canvas.drawText(LABEL, left + paddingX, baseline, textPaint)
    }

    private companion object {
        const val LABEL = "Screen Recorder Studio"
    }
}
