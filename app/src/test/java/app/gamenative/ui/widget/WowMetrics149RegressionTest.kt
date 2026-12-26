package app.gamenative.ui.widget

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WowMetrics149RegressionTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun repeatedGpuBusySamplesDoNotSwitchCumulativeCountersToPerRead() {
        val delta = GpuBusyDelta()
        assertNull(delta.update(800, 1000))
        repeat(2) { assertNull(delta.update(800, 1000)) }
        assertFalse(delta.perReadCounters)
        assertEquals(10, delta.update(810, 1100))
    }

    @Test fun mappedVramCountsTheKgslDeviceAndNotTheNamesakeJniLibrary() {
        withGpuRoots { procRoot, _ ->
            val maps = File(procRoot, "123/maps")
            maps.parentFile.mkdirs()
            maps.writeText(
                "1000-2000 rw-s 00000000 00:01 1 /dev/kgsl-3d0\n" +
                    "2000-6000 r-xp 00000000 00:01 2 /data/app/libwow_kgsl_counters.so\n"
            )
            assertEquals(4096L, GameGpuMemory.mappedBytes(123))
        }
    }

    @Test fun emptyReadableKgslTotalsDoNotHideMappingsOfAnotherProcess() {
        withGpuRoots { procRoot, kgslRoot ->
            val maps = File(procRoot, "123/maps")
            maps.parentFile.mkdirs()
            maps.writeText("1000-2000 rw-s 00000000 00:01 1 /dev/kgsl-3d0\n")
            File(procRoot, "456").mkdir()
            File(kgslRoot, "456/gpumem_mapped").apply { parentFile.mkdirs(); writeText("0\n") }
            assertEquals(4096L, GameGpuMemory.bytes())
        }
    }

    private fun withGpuRoots(test: (File, File) -> Unit) {
        val oldProc = GameGpuMemory.procRoot
        val oldKgsl = GameGpuMemory.kgslProcRoot
        val oldDriver = GameGpuMemory.driverMemFile
        val mappedAt = GameGpuMemory::class.java.getDeclaredField("mappedAt").apply { isAccessible = true }
        val mapped = GameGpuMemory::class.java.getDeclaredField("mapped").apply { isAccessible = true }
        val oldAt = mappedAt.getLong(GameGpuMemory)
        val oldSize = mapped.get(GameGpuMemory)
        try {
            GameGpuMemory.procRoot = temp.newFolder("proc")
            GameGpuMemory.kgslProcRoot = temp.newFolder("kgsl")
            GameGpuMemory.driverMemFile = null
            mappedAt.setLong(GameGpuMemory, Long.MIN_VALUE)
            test(GameGpuMemory.procRoot, GameGpuMemory.kgslProcRoot)
        } finally {
            GameGpuMemory.procRoot = oldProc
            GameGpuMemory.kgslProcRoot = oldKgsl
            GameGpuMemory.driverMemFile = oldDriver
            mappedAt.setLong(GameGpuMemory, oldAt)
            mapped.set(GameGpuMemory, oldSize)
        }
    }
}
