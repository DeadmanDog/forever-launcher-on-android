package com.winlator.xserver.harness

import app.gamenative.ui.screen.xserver.GameTextPaste
import com.winlator.xconnector.ShadowRecordingXConnectorNative
import com.winlator.xserver.Atom
import com.winlator.xserver.harness.XTestServer.Companion.int
import com.winlator.xserver.harness.XTestServer.Companion.req
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread

/**
 * 1.3.1 Quick Menu "Paste text from file": a leveling guide export (1,369,030 characters on one line, far past Android's clipboard)
 * goes from the file straight onto the X CLIPBOARD and reaches Wine whole, read the way Wine reads it (ConvertSelection UTF8_STRING,
 * then GetProperty of the whole value); then the game gets Ctrl+V.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], shadows = [ShadowNoNativeDrawable::class, ShadowRecordingXConnectorNative::class])
class GameTextPasteTest {
    private fun atom(name: String) = Atom.internAtom(name)

    private fun guideLikeText(length: Int): String {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val rnd = java.util.Random(2373)
        return "221|4257103773:" + String(CharArray(length - 22) { alphabet[rnd.nextInt(64)] }) + "%|40000"
    }

    @Test fun aGuideOfOnePointFourMegabytesReachesWineInOnePiece() {
        val x = XTestServer()
        val wine = x.client()
        val window = wine.createWindow(x.root.id, 0, 0, 1, 1)
        wine.packets()
        val text = guideLikeText(1_369_030)
        val read = GameTextPaste.read(text.toByteArray().inputStream()) as GameTextPaste.Read.Text
        assertEquals(1_369_030, read.text.length)

        val worker = thread { GameTextPaste.pasteBlocking(x.server, read.text, timeoutMs = 5_000) }
        // Wine's clipboard thread: ConvertSelection CLIPBOARD -> UTF8_STRING into a property, then GetProperty of all of it.
        Thread.sleep(50)
        wine.send(req(24, 0, int(window), int(atom("CLIPBOARD")), int(atom("UTF8_STRING")), int(atom("SELECTION_DATA")), int(0)))
        val notify = wine.packets().single { it.type == 31 }
        assertEquals("the property was written", atom("SELECTION_DATA"), notify.int(20))
        wine.send(req(20, 1, int(window), int(atom("SELECTION_DATA")), int(0), int(0), int(0x1fffffff)))
        val reply = wine.packets().single { it.type == 1 }
        val valueLength = reply.int(16)
        assertEquals(1_369_030, valueLength)
        val value = ByteArray(valueLength).also { ByteBuffer.wrap(reply.bytes).order(ByteOrder.LITTLE_ENDIAN).apply { position(32) }.get(it) }
        assertArrayEquals(text.toByteArray(), value)
        worker.join(6_000)
        assertFalse(worker.isAlive)
        assertTrue("no key is left pressed after Ctrl+V", x.server.keyboard.pressedKeys.isEmpty())
    }

    @Test fun readingAFileDropsABomAndTrailingLineBreaksAndRefusesHugeOnes() {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val read = GameTextPaste.read((bom + "import|string\r\n\r\n".toByteArray()).inputStream())
        assertEquals("import|string", (read as GameTextPaste.Read.Text).text)
        assertEquals(GameTextPaste.Read.Empty, GameTextPaste.read("\r\n".toByteArray().inputStream()))
        assertEquals(GameTextPaste.Read.TooLarge, GameTextPaste.read(ByteArray(2048).inputStream(), maxBytes = 1024))
        assertEquals("öő ű", (GameTextPaste.read("öő ű".toByteArray(Charsets.UTF_8).inputStream()) as GameTextPaste.Read.Text).text)
    }
}
