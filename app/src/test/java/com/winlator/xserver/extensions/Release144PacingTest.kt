package com.winlator.xserver.extensions

import org.junit.Assert.*
import org.junit.Test

class Release144PacingTest {
    @Test fun concurrentSwapchainImagesShareOneStallTimer() {
        val holds = PresentIdleHolds(60_000)
        val before = PresentIdleHolds.TIMER.queue.size
        try {
            repeat(12) { holds.hold {} }
            assertEquals(before + 1, PresentIdleHolds.TIMER.queue.size)
        } finally { holds.releaseAll() }
        assertEquals(before, PresentIdleHolds.TIMER.queue.size)
    }

    @Test fun duplicateVsyncCannotReturnAnotherSwapchainImage() {
        val core = VsyncPacingCore<Int>()
        core.setLimit(60)
        repeat(3) { core.schedule(1, it, false) }
        assertEquals(listOf(0), core.onVsync(1_000_000_000))
        assertTrue(core.onVsync(1_000_000_000).isEmpty())
        assertTrue(core.onVsync(999_000_000).isEmpty())
        assertEquals(listOf(1), core.onVsync(1_016_666_667))
    }
}
