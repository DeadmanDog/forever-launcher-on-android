package app.gamenative.ui.screen.wow

import com.winlator.core.envvars.EnvVars
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WowA850DcvsTargetTest {
    @Test fun targetOnlyWhereTheWaitBoostIsOff() {
        val off = EnvVars("TU_KGSL_WAITBOOST=0")
        WowRuntimeTuning.applyDcvsTarget(off, EnvVars(""), 60)
        assertEquals("60", off.get("TU_KGSL_TARGET_FPS"))
        val on = EnvVars("")
        WowRuntimeTuning.applyDcvsTarget(on, EnvVars(""), 60)
        assertFalse(on.has("TU_KGSL_TARGET_FPS"))
    }

    @Test fun savedValueWinsAndNonsenseIsIgnored() {
        val env = EnvVars("TU_KGSL_WAITBOOST=0")
        WowRuntimeTuning.applyDcvsTarget(env, EnvVars("TU_KGSL_TARGET_FPS=30"), 60)
        assertFalse(env.has("TU_KGSL_TARGET_FPS"))
        WowRuntimeTuning.applyDcvsTarget(env, EnvVars(""), 0)
        assertFalse(env.has("TU_KGSL_TARGET_FPS"))
    }

    @Test fun memFileIsSetAndOldPerProcessFilesAreRemoved() {
        val dir = Files.createTempDirectory("mem").toFile()
        try {
            val base = java.io.File(dir, "turnrip-mem")
            java.io.File(dir, "turnrip-mem.123").writeText("5\n")
            java.io.File(dir, "other.txt").writeText("x")
            val env = EnvVars("")
            WowRuntimeTuning.applyMemFile(env, EnvVars(""), base)
            assertEquals(base.absolutePath, env.get("TU_MEM_FILE"))
            assertFalse(java.io.File(dir, "turnrip-mem.123").exists())
            assertTrue(java.io.File(dir, "other.txt").exists())
        } finally { dir.deleteRecursively() }
    }
}
