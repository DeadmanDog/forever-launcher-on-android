package app.gamenative.ui.screen.wow

import com.winlator.core.envvars.EnvVars
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class WowA850BalancedTest {
    private fun launch(pwrMax: String, model: String?, saved: String = "") =
        EnvVars("TU_KGSL_PWR_MAX=$pwrMax").also { WowRuntimeTuning.applyBalancedSystemDcvs(it, EnvVars(saved), model) }

    @Test fun adreno850BalancedKeepsTheWaitBoostWithACeiling() {
        val env = launch("0", "Adreno (TM) 850")
        assertFalse(env.has("TU_KGSL_WAITBOOST"))
        assertEquals(WowRuntimeTuning.A850_WAITBOOST_MAX.toString(), env.get("TU_KGSL_WAITBOOST_MAX"))
    }

    @Test fun adreno840AndPerformanceAreUnchanged() {
        assertFalse(launch("0", "Adreno (TM) 840").has("TU_KGSL_WAITBOOST"))
        assertFalse(launch("1", "Adreno (TM) 850").has("TU_KGSL_WAITBOOST"))
        assertFalse(launch("0", null).has("TU_KGSL_WAITBOOST"))
        assertFalse(launch("0", "Adreno (TM) 840").has("TU_KGSL_WAITBOOST_MAX"))
        assertFalse(launch("1", "Adreno (TM) 850").has("TU_KGSL_WAITBOOST_MAX"))
    }

    @Test fun aSavedValueWins() {
        assertFalse(launch("0", "Adreno (TM) 850", "TU_KGSL_WAITBOOST=1").has("TU_KGSL_WAITBOOST"))
        assertFalse(launch("0", "Adreno (TM) 850", "TU_KGSL_WAITBOOST=1").has("TU_KGSL_WAITBOOST_MAX"))
        assertFalse(launch("0", "Adreno (TM) 850", "TU_KGSL_WAITBOOST_MAX=90").has("TU_KGSL_WAITBOOST_MAX"))
    }

    @Test fun theSocNamesTheAdrenoWhenKgslHidesIt() {
        assertEquals("Adreno (TM) 850", WowRuntimeTuning.socGpuModel("SM8975"))
        assertEquals("Adreno (TM) 840", WowRuntimeTuning.socGpuModel("sm8850"))
        assertEquals(null, WowRuntimeTuning.socGpuModel("MT6991"))
        assertEquals(null, WowRuntimeTuning.socGpuModel(null))
        assertFalse(launch("0", WowRuntimeTuning.socGpuModel("SM8975")).has("TU_KGSL_WAITBOOST"))
        assertEquals("44051431", WowRuntimeTuning.realGpuDeviceId(WowRuntimeTuning.socGpuModel("SM8975")))
    }
}
