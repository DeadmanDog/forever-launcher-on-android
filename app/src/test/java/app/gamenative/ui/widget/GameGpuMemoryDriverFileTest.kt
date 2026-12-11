package app.gamenative.ui.widget

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GameGpuMemoryDriverFileTest {
    @Test fun sumsFreshPerProcessFilesAndSkipsStaleOnes() {
        val dir = Files.createTempDirectory("drv").toFile()
        val savedClock = GameGpuMemory.wallClock
        try {
            val base = File(dir, "turnrip-mem")
            File(dir, "turnrip-mem.100").apply { writeText("1073741824\n"); setLastModified(100_000L) }
            File(dir, "turnrip-mem.200").apply { writeText("536870912\n"); setLastModified(99_000L) }
            File(dir, "turnrip-mem.300").apply { writeText("999\n"); setLastModified(80_000L) }
            File(dir, "turnrip-mem.100.tmp").apply { writeText("7\n"); setLastModified(100_000L) }
            GameGpuMemory.wallClock = { 101_000L }
            assertEquals(1073741824L + 536870912L, GameGpuMemory.driverBytes(base))
            GameGpuMemory.wallClock = { 200_000L }
            assertNull(GameGpuMemory.driverBytes(base))
            assertNull(GameGpuMemory.driverBytes(null))
        } finally {
            GameGpuMemory.wallClock = savedClock
            dir.deleteRecursively()
        }
    }
}
