package com.screenrecorderstudio.app.capture

import org.junit.Assert.assertEquals
import org.junit.Test

class TouchIndicatorPolicyTest {
    @Test fun preservesAnAlreadyEnabledSystemSetting() {
        assertEquals(TouchIndicatorPolicy.ENABLED, TouchIndicatorPolicy.normalizeOriginalValue(1))
    }

    @Test fun normalizesOtherValuesToDisabled() {
        assertEquals(TouchIndicatorPolicy.DISABLED, TouchIndicatorPolicy.normalizeOriginalValue(0))
        assertEquals(TouchIndicatorPolicy.DISABLED, TouchIndicatorPolicy.normalizeOriginalValue(-1))
        assertEquals(TouchIndicatorPolicy.DISABLED, TouchIndicatorPolicy.normalizeOriginalValue(5))
    }
}
