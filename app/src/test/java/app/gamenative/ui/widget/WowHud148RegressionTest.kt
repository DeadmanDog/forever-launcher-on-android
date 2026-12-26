package app.gamenative.ui.widget

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class WowHud148RegressionTest {
    @Test fun reopeningHudDoesNotCountTheUnobservedIntervalAsAFrame() {
        val stats = FrameTimeStats()
        val start = 1_000_000_000L
        stats.reading(start)
        var t = start
        while (t < start + FrameTimeStats.INTEREST_NS) {
            stats.record(t)
            t += 16_000_000
        }
        val resumed = t + 480_000_000
        while (t < resumed) {
            stats.record(t)
            t += 16_000_000
        }
        stats.reading(t)
        repeat(40) {
            stats.record(t)
            t += 16_000_000
        }
        assertEquals(62.5f, stats.reading(t)!!.low01Fps, 0.2f)
    }

    @Test fun aSharedKgslSampleDoesNotClearTheMeasuredClock() {
        val clock = HardwareClockSampler(File("/no-cpu-nodes"), emptyList(), emptyList(), emptyList())
        val first = KgslCounters.Sample(100_000_000L, -1, 0, 0)
        val next = KgslCounters.Sample(200_000_000L, -1, 80_000_000, 0)
        var sample = first
        clock.readCounters = { sample }
        assertNull(clock.gpuMHz())
        sample = next
        assertEquals(800, clock.gpuMHz())
        assertEquals(800, clock.gpuMHz())
    }
}
