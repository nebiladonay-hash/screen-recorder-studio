package com.screenrecorderstudio.app.capture

import org.junit.Assert.assertEquals
import org.junit.Test

class FacecamPreviewTransformPolicyTest {
    @Test
    fun frontCameraPortraitUsesSensorAwareCenterCrop() {
        val transform = FacecamPreviewTransformPolicy.calculate(
            viewWidth = 180f,
            viewHeight = 180f,
            bufferWidth = 640,
            bufferHeight = 480,
            sensorOrientationDegrees = 270,
            displayRotationDegrees = 0,
            isFrontFacing = true
        )

        assertEquals(1f, transform.scaleX, 0.0001f)
        assertEquals(1.3333333f, transform.scaleY, 0.0001f)
        assertEquals(0, transform.displayRotationDegrees)
    }

    @Test
    fun frontCameraLandscapeAppliesDisplayRotationAndCorrectAspectScaling() {
        val transform = FacecamPreviewTransformPolicy.calculate(
            viewWidth = 180f,
            viewHeight = 135f,
            bufferWidth = 640,
            bufferHeight = 480,
            sensorOrientationDegrees = 270,
            displayRotationDegrees = 90,
            isFrontFacing = true
        )

        assertEquals(0.75f, transform.scaleX, 0.0001f)
        assertEquals(1.3333333f, transform.scaleY, 0.0001f)
        assertEquals(90, transform.displayRotationDegrees)
    }

    @Test
    fun backCameraUsesOppositeDisplayRotationSign() {
        val transform = FacecamPreviewTransformPolicy.calculate(
            viewWidth = 180f,
            viewHeight = 135f,
            bufferWidth = 640,
            bufferHeight = 480,
            sensorOrientationDegrees = 90,
            displayRotationDegrees = 0,
            isFrontFacing = false
        )

        assertEquals(1f, transform.scaleX, 0.0001f)
        assertEquals(1.7777778f, transform.scaleY, 0.0001f)
        assertEquals(0, transform.displayRotationDegrees)
    }

    @Test
    fun zeroSensorOrientationUsesUnrotatedSensorScalingPath() {
        val transform = FacecamPreviewTransformPolicy.calculate(
            viewWidth = 180f,
            viewHeight = 135f,
            bufferWidth = 640,
            bufferHeight = 480,
            sensorOrientationDegrees = 0,
            displayRotationDegrees = 0,
            isFrontFacing = true
        )

        assertEquals(1.3333333f, transform.scaleX, 0.0001f)
        assertEquals(1.3333333f, transform.scaleY, 0.0001f)
    }

    @Test
    fun reversePortraitRotationIsNormalizedAndPreserved() {
        val transform = FacecamPreviewTransformPolicy.calculate(
            viewWidth = 180f,
            viewHeight = 135f,
            bufferWidth = 640,
            bufferHeight = 480,
            sensorOrientationDegrees = 270,
            displayRotationDegrees = 180,
            isFrontFacing = true
        )

        assertEquals(1f, transform.scaleX, 0.0001f)
        assertEquals(1.7777778f, transform.scaleY, 0.0001f)
        assertEquals(180, transform.displayRotationDegrees)
    }

    @Test
    fun invalidDimensionsReturnIdentityScaleWithoutCrashing() {
        val transform = FacecamPreviewTransformPolicy.calculate(
            viewWidth = 0f,
            viewHeight = 135f,
            bufferWidth = 640,
            bufferHeight = 480,
            sensorOrientationDegrees = 270,
            displayRotationDegrees = 450,
            isFrontFacing = true
        )

        assertEquals(1f, transform.scaleX, 0.0001f)
        assertEquals(1f, transform.scaleY, 0.0001f)
        assertEquals(90, transform.displayRotationDegrees)
    }
}
