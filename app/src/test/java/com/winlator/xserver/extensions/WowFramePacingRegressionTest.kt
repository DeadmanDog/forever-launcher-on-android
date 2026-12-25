package com.winlator.xserver.extensions

import org.junit.Assert.*
import org.junit.Test

class WowFramePacingRegressionTest {
    @Test fun startupDoesNotReturnTwoBuffersToA120FpsGameBeforeSeeingThe120HzPanel() {
        val pacer = VsyncPacingCore<Int>()
        pacer.setLimit(120)
        repeat(4) { pacer.schedule(1, it, false) }
        val start = 1_000_000_000L
        assertEquals(listOf(0), pacer.onVsync(start))
        assertEquals(listOf(1), pacer.onVsync(start + 8_333_333))
        assertEquals(listOf(2), pacer.onVsync(start + 2 * 8_333_333))
    }

    @Test fun afterMeasuringA60HzPanelASaved120FpsLimitStillReturnsTwoBuffersPerRefresh() {
        val pacer = VsyncPacingCore<Int>()
        pacer.setLimit(120)
        repeat(7) { pacer.schedule(1, it, false) }
        val start = 1_000_000_000L
        pacer.onVsync(start)
        assertEquals(2, pacer.onVsync(start + 16_666_667).size)
        assertEquals(2, pacer.onVsync(start + 2 * 16_666_667).size)
    }

    @Test fun nativeConcurrentSampleCannotConsumeTheNextValidPhaseWindow() {
        val align = PresentPhaseAlign()
        val refresh = 16_666_667L
        // phaseStats reports zero concentration if a concurrent publication prevented a consistent read.
        assertEquals(0L, align.update(7, 500_000, 0, refresh))
        val retry = align.update(7, 500_000, 900, refresh)
        val clean = PresentPhaseAlign().update(7, 500_000, 900, refresh)
        assertTrue(clean > 0)
        assertEquals(clean, retry)
    }

    @Test fun transientReadFailureDoesNotUseUpTheSettlingWindow() {
        val align = PresentPhaseAlign(3_000_000L)
        val refresh = 8_333_333L
        assertEquals(3_000_000L, align.update(7, 500_000, 0, refresh))
        assertEquals(3_000_000L, align.update(8, 500_000, 900, refresh))
        assertEquals(0L, align.update(9, 500_000, 900, refresh))
    }
}
