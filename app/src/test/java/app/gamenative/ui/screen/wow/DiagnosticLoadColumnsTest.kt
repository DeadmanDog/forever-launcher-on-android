package app.gamenative.ui.screen.wow

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DiagnosticLoadColumnsTest {
    @Test fun processTicksSkipsACommandNameWithSpacesAndParentheses() {
        val dir = Files.createTempDirectory("stat").toFile()
        try {
            val stat = File(dir, "stat")
            stat.writeText("22579 (Wow (ARM64) x) S 1 22579 0 0 -1 4194560 100 0 0 0 1234 567 0 0 20 0 40 0 99\n")
            assertEquals(1234L + 567L, DiagnosticSampler.processTicks(stat))
            assertEquals(0L, DiagnosticSampler.processTicks(File(dir, "missing")))
        } finally { dir.deleteRecursively() }
    }

    @Test fun phoneBusyShareFromTwoProcStatSamples() {
        val dir = Files.createTempDirectory("procstat").toFile()
        try {
            val stat = File(dir, "stat")
            stat.writeText("cpu  100 0 100 700 100 0 0 0 0 0\ncpu0 1 2 3 4\n")
            val before = DiagnosticSampler.phoneTicks(stat)!!
            assertArrayEquals(longArrayOf(100, 0, 100, 700, 100, 0, 0, 0), before)
            val after = longArrayOf(400, 0, 200, 900, 100, 0, 0, 0)
            assertEquals(66, DiagnosticSampler.busyPercent(before, after))
            assertNull(DiagnosticSampler.busyPercent(before, before))
            assertNull(DiagnosticSampler.phoneTicks(File(dir, "missing")))
        } finally { dir.deleteRecursively() }
    }
}
