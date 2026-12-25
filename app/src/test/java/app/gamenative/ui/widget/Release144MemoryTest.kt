package app.gamenative.ui.widget

import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class Release144MemoryTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun onlyNumericPidSuffixesAreDriverSamples() {
        val base = java.io.File(temp.root, "turnrip-mem")
        temp.newFile("turnrip-mem.").writeText("100")
        temp.newFile("turnrip-mem.old.42").writeText("200")
        temp.newFile("turnrip-mem.77").writeText("80")
        assertEquals(80L, GameGpuMemory.driverBytes(base))
    }

    @Test fun clockRollbackCannotKeepAnExitedProcessInVramForever() {
        val base = java.io.File(temp.root, "turnrip-mem")
        temp.newFile("turnrip-mem.77").apply { writeText("80"); setLastModified(System.currentTimeMillis() + 600_000) }
        assertNull(GameGpuMemory.driverBytes(base))
    }
}
