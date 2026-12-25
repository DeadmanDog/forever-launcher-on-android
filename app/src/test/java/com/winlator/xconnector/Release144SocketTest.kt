package com.winlator.xconnector

import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class Release144SocketTest {
    @Test fun partialDrainsReuseExistingDirectMemoryAndPreserveWireOrder() {
        val stream = XOutputStream(64)
        var budget = 0
        val wire = mutableListOf<Int>()
        var biggest = 0
        stream.enableNonBlocking({ data, offset, length, _ ->
            biggest = maxOf(biggest, data.capacity())
            if (budget == 0) -2 else {
                val n = minOf(budget, length)
                repeat(n) { wire += data.get(offset + it).toInt() and 255 }
                budget -= n
                n
            }
        }, {})
        var count = 0
        fun append(n: Int) = stream.lock().use { repeat(n) { stream.writeByte((count++).toByte()) } }
        append(64)
        repeat(400) {
            budget = 32
            assertFalse(stream.drainPending())
            append(32)
        }
        budget = 64
        assertTrue(stream.drainPending())
        assertEquals((0 until count).map { it and 255 }, wire)
        assertTrue("peak capacity for 64 pending bytes = $biggest", biggest <= 128)
    }

    @Test fun zeroProgressCannotLoopInsideTheWriteLock() {
        val stream = XOutputStream(32)
        var sends = 0
        stream.enableNonBlocking({ _, _, _, _ -> if (++sends == 1) 0 else throw IOException("second send") }, {})
        try { stream.lock().use { stream.writeInt(7) }; fail() } catch (_: IOException) {}
        assertEquals(1, sends)
    }
}
