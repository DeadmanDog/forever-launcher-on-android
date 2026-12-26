package com.winlator.xserver.harness

import com.winlator.xconnector.ShadowRecordingXConnectorNative
import com.winlator.xserver.Pointer
import com.winlator.xserver.harness.XTestServer.Companion.int
import com.winlator.xserver.harness.XTestServer.Companion.req
import com.winlator.xserver.harness.XTestServer.Companion.short
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], shadows = [ShadowNoNativeDrawable::class, ShadowRecordingXConnectorNative::class])
class WowGamepadCursorTest {
    @Test fun aGuestWarpMovesTheHiddenCursorWithoutRevealingIt() {
        val x = XTestServer()
        val wine = x.client()
        x.server.noteGamepadCursorActivity()
        assertTrue(x.server.isGamepadCursorHidden)
        wine.send(req(41, 0, int(0), int(x.root.id), short(0), short(0), short(0), short(0), short(100), short(120)))
        assertEquals(100, x.server.pointer.x.toInt())
        assertEquals(120, x.server.pointer.y.toInt())
        assertTrue(x.server.isGamepadCursorHidden)
        x.server.injectPointerMoveDelta(0, 0)
        assertTrue(x.server.isGamepadCursorHidden)
        x.server.injectPointerMoveDelta(2, 0)
        assertFalse(x.server.isGamepadCursorHidden)
    }

    @Test fun clicksAndAbsoluteTouchRestoreTheCursorAndASecondSessionStartsVisible() {
        val clicked = XTestServer().server
        clicked.noteGamepadCursorActivity()
        clicked.injectPointerButtonPress(Pointer.Button.BUTTON_LEFT)
        assertFalse(clicked.isGamepadCursorHidden)

        val touched = XTestServer().server
        touched.noteGamepadCursorActivity()
        assertFalse(XTestServer().server.isGamepadCursorHidden)
        touched.injectPointerMove(80, 90)
        assertFalse(touched.isGamepadCursorHidden)
    }
}
