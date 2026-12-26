package com.winlator.xserver

import org.junit.Assert.*
import org.junit.Test

class GamepadCursorModeTest {
    @Test fun gamepadHidesTheCursorAndPointerActivityRestoresIt() {
        val mode = GamepadCursorMode()
        assertFalse(mode.isHidden)
        assertTrue(mode.onGamepad(0))
        assertTrue(mode.isHidden)
        assertFalse(mode.onGamepad(10))
        assertTrue(mode.onPointer(100))
        assertFalse(mode.isHidden)
        assertFalse(mode.onPointer(200))
    }

    @Test fun pointerActivityWinsWhileAStickIsActingAsAMouse() {
        val mode = GamepadCursorMode()
        mode.onPointer(1000)
        assertFalse(mode.onGamepad(1499))
        mode.onPointer(1499)
        assertFalse(mode.onGamepad(1998))
        assertTrue(mode.onGamepad(1999))
        assertTrue(mode.isHidden)
    }
}
