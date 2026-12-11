package app.gamenative.ui.screen.wow

import com.winlator.core.envvars.EnvVars
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class WowA850DcvsProfileTest {
    @Test fun stageAProfileGoesWithTheTarget() {
        val env = EnvVars("TU_KGSL_WAITBOOST=0")
        WowRuntimeTuning.applyDcvsTarget(env, EnvVars(""), 60)
        assertEquals("1", env.get("TU_KGSL_EOF_FENCE"))
        assertEquals("1", env.get("TU_KGSL_DCVS_STRICT_FRAME"))
        assertEquals("1", env.get("TU_KGSL_DCVS_RAMP_UP"))
        assertFalse(env.has("TU_KGSL_DCVS_PENALTY_UP"))
    }

    @Test fun noProfileWhileTheWaitBoostRuns() {
        val env = EnvVars("")
        WowRuntimeTuning.applyDcvsTarget(env, EnvVars(""), 60)
        assertFalse(env.has("TU_KGSL_EOF_FENCE"))
        assertFalse(env.has("TU_KGSL_DCVS_STRICT_FRAME"))
    }

    @Test fun savedValuesWin() {
        val env = EnvVars("TU_KGSL_WAITBOOST=0")
        WowRuntimeTuning.applyDcvsTarget(env, EnvVars("TU_KGSL_EOF_FENCE=0 TU_KGSL_DCVS_RAMP_UP=0"), 60)
        assertFalse(env.has("TU_KGSL_EOF_FENCE"))
        assertFalse(env.has("TU_KGSL_DCVS_RAMP_UP"))
        assertEquals("1", env.get("TU_KGSL_DCVS_STRICT_FRAME"))
    }
}
