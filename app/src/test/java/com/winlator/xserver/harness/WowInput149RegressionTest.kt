package com.winlator.xserver.harness

import android.view.KeyEvent
import app.gamenative.ui.screen.xserver.GameTextPaste
import com.winlator.xconnector.ShadowRecordingXConnectorNative
import com.winlator.xserver.Bitmask
import com.winlator.xserver.Keyboard
import com.winlator.xserver.Pointer
import com.winlator.xserver.WindowManager
import com.winlator.xserver.XKeycode
import com.winlator.xserver.extensions.XInput2Extension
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
class WowInput149RegressionTest {
    private val x = XTestServer()
    private val shift = Keyboard.getModifierFlag(XKeycode.KEY_SHIFT_L.id)
    private val numLock = Keyboard.getModifierFlag(XKeycode.KEY_NUM_LOCK.id)
    private val motion = 0x40

    @Test fun releasingRightShiftKeepsLeftShiftActive() {
        x.server.injectKeyPress(XKeycode.KEY_SHIFT_L)
        x.server.injectKeyPress(XKeycode.KEY_SHIFT_R)
        x.server.injectKeyRelease(XKeycode.KEY_SHIFT_R)
        assertTrue(x.server.keyboard.modifiersMask.isSet(shift.toLong()))
        x.server.injectKeyRelease(XKeycode.KEY_SHIFT_L)
        assertFalse(x.server.keyboard.modifiersMask.isSet(shift.toLong()))
    }

    @Test fun shiftReleasePacketReportsTheStateBeforeRelease() {
        val c = x.client()
        val window = c.createWindow(x.root.id, 0, 0, 100, 100, eventMask = 3)
        c.mapWindow(window)
        x.server.windowManager.setFocus(x.server.windowManager.getWindow(window), WindowManager.FocusRevertTo.NONE)
        c.packets()
        x.server.injectKeyPress(XKeycode.KEY_SHIFT_L)
        x.server.injectKeyRelease(XKeycode.KEY_SHIFT_L)
        val release = c.packets().single { it.type == 3 }
        assertEquals(shift, release.short(28) and shift)
        assertFalse(x.server.keyboard.modifiersMask.isSet(shift.toLong()))
    }

    @Test fun anUnshiftedVirtualKeyUpDoesNotReleaseThePhysicalShift() {
        x.server.injectKeyPress(XKeycode.KEY_SHIFT_L)
        x.server.keyboard.onVirtualKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A))
        x.server.keyboard.onVirtualKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_A))
        assertTrue(x.server.keyboard.pressedKeys.contains(XKeycode.KEY_SHIFT_L.id))
        assertTrue(x.server.keyboard.modifiersMask.isSet(shift.toLong()))
    }

    @Test fun numLockPersistsAfterReleaseAndTogglesOnTheNextPress() {
        repeat(2) { toggle ->
            x.server.injectKeyPress(XKeycode.KEY_NUM_LOCK)
            x.server.injectKeyRelease(XKeycode.KEY_NUM_LOCK)
            assertEquals(toggle == 0, x.server.keyboard.modifiersMask.isSet(numLock.toLong()))
        }
    }

    @Test fun quickMenuPasteDoesNotReleaseControlHeldByThePlayer() {
        x.server.injectKeyPress(XKeycode.KEY_CTRL_L)
        GameTextPaste.pasteBlocking(x.server, "synthetic import", timeoutMs = 0)
        assertTrue(x.server.keyboard.pressedKeys.contains(XKeycode.KEY_CTRL_L.id))
        assertFalse(x.server.keyboard.pressedKeys.contains(XKeycode.KEY_V.id))
    }

    @Test fun absoluteTouchMoveHonorsWinePointerConfinement() {
        val c = x.client()
        val w = c.createWindow(x.root.id, 10, 20, 100, 100)
        c.mapWindow(w)
        val window = x.server.windowManager.getWindow(w)
        x.server.grabManager.activatePointerGrab(window, false, Bitmask(motion.toLong()), c.x, window)
        x.server.injectPointerMove(150, 200)
        assertEquals(109, x.server.pointer.x.toInt())
        assertEquals(119, x.server.pointer.y.toInt())
    }

    @Test fun duplicateMouseTransitionsSendOnlyOneRawPressAndRelease() {
        val c = x.client()
        c.send(req(XInput2Extension.MAJOR_OPCODE.toInt(), 46, int(x.root.id), short(1), short(0),
            short(2), short(1), int((1 shl 15) or (1 shl 16))))
        c.packets()
        repeat(2) { x.server.injectPointerButtonPress(Pointer.Button.BUTTON_LEFT) }
        repeat(2) { x.server.injectPointerButtonRelease(Pointer.Button.BUTTON_LEFT) }
        val events = c.packets().filter { it.type == 35 }
        assertEquals(listOf(15, 16), events.map { it.short(8) })
    }

    @Test fun aGrabberGetsMotionWhenOnlyAnotherClientSelectedThePointerWindow() {
        val other = x.client()
        val w = other.createWindow(x.root.id, 0, 0, 100, 100, eventMask = motion)
        other.mapWindow(w)
        val grabber = x.client()
        val g = grabber.createWindow(x.root.id, 150, 150, 50, 50)
        grabber.mapWindow(g)
        x.server.injectPointerMove(10, 10)
        assertEquals(0, grabber.grabPointer(g, true, motion).detail)
        other.packets()
        x.server.injectPointerMove(20, 20)
        val event = grabber.packets().singleOrNull { it.type == 6 }
        assertNotNull(event)
        assertEquals(g, event!!.int(12))
        assertTrue(other.packets().none { it.type == 6 })
    }

    @Test fun propagatedMotionNamesTheImmediateChildOfItsEventWindow() {
        val c = x.client()
        val parent = c.createWindow(x.root.id, 0, 0, 140, 140, eventMask = motion)
        val child = c.createWindow(parent, 5, 5, 120, 120)
        val leaf = c.createWindow(child, 5, 5, 80, 80)
        c.mapWindow(parent)
        c.mapWindow(child)
        c.mapWindow(leaf)
        c.packets()
        x.server.injectPointerMove(20, 20)
        assertEquals(child, c.packets().single { it.type == 6 }.int(16))
    }
}
