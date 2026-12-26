package com.winlator.xserver.extensions

import org.junit.Assert.*
import org.junit.Test

class WowCadence148RegressionTest {
    @Test fun aSingleShortCallbackCannotPoisonTheNextSixteenRefreshes() {
        val core = VsyncPacingCore<Int>()
        core.setLimit(60)
        var now = 1_000_000_000L
        core.onVsync(now)
        repeat(16) {
            now += 16_666_667L
            core.onVsync(now)
        }
        now += 5_000_000L
        core.onVsync(now)
        assertEquals(16_666_667L, core.periodNs())
        repeat(12) {
            now += 16_666_667L
            core.schedule(1, it, false)
            assertEquals(listOf(it), core.onVsync(now))
        }
    }

    @Test fun twentyFourFpsStaysLockedToEveryFifthRefreshAt119Point88Hz() {
        val core = VsyncPacingCore<Int>()
        core.setLimit(24)
        val period = 8_341_675L
        var now = 1_000_000_000L
        core.onVsync(now)
        repeat(20) {
            now += period
            core.onVsync(now)
        }
        val released = mutableListOf<Int>()
        for (frame in 0 until 1250) {
            now += period
            if (!core.hasPending()) core.schedule(1, frame, false)
            if (core.onVsync(now).isNotEmpty()) released += frame
        }
        assertTrue(released.zipWithNext().all { (first, second) -> second - first == 5 })
    }
}
