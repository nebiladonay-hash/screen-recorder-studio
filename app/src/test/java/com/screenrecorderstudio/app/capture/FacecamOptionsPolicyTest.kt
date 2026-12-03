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
    fun defaultsUnknownOrMissingShapeToRectangle() {
        assertEquals(FacecamOptionsPolicy.RECTANGLE, FacecamOptionsPolicy.normalizeShape(null))
        assertEquals(FacecamOptionsPolicy.RECTANGLE, FacecamOptionsPolicy.normalizeShape("square"))
        assertEquals(FacecamOptionsPolicy.RECTANGLE, FacecamOptionsPolicy.normalizeShape(""))
    }

    @Test
    fun facecamToggleIsAnExplicitInverseOfCurrentState() {
        assertTrue(FacecamOptionsPolicy.nextEnabled(false))
        assertFalse(FacecamOptionsPolicy.nextEnabled(true))
    }
}
