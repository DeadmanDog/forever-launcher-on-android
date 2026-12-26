package com.winlator.xserver;

/** Holds the transient input choice independently of the player's cursor setting. */
final class GamepadCursorMode {
    static final long POINTER_PRIORITY_MS = 500;
    private long lastPointerMs = -POINTER_PRIORITY_MS;
    private volatile boolean hidden;

    boolean isHidden() { return hidden; }

    /** Returns true only when the renderer needs a visibility update. */
    synchronized boolean onGamepad(long nowMs) {
        if (hidden || nowMs - lastPointerMs < POINTER_PRIORITY_MS) return false;
        hidden = true;
        return true;
    }

    synchronized boolean onPointer(long nowMs) {
        lastPointerMs = nowMs;
        if (!hidden) return false;
        hidden = false;
        return true;
    }
}
