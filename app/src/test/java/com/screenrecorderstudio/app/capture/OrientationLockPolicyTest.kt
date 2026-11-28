package com.screenrecorderstudio.app.capture

import org.junit.Assert.assertEquals
import org.junit.Test

class OrientationLockPolicyTest {
    @Test fun acceptsAllAndroidDisplayRotations() {
        for (rotation in 0..3) assertEquals(rotation, OrientationLockPolicy.normalizeRotation(rotation))
    }
    @Test fun boundsInvalidRotationValues() {
        assertEquals(0, OrientationLockPolicy.normalizeRotation(-1))
        assertEquals(3, OrientationLockPolicy.normalizeRotation(4))
    }
    @Test fun preservesAutoRotateOriginalState() {
        assertEquals(1, OrientationLockPolicy.normalizeAutoRotate(1))
        assertEquals(0, OrientationLockPolicy.normalizeAutoRotate(0))
        assertEquals(0, OrientationLockPolicy.normalizeAutoRotate(-1))
    }
}
