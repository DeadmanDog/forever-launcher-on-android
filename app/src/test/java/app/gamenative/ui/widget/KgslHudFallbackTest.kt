package app.gamenative.ui.widget

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KgslHudFallbackTest {
    @Test fun cycleCountsBecomeMegahertz() {
        assertEquals(900, KgslCounters.mhz(0, 900_000_000L, 1_000_000_000L))
        assertNull("wrapped or reset", KgslCounters.mhz(10, 5, 1_000_000_000L))
        assertNull("missing counter", KgslCounters.mhz(-1, 5, 1_000_000_000L))
        assertNull("too short", KgslCounters.mhz(0, 1_000, 1_000_000L))
        val before = KgslCounters.Sample(0, 0, 0, 0)
        val a8xx = KgslCounters.Sample(1_000_000_000L, 0, 1_100_000_000L, 19_200_000L)
        assertEquals("A8xx: countable 1 counts, 0 is NEVER_COUNT", 1100, KgslCounters.gpuMHz(before, a8xx))
        val a7xx = KgslCounters.Sample(500_000_000L, 340_000_000L, 120_000_000L, 9_600_000L)
        assertEquals("A7xx: ALWAYS_COUNT (0) >= BUSY_GFX_CORE_IDLE (1)", 680, KgslCounters.gpuMHz(before, a7xx))
    }

    @Test fun theHudClockFallsBackToTheCounterWhenSysfsIsDenied() {
        val none = File("/nonexistent-hud-test")
        val sampler = HardwareClockSampler(cpuRoot = none, gpuRoots = listOf(none), fixedGpuHz = listOf(none), fixedGpuMHz = listOf(none))
        val samples = ArrayDeque(listOf(KgslCounters.Sample(0, 0, 0, 0), KgslCounters.Sample(1_000_000_000L, 0, 750_000_000L, 0),
            KgslCounters.Sample(2_000_000_000L, 0, 1_650_000_000L, 0)))
        sampler.readCounters = { samples.removeFirstOrNull() }
        assertNull("one sample is not a rate yet", sampler.gpuMHz())
        assertEquals(750, sampler.gpuMHz())
        assertEquals(900, sampler.gpuMHz())
        assertEquals("no new sample keeps the last value", 900, sampler.gpuMHz())
    }

    @Test fun gameProcessesKgslMemoryIsSummed() {
        val root = Files.createTempDirectory("kgsl-proc").toFile()
        try {
            File(root, "100").mkdirs(); File(root, "100/gpumem_mapped").writeText("1048576\n"); File(root, "100/gpumem_unmapped").writeText("2097152\n")
            File(root, "200").mkdirs(); File(root, "200/gpumem_unmapped").writeText("4194304\n")
            GameGpuMemory.kgslProcRoot = root
            assertEquals(7L * 1024 * 1024, GameGpuMemory.kgslBytes(listOf(100, 200, 300)))
            assertNull(GameGpuMemory.kgslBytes(listOf(300)))
        } finally {
            GameGpuMemory.kgslProcRoot = File("/sys/class/kgsl/kgsl/proc")
            root.deleteRecursively()
        }
    }

    @Test fun vramUsesTheGameProcessesBeforeTheAppsOwnGraphics() {
        val none = Files.createTempDirectory("kgsl-none").toFile()
        try {
            val sampler = GpuMemorySampler(kgslDirectory = none, appGraphicsBytes = { 73L * 1024 * 1024 }, processBytes = { 1536L * 1024 * 1024 })
            assertEquals("1.5GB", sampler.text())
            val fallback = GpuMemorySampler(kgslDirectory = none, appGraphicsBytes = { 73L * 1024 * 1024 }, processBytes = { null })
            assertEquals("73MB", fallback.text())
        } finally { none.deleteRecursively() }
    }
}
