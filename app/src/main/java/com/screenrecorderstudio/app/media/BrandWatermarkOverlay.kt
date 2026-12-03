package com.screenrecorderstudio.app.media

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlaySettings
import kotlin.math.ceil
import kotlin.math.min

/**
 * Discreet watermark placed in one of four safe corners of the exported copy.
 * BitmapOverlay is available in the pinned Media3 1.5.1 effect API.
 */
internal object WatermarkPositionPolicy {
    const val POSITION_INTERVAL_US = 6_000_000L

    fun cornerIndex(presentationTimeUs: Long): Int {
        val safeTimestamp = presentationTimeUs.coerceAtLeast(0L)
        return ((safeTimestamp / POSITION_INTERVAL_US) % 4L).toInt()
    }
}

@UnstableApi
internal class BrandWatermarkOverlay : BitmapOverlay() {
    private var badgeBitmap: Bitmap? = null

    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(112, 0, 0, 0)
        style = Paint.Style.FILL
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(222, 255, 255, 255)
        style = Paint.Style.FILL
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    override fun configure(videoSize: Size) {
        super.configure(videoSize)
        badgeBitmap?.recycle()

        val frameWidth = videoSize.width.toFloat()
        val frameHeight = videoSize.height.toFloat()
        val textSize = (min(frameWidth, frameHeight) * 0.023f).coerceIn(14f, 32f)
        textPaint.textSize = textSize
        val paddingX = textSize * 0.72f
        val paddingY = textSize * 0.42f
        val badgeWidth = textPaint.measureText(LABEL) + paddingX * 2f
        val badgeHeight = textSize + paddingY * 2f

        val bitmap = Bitmap.createBitmap(
            ceil(badgeWidth).toInt().coerceAtLeast(1),
            ceil(badgeHeight).toInt().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(bitmap)
        val bounds = RectF(0f, 0f, badgeWidth, badgeHeight)
        canvas.drawRoundRect(bounds, badgeHeight * 0.42f, badgeHeight * 0.42f, backgroundPaint)
        val baseline = paddingY + textSize * 0.79f
        canvas.drawText(LABEL, paddingX, baseline, textPaint)
        badgeBitmap = bitmap
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap =
        checkNotNull(badgeBitmap) { "Watermark overlay was not configured before export." }

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
        val anchors = when (WatermarkPositionPolicy.cornerIndex(presentationTimeUs)) {
            0 -> -0.92f to 0.92f
            1 -> 0.92f to 0.92f
            2 -> 0.92f to -0.92f
            else -> -0.92f to -0.92f
        }
        val overlayAnchor = when (WatermarkPositionPolicy.cornerIndex(presentationTimeUs)) {
            0 -> -1f to 1f
            1 -> 1f to 1f
            2 -> 1f to -1f
            else -> -1f to -1f
        }
        return OverlaySettings.Builder()
            .setBackgroundFrameAnchor(anchors.first, anchors.second)
            .setOverlayFrameAnchor(overlayAnchor.first, overlayAnchor.second)
            .build()
    }

    override fun release() {
        badgeBitmap?.recycle()
        badgeBitmap = null
        super.release()
    }

    private companion object {
        const val LABEL = "Screen Recorder Studio"
    }
}
