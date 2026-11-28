package app.lattice.ui

import org.junit.Assert.*
import org.junit.Test

class SidebarDestinationTest {
    @Test fun slowReleaseUsesCurrentFingerPosition() {
        assertFalse(sidebarDestination(.49f,0f,400f))
        assertTrue(sidebarDestination(.51f,0f,400f))
    }
    @Test fun flingUsesDirectionEvenWhenPastTheMidpoint() {
        assertTrue(sidebarDestination(.12f,700f,400f))
        assertFalse(sidebarDestination(.88f,-700f,400f))
    }
    @Test fun subthresholdVelocityCannotReverseTheChosenSide() {
        assertFalse(sidebarDestination(.2f,399f,400f))
        assertTrue(sidebarDestination(.8f,-399f,400f))
    }
}
