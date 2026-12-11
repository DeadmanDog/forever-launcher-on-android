package app.gamenative.ui.screen.xserver

import com.winlator.xserver.XKeycode
import com.winlator.xserver.XServer
import java.io.InputStream

/**
 * 1.3.1: pastes a text file into the game (Quick Menu "Paste text from file"), for import strings far too long for the phone's
 * keyboard and clipboard (a RestedXP / leveling guide export is 1.4 MB on one line; Android's clipboard refuses about 1 MB and more).
 * The text never touches the Android clipboard: it goes straight onto the X CLIPBOARD owned by the X server (as the 1.2.15 long
 * paste does), Wine takes it into the Windows clipboard, and once Wine has read it the game gets Ctrl+V - like Ctrl+V on a PC.
 * The game's import box must have the keyboard focus (tap it before opening the Quick Menu).
 */
object GameTextPaste {
    /** Larger files are refused (an import string is a few MB at most; the X reply holds the whole text). */
    const val MAX_BYTES = 16 * 1024 * 1024

    /** How long to wait for Wine to read the new clipboard before sending Ctrl+V anyway (Wine polls it every 2 s). */
    const val READ_TIMEOUT_MS = 4_000L

    sealed class Read {
        data class Text(val text: String) : Read()
        object Empty : Read()
        object TooLarge : Read()
    }

    /**
     * Reads [input] as UTF-8 (a leading byte-order mark dropped, trailing line breaks dropped: a pasted import string must not
     * carry them), refusing more than [maxBytes].
     */
    fun read(input: InputStream, maxBytes: Int = MAX_BYTES): Read {
        val buffer = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(chunk)
            if (n < 0) break
            if (buffer.size() + n > maxBytes) return Read.TooLarge
            buffer.write(chunk, 0, n)
        }
        var text = buffer.toString(Charsets.UTF_8.name())
        if (text.startsWith("﻿")) text = text.substring(1)
        text = text.trimEnd('\r', '\n')
        return if (text.isEmpty()) Read.Empty else Read.Text(text)
    }

    /**
     * Puts [text] on the X CLIPBOARD, waits (on the calling thread, never the UI thread) until Wine has read it or
     * [timeoutMs] passed, then sends Ctrl+V. Returns true when Wine read the text before Ctrl+V.
     */
    fun pasteBlocking(xServer: XServer, text: String, timeoutMs: Long = READ_TIMEOUT_MS): Boolean {
        val generation = xServer.setClipboardText(text)
        val deadline = System.nanoTime() + timeoutMs * 1_000_000
        while (xServer.selectionManager.servedGeneration < generation && System.nanoTime() < deadline) Thread.sleep(20)
        val read = xServer.selectionManager.servedGeneration >= generation
        xServer.injectKeyPress(XKeycode.KEY_CTRL_L, 0, false)
        try {
            try { xServer.injectKeyPress(XKeycode.KEY_V, 0, false) }
            finally { xServer.injectKeyRelease(XKeycode.KEY_V) }
        } finally {
            xServer.injectKeyRelease(XKeycode.KEY_CTRL_L)
        }
        return read
    }
}
