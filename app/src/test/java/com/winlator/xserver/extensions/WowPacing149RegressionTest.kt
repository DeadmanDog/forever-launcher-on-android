package com.winlator.xserver.extensions

import org.junit.Assert.*
import org.junit.Test

class WowPacing149RegressionTest {
    @Test fun retiringTheRendererClearsItsPhaseDelay() {
        try {
            PresentPhase.setEnabled(true)
            PresentPhase.setSource { longArrayOf(1, 15000000, 800, 16666667) }
            PresentPhase.publish(6_000_000L)
            PresentPhase.setSource(null)
            assertEquals(0L, PresentPhase.offsetNs())
        } finally {
            PresentPhase.setSource(null)
            PresentPhase.setEnabled(false)
        }
    }

    @Test fun lateDriverListenerReceivesTheCurrentBackgroundState() {
        val ext = PresentExtension()
        try {
            ext.setBackground(true)
            val states = mutableListOf<Boolean>()
            ext.setBackgroundListener { states += it }
            assertEquals(listOf(true), states)
            ext.setBackground(false)
            assertEquals(listOf(true, false), states)
        } finally {
            ext.close()
        }
    }

    @Test fun aFailingIdleCallbackDoesNotStrandOtherBuffersOnRendererShutdown() {
        val idle = PresentIdleHolds(60_000)
        var released = 0
        try {
            idle.hold { throw IllegalStateException("callback failure") }
            idle.hold { released++ }
            idle.hold { released++ }
            assertThrows(IllegalStateException::class.java) { idle.releaseAll() }
            assertEquals(2, released)
            assertEquals(0, idle.size())
        } finally {
            idle.releaseAll()
        }
    }
}
