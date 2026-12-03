package com.screenrecorderstudio.app.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FacecamOptionsPolicyTest {
    @Test
    fun acceptsBothSupportedFrameShapes() {
        assertEquals(FacecamOptionsPolicy.CIRCLE, FacecamOptionsPolicy.normalizeShape("circle"))
        assertEquals(FacecamOptionsPolicy.RECTANGLE, FacecamOptionsPolicy.normalizeShape("rectangle"))
    }

    @Test
    fun defaultsUnknownOrMissingShapeToCircle() {
        assertEquals(FacecamOptionsPolicy.CIRCLE, FacecamOptionsPolicy.normalizeShape(null))
        assertEquals(FacecamOptionsPolicy.CIRCLE, FacecamOptionsPolicy.normalizeShape("square"))
        assertEquals(FacecamOptionsPolicy.CIRCLE, FacecamOptionsPolicy.normalizeShape(""))
    }

    @Test
    fun facecamToggleIsAnExplicitInverseOfCurrentState() {
        assertTrue(FacecamOptionsPolicy.nextEnabled(false))
        assertFalse(FacecamOptionsPolicy.nextEnabled(true))
    }

    @Test
    fun selectingShapeStartsFacecamWhenItIsOff() {
        assertEquals(
            FacecamOptionsPolicy.ShapeSelectionAction.START,
            FacecamOptionsPolicy.actionForShapeSelection(false)
        )
    }

    @Test
    fun selectingShapeReconfiguresCameraWhenFacecamIsAlreadyOn() {
        assertEquals(
            FacecamOptionsPolicy.ShapeSelectionAction.RECONFIGURE,
            FacecamOptionsPolicy.actionForShapeSelection(true)
        )
    }
}
