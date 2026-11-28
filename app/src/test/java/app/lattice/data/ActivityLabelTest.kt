package app.lattice.data

import app.lattice.ui.durationLabel
import org.junit.Assert.assertEquals
import org.junit.Test

class ActivityLabelTest {
    @Test fun actualDurationsUseHumanReadableUnitsWithoutInventingElapsedTime() {
        assertEquals("0.0 seconds",durationLabel(-1))
        assertEquals("0.4 seconds",durationLabel(400))
        assertEquals("1 second",durationLabel(1_000))
        assertEquals("59 seconds",durationLabel(59_999))
        assertEquals("1 minute",durationLabel(60_000))
        assertEquals("1 minute 12 seconds",durationLabel(72_000))
        assertEquals("1 hour 2 minutes 3 seconds",durationLabel(3_723_000))
    }
}
