package com.screenrecorderstudio.app.media

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlaySettings
import kotlin.math.ceil
import kotlin.math.min

/**
 * Discreet, premium beveled brand mark. A narrow specular highlight sweeps
 * across the badge on a short loop; frames are pre-rendered to avoid doing
 * bitmap allocation or gradient work on the export frame thread.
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
    private var badgeFrames: List<Bitmap> = emptyList()

    override fun configure(videoSize: Size) {
        super.configure(videoSize)
        releaseFrames()

        val frameWidth = videoSize.width.toFloat()
        val frameHeight = videoSize.height.toFloat()
        val textSize = (min(frameWidth, frameHeight) * 0.023f).coerceIn(14f, 32f)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            this.textSize = textSize
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            style = Paint.Style.FILL
            setShadowLayer(textSize * 0.12f, 0f, textSize * 0.10f, Color.argb(210, 0, 0, 0))
        }
        val paddingX = textSize * 0.78f
        val paddingY = textSize * 0.52f
        val textWidth = textPaint.measureText(LABEL)
        val badgeWidth = ceil(textWidth + paddingX * 2f + textSize * 0.55f).toInt().coerceAtLeast(1)
        val badgeHeight = ceil(textSize + paddingY * 2f).toInt().coerceAtLeast(1)
        val radius = badgeHeight * 0.34f
        val baseline = (badgeHeight - textSize) / 2f - textPaint.fontMetrics.ascent

        badgeFrames = (0 until FRAME_COUNT).map { frame ->
            val bitmap = Bitmap.createBitmap(badgeWidth, badgeHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val bounds = RectF(1f, 1f, badgeWidth - 1f, badgeHeight - 1f)
            val shape = Path().apply { addRoundRect(bounds, radius, radius, Path.Direction.CW) }

            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                style = Paint.Style.FILL
                setShadowLayer(textSize * 0.30f, 0f, textSize * 0.16f, Color.argb(170, 0, 0, 0))
            }
            canvas.drawRoundRect(bounds, radius, radius, shadowPaint)

            val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, 0f, badgeHeight.toFloat(),
                    intArrayOf(
                        Color.rgb(76, 79, 84),
                        Color.rgb(35, 37, 41),
                        Color.rgb(13, 14, 17)
                    ),
                    floatArrayOf(0f, 0.48f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawPath(shape, basePaint)

            val bevelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = (textSize * 0.075f).coerceAtLeast(1f)
                shader = LinearGradient(
                    0f, bounds.top, 0f, bounds.bottom,
                    intArrayOf(Color.argb(235, 255, 255, 255), Color.argb(38, 255, 255, 255), Color.argb(150, 0, 0, 0)),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawPath(shape, bevelPaint)

            val inset = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(105, 255, 255, 255)
                style = Paint.Style.STROKE
                strokeWidth = 1f
            }
            val inner = RectF(bounds).apply { inset(textSize * 0.10f, textSize * 0.10f) }
            canvas.drawRoundRect(inner, radius * 0.82f, radius * 0.82f, inset)

            val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(229, 57, 53)
                strokeWidth = (textSize * 0.11f).coerceAtLeast(1.5f)
                strokeCap = Paint.Cap.ROUND
            }
            canvas.drawLine(
                bounds.left + radius * 0.7f,
                bounds.bottom - textSize * 0.10f,
                bounds.right - radius * 0.7f,
                bounds.bottom - textSize * 0.10f,
                accentPaint
            )

            val embossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(115, 0, 0, 0)
                this.textSize = textPaint.textSize
                typeface = textPaint.typeface
            }
            canvas.drawText(LABEL, paddingX, baseline + textSize * 0.055f, embossPaint)
            canvas.drawText(LABEL, paddingX, baseline, textPaint)

            // A moving, soft-edged specular reflection clipped to the badge.
            val phase = frame.toFloat() / (FRAME_COUNT - 1).toFloat()
            val sweepCenter = -badgeWidth * 0.35f + phase * badgeWidth * 1.70f
            val sweepWidth = badgeWidth * 0.24f
            val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    sweepCenter - sweepWidth,
                    0f,
                    sweepCenter + sweepWidth,
                    0f,
                    intArrayOf(
                        Color.TRANSPARENT,
                        Color.argb(18, 255, 255, 255),
                        Color.argb(105, 255, 255, 255),
                        Color.argb(18, 255, 255, 255),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.30f, 0.50f, 0.70f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            val save = canvas.save()
            canvas.clipPath(shape)
            canvas.drawRect(0f, 0f, badgeWidth.toFloat(), badgeHeight.toFloat(), glossPaint)
            canvas.restoreToCount(save)

            bitmap
        }
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        check(badgeFrames.isNotEmpty()) { "Watermark overlay was not configured before export." }
        val frameIndex = ((presentationTimeUs.coerceAtLeast(0L) / FRAME_INTERVAL_US) % FRAME_COUNT).toInt()
        return badgeFrames[frameIndex]
    }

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
        releaseFrames()
        super.release()
    }

    private fun releaseFrames() {
        badgeFrames.forEach { if (!it.isRecycled) it.recycle() }
        badgeFrames = emptyList()
    }

    private companion object {
        const val LABEL = "Screen Recorder Studio"
        const val FRAME_COUNT = 16
        const val FRAME_INTERVAL_US = 100_000L
    }
}
