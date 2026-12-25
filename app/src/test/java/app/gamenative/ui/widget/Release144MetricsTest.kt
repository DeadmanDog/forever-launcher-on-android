package app.gamenative.ui.widget

import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class Release144MetricsTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun olderCallbackCannotStretchNextFrame() {
        val s = FrameTimeStats(onDemand = false)
        val t = 1_000_000_000L
        repeat(40) { s.record(t + it * 16_000_000L) }
        s.record(t + 20 * 16_000_000L)
        s.record(t + 40 * 16_000_000L)
        assertEquals(62.5f, s.reading(t + 40 * 16_000_000L)!!.low01Fps, 0.01f)
    }

    @Test fun readingCannotIncludeFramesFromAfterItsTimestamp() {
        val s = FrameTimeStats(onDemand = false)
        repeat(50) { s.record(1_000_000_000L + it * 16_000_000L) }
        assertEquals(30, s.reading(1_000_000_000L + 30 * 16_000_000L)!!.frames)
    }

    @Test fun disabledRowsNeverWaitForTheStatsReaderMonitor() {
        val s = FrameTimeStats()
        val done = java.util.concurrent.CountDownLatch(1)
        val thread = Thread { s.record(1_000_000_000); done.countDown() }
        val returned = synchronized(s) { thread.start(); done.await(2, java.util.concurrent.TimeUnit.SECONDS) }
        thread.join()
        assertTrue(returned)
    }

    @Test fun guestTicksAlreadyIncludedInUserAreNotCountedTwice() {
        var line = "cpu 100 0 0 100 0 0 0 0 10 0"
        val sampler = CpuUsageSampler({ if (it == "/proc/stat") line else null }, 1)
        sampler.sample()
        line = "cpu 150 0 0 150 0 0 0 0 60 0"
        assertEquals(50, sampler.sample()!!.percent)
    }

    @Test fun percentDecimalsDoNotJoinTheDigits() {
        val f = temp.newFile()
        f.writeText("42.5 %\n")
        assertEquals(43, SystemMetricsSources.readPercentFromLine(f.path))
        f.writeText("-1\n")
        assertNull(SystemMetricsSources.readPercentFromLine(f.path))
    }

    @Test fun directGpuSampleIsAlreadyACompleteMeasurement() {
        val s = HardwareClockSampler(temp.root, emptyList(), emptyList(), emptyList())
        s.readCounters = { KgslCounters.Sample(5_000_000, 0, 0, 0, 825) }
        assertEquals(825, s.gpuMHz())
    }

    @Test fun deniedGpuClockNodesAreNotOpenedEveryTick() {
        val s = HardwareClockSampler(temp.root, emptyList(), listOf(temp.newFile()), emptyList())
        var tries = 0
        s.readLong = { tries++; null }
        s.readCounters = { null }
        repeat(5) { s.gpuMHz() }
        assertEquals(1, tries)
    }
}
