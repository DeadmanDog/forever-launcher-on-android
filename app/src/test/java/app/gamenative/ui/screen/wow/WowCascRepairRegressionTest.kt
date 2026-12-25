package app.gamenative.ui.screen.wow

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [29])
class WowCascRepairRegressionTest {
    private companion object { const val SEGMENT_HEADER_BYTES = 30 }
    @get:Rule val temp = TemporaryFolder()

    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private fun template() = context.assets.open("casc/shmem.template").use { it.readBytes() }
    private fun dataDirectory(root: File) = File(root, "Data/data").apply {
        WowCasc.Storage.open(this, template()).close()
    }

    @Test fun checkingAFullArchiveDoesNotCreateAnotherDataFileOrTouchShmem() {
        val root = temp.newFolder()
        val data = dataDirectory(root)
        val marker = File(data, "RepairMarker.psv").apply { writeText("existing marker") }
        val shmem = File(data, "shmem").readBytes()
        RandomAccessFile(File(data, "data.000"), "rw").use { it.setLength(WowCasc.GIB - SEGMENT_HEADER_BYTES) }
        assertFalse(WowGameData.repairIfMarked(context, root))
        assertFalse(File(data, "data.001").exists())
        assertArrayEquals(shmem, File(data, "shmem").readBytes())
        assertTrue(marker.isFile)
    }

    @Test fun partialHeaderRepairKeepsUnindexedPayloadAndRepairMarker() {
        val root = temp.newFolder()
        val data = dataDirectory(root)
        val payload = ByteArray(4096) { (it * 17 + 3).toByte() }
        val orphan = File(data, "data.001").apply { writeBytes(payload) }
        val empty = File(data, "data.002").apply { createNewFile() }
        val marker = File(data, "RepairMarker.psv").apply { writeText("existing marker") }
        val completed = WowGameData.repairIfMarked(context, root)
        assertArrayEquals(payload, orphan.readBytes())
        assertEquals(16L * SEGMENT_HEADER_BYTES, empty.length())
        assertFalse(completed)
        assertTrue(marker.isFile)
    }

    @Test fun failedCheckpointRetriesCannotDeleteTheIndexesStillReferencedByShmem() {
        val root = temp.newFolder()
        val data = dataDirectory(root)
        val shmem = File(data, "shmem").readBytes()
        val committed = data.listFiles { f -> f.name.endsWith(".idx") }!!.map { it to it.readBytes() }
        assertEquals(16, committed.size)
        val storage = WowCasc.Storage.open(data, template())
        val brokenTemp = File(data, "shmem.tmp").apply { mkdir() }
        try {
            storage.add(ByteArray(16) { 0x55 }, byteArrayOf(1, 2, 3))
            repeat(3) { assertThrows(IOException::class.java) { storage.checkpoint() } }
            assertArrayEquals(shmem, File(data, "shmem").readBytes())
            for ((file, original) in committed) {
                assertTrue("Published index disappeared: ${file.name}", file.isFile)
                assertArrayEquals(original, file.readBytes())
            }
        } finally {
            check(brokenTemp.delete())
            storage.close()
        }
    }
}
