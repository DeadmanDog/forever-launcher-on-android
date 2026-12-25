package app.gamenative.ui.screen.wow

import org.junit.Assert.*
import org.junit.Test

class Release144DiagnosticsTest {
    @Test fun outOfOrderCallbackCannotInventADiagnosticStall() {
        val f = DiagnosticFrames()
        for (t in listOf(100L, 116L, 80L, 132L)) f.frame(t * 1_000_000)
        assertEquals(16.0, f.take().maxMs, 0.001)
    }

    @Test fun incompleteOrResetCpuCountersDoNotDropTheDiagnosticRow() {
        assertNull(DiagnosticSampler.busyPercent(longArrayOf(0), longArrayOf(1)))
        assertNull(DiagnosticSampler.busyPercent(longArrayOf(10,0,0,100), longArrayOf(40,0,0,90)))
    }
}
