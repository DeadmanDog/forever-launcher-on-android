package com.winlator.xserver.extensions

import org.junit.Assert.assertTrue
import org.junit.Test

class WowPacingRoundRegressionTest {
    @Test fun recreatedRendererCanPublishTheSameWindowNumberAtANewRefreshRate() {
        val align = PresentPhaseAlign()
        val oldPeriod = 16_666_667L
        val nextPeriod = 8_333_333L
        assertTrue(align.update(1, 500_000, 900, oldPeriod) > nextPeriod)
        val actual = align.update(1, 500_000, 900, nextPeriod)
        assertTrue("the delay crossed the new display period: $actual", actual in 0 until nextPeriod)
    }
}
