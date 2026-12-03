package com.screenrecorderstudio.app.capture

import kotlin.math.max

/**
 * Pure Camera2 TextureView transform math.
 *
 * TextureView accounts for sensor orientation, but the app must still account
 * for display rotation and scale the camera buffer to the current preview bounds.
 */
internal object FacecamPreviewTransformPolicy {
    data class Transform(
        val scaleX: Float,
        val scaleY: Float,
        val displayRotationDegrees: Int
    )

    fun calculate(
        viewWidth: Float,
        viewHeight: Float,
        bufferWidth: Int,
        bufferHeight: Int,
        sensorOrientationDegrees: Int,
        displayRotationDegrees: Int,
        isFrontFacing: Boolean
    ): Transform {
        val displayRotation = normalizeRotation(displayRotationDegrees)
        if (
            !viewWidth.isFinite() || !viewHeight.isFinite() ||
            viewWidth <= 0f || viewHeight <= 0f ||
            bufferWidth <= 0 || bufferHeight <= 0
        ) {
            return Transform(1f, 1f, displayRotation)
        }

        val sensorOrientation = normalizeRotation(sensorOrientationDegrees)
        val displaySign = if (isFrontFacing) 1 else -1
        val relativeRotation = normalizeRotation(
            sensorOrientation - displayRotation * displaySign
        )
        val rotationRequired = relativeRotation % 180 != 0

        val scaleX: Float
        val scaleY: Float
        if (sensorOrientation == 0) {
            scaleX = if (!rotationRequired) {
                viewWidth / bufferHeight
            } else {
                viewWidth / bufferWidth
            }
            scaleY = if (!rotationRequired) {
                viewHeight / bufferWidth
            } else {
                viewHeight / bufferHeight
            }
        } else {
            scaleX = if (rotationRequired) {
                viewWidth / bufferHeight
            } else {
                viewWidth / bufferWidth
            }
            scaleY = if (rotationRequired) {
                viewHeight / bufferWidth
            } else {
                viewHeight / bufferHeight
            }
        }

        if (!scaleX.isFinite() || !scaleY.isFinite() || scaleX <= 0f || scaleY <= 0f) {
            return Transform(1f, 1f, displayRotation)
        }

        val finalScale = max(scaleX, scaleY)
        val matrixScaleX: Float
        val matrixScaleY: Float
        if (rotationRequired) {
            matrixScaleX = finalScale / scaleX
            matrixScaleY = finalScale / scaleY
        } else {
            matrixScaleX = (viewHeight / viewWidth) / scaleY * finalScale
            matrixScaleY = (viewWidth / viewHeight) / scaleX * finalScale
        }

        return Transform(matrixScaleX, matrixScaleY, displayRotation)
    }

    private fun normalizeRotation(degrees: Int): Int =
        ((degrees % 360) + 360) % 360
}
