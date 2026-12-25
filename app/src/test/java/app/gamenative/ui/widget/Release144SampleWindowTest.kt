package app.gamenative.ui.widget

import org.junit.Assert.*
import org.junit.Test

class Release144SampleWindowTest {
    @Test fun processExitCannotSubtractCpuTimeFromTheLiveWineProcesses() {
        assertEquals(20L, SystemMetricsSources.deltaTicks(mapOf(1 to 100L, 2 to 800L), mapOf(1 to 120L)))
        assertEquals(10L, SystemMetricsSources.deltaTicks(mapOf(1 to 100L), mapOf(1 to 10L, 2 to 10L)))
        assertEquals(70L, SystemMetricsSources.processCpuTicks("7 (WoW a ) b) S 1 1 0 0 0 0 0 0 0 0 40 30 0"))
    }

    @Test fun simultaneousHudAndDiagnosticsShareOneProbeAndCanRetry() {
        var time = 0L
        var calls = 0
        val window = KgslCounters.SampleWindow({ time }) {
            calls++
            if (calls == 1) null else KgslCounters.Sample(time, 0, 0, 0, 825)
        }
        val threads = List(8) { Thread { window.read() } }
        threads.forEach { it.start() }; threads.forEach { it.join() }
        assertEquals(1, calls)
        time = 500_000_000L
        assertEquals(825, window.read()?.directMhz)
        assertSame(window.read(), window.read())
        assertEquals(2, calls)
    }

    @Test fun loadOnlyHudSkipsFrequencyFiles() {
        var sysfs = 0
        val sampler = CpuUsageSampler({ if (it != "/proc/stat") sysfs++; null }, 8)
        assertNull(sampler.sample(includeFrequency = false))
        assertEquals(0, sysfs)
    }

    @Test fun deniedSysfsClockIsRetriedAfterBackoff() {
        var now = 0L
        var reads = 0
        val sampler = HardwareClockSampler(java.io.File("/none"), emptyList(), listOf(java.io.File("/fake/gpuclk")), emptyList())
        sampler.clockMs = { now }
        sampler.readLong = { if (++reads == 1) null else 800_000_000L }
        sampler.readCounters = { null }
        assertNull(sampler.gpuMHz())
        now = 1_000
        assertNull(sampler.gpuMHz())
        now = 10_000
        assertEquals(800, sampler.gpuMHz())
    }
}
