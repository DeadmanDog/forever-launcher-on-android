package app.gamenative.ui.screen.wow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import android.app.Application

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [29])
class WowA850DriverTest {
    private val a850 = WowBundledComponents.A850_DRIVER_NAME
    private val a840 = WowBundledComponents.DRIVER_NAME

    @Test fun olderA850TestsAreSupersededTheCurrentIsNot() {
        for (n in 1 until WowBundledComponents.A850_DRIVER_TEST) assertTrue(WowBundledComponents.supersededDriver("TurnRIP A850 Compatibility test$n"))
        assertFalse(WowBundledComponents.supersededDriver(a850))
        assertFalse(WowBundledComponents.supersededDriver("TurnRIP A850 Custom"))
    }

    @Test fun cleanupSelectsOldA850TestsButKeepsCurrentSystemAndImports() {
        val drivers = listOf("TurnRIP A850 Compatibility test3", "TurnRIP A850 Compatibility test8", a850, a840, "System", "Turnip 25.1")
        assertEquals(listOf("TurnRIP A850 Compatibility test3", "TurnRIP A850 Compatibility test8"),
            WowBundledComponents.supersededInstalled(drivers, emptyList(), emptyList(), emptyList()))
    }

    @Test fun upgradeTargets() {
        assertEquals(a850, WowBundledComponents.driverUpgradeTarget("TurnRIP A850 Compatibility test8", adreno850 = true))
        assertEquals(a840, WowBundledComponents.driverUpgradeTarget("TurnRIP A850 Compatibility test8", adreno850 = false))
        assertEquals(a850, WowBundledComponents.driverUpgradeTarget(a840, adreno850 = true))
        assertEquals(a850, WowBundledComponents.driverUpgradeTarget("TurnRIP A840 Performance v1.1.30", adreno850 = true))
        assertEquals(a840, WowBundledComponents.driverUpgradeTarget("TurnRIP A840 Performance v1.1.30", adreno850 = false))
        assertNull(WowBundledComponents.driverUpgradeTarget(a840, adreno850 = false))
        assertNull(WowBundledComponents.driverUpgradeTarget(a850, adreno850 = true))
        assertNull(WowBundledComponents.driverUpgradeTarget("System", adreno850 = true))
        assertNull(WowBundledComponents.driverUpgradeTarget("Turnip 25.1", adreno850 = true))
    }

    @Test fun adreno850DetectionAndNewContainerDefault() {
        assertTrue(WowBundledComponents.isAdreno850("Adreno (TM) 850"))
        assertFalse(WowBundledComponents.isAdreno850("Adreno (TM) 840"))
        assertFalse(WowBundledComponents.isAdreno850(null))
        assertEquals(a850, WowContainerProfile.defaultsForNewContainer("/g", true, false, isAdreno850 = true).getString("graphicsDriverVersion"))
        assertEquals(a840, WowContainerProfile.defaultsForNewContainer("/g", true, false).getString("graphicsDriverVersion"))
    }

    @Test fun socModelIsSafeBeforeAndroid12() {
        assertEquals("", WowRuntimeTuning.socModel())
        assertFalse(WowBundledComponents.isAdreno850())
    }

    @Test fun displayName() {
        assertEquals("TurnRIP A850", WowComponentNames.display(a850))
        assertTrue(WowComponentNames.isBundled("TurnRIP A850"))
    }
}
