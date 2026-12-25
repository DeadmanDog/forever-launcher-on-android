package app.gamenative.ui.screen.wow

import org.junit.Assert.assertEquals
import org.junit.Test

class WowA850MemoryDefaultTest {
    @Test fun adreno850DefaultsToTheDriversChoiceOthersToSysmem() {
        assertEquals(WowLaunchPolicy.Memory.DEFAULT, WowLaunchPolicy.defaultMemory(adreno850 = true))
        assertEquals(WowLaunchPolicy.Memory.SYSMEM, WowLaunchPolicy.defaultMemory(adreno850 = false))
    }

    @Test fun driverDefaultAddsNoMemoryFlag() {
        assertEquals("noconform", WowLaunchPolicy.flags("noconform,sysmem", WowLaunchPolicy.Memory.DEFAULT))
    }
}
