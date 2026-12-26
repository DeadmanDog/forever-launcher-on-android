package app.gamenative.ui.screen.wow

import android.app.Application
import com.winlator.container.Container
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [29])
class WowData148RegressionTest {
    @get:Rule val temp = TemporaryFolder()
    private val context get() = RuntimeEnvironment.getApplication()
    private val header = "Branch!STRING:0|Active!DEC:1|Version!STRING:0|Product!STRING:0|Build Key!HEX:16"
    private val key = "a".repeat(32)

    @Test fun changingInstalledRegionDoesNotReuseAnotherRegionsDownloadSize() {
        val root = temp.newFolder()
        val info = File(root, ".build.info")
        fun branch(region: String) = info.writeText("$header\n$region|1|1.60.1.71619|wowf|$key\n")
        val keyOf = WowGameData::class.java.getDeclaredMethod("cacheKey", File::class.java, String::class.java)
            .apply { isAccessible = true }
        branch("eu")
        val euCache = keyOf.invoke(WowGameData, root, "enUS") as String
        context.getSharedPreferences("wow_forever", 0).edit().putLong(euCache, 1234).commit()
        assertEquals(1234L, WowGameData.cachedTotal(context, root))
        branch("us")
        assertNull(WowGameData.cachedTotal(context, root))
    }

    @Test fun lostSourceCannotCompleteStorageMoveWithOnlyAnOldBuildMarkerAtTarget() {
        val target = temp.newFolder()
        File(target, ".build.info").writeText("$header\neu|1|1.60.1.71619|wowf|$key\n")
        assertFalse(WowGameStorage.targetComplete(target))
        File(target, "_forever_/Wow-ARM64.exe").apply { parentFile.mkdirs(); writeText("test client") }
        assertTrue(WowGameStorage.targetComplete(target))
    }

    @Test fun surfaceStartsWithTheActualLowerFrameLimit() {
        val c = Container("wow_forever").apply {
            putExtra(WowVkd3dComponents.API_KEY, WowVkd3dComponents.DX12)
            envVars = "VKD3D_FRAME_RATE=60"
        }
        assertEquals(30, WowRuntimeTuning.surfaceTarget(c, 30))
        assertEquals(60, WowRuntimeTuning.surfaceTarget(c, 0))
    }

    @Test fun duplicateJournalWriteDoesNotFillAnUnwrittenPartOfARecord() {
        val root = temp.newFolder()
        val template = context.assets.open("casc/shmem.template").use { it.readBytes() }
        WowCasc.Storage.open(root, template).close()
        val dataFile = File(root, "data.000")
        val start = dataFile.length()
        RandomAccessFile(dataFile, "rw").use { it.setLength(start + 100) }
        val journalKey = ByteArray(9) { (it + 81).toByte() }
        val index = File(root, "0000000001.idx")
        val bytes = index.readBytes()
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val page = (0x28 + bb.getInt(0x20) + 0xfff) and 0xfff.inv()
        fun record(slot: Int, status: Int, location: Long, size: Int) {
            val at = page + slot * 24
            journalKey.copyInto(bytes, at + 4)
            for (i in 0 until 5) bytes[at + 13 + i] = (location ushr (8 * (4 - i))).toByte()
            bb.putInt(at + 18, size)
            bytes[at + 22] = status.toByte()
            bb.putInt(at, WowCasc.hashlittle(bytes, at + 4, 19, 0) or Int.MIN_VALUE)
        }
        record(0, 2, start, 100)
        record(1, 6, start, 50)
        record(2, 6, start, 50)
        index.writeBytes(bytes)
        val prefix = ByteBuffer.wrap(journalKey).long
        WowCasc.Storage.open(root, template).use { assertFalse(prefix in it.presentPrefixes()) }
        record(2, 6, start + 50, 50)
        index.writeBytes(bytes)
        WowCasc.Storage.open(root, template).use { assertTrue(prefix in it.presentPrefixes()) }
    }

    @Test fun aHeadWithoutContentLengthDoesNotHideTheSizeAtAnotherMirror() {
        MockWebServer().use { first ->
            MockWebServer().use { second ->
                first.enqueue(MockResponse().setResponseCode(200).removeHeader("Content-Length"))
                second.enqueue(MockResponse().setResponseCode(200).setHeader("Content-Length", 8192))
                val cdn = WowClientDownloader.Cdn(listOf("127.0.0.1:" + first.port, "127.0.0.1:" + second.port), "tpr/wow")
                assertEquals(8192L, cdn.head("data", key))
                assertEquals(1, second.requestCount)
            }
        }
    }

    @Test fun aChunkWithTheWrongDecodedSizeCannotReachTheManifestParser() {
        val chunk = byteArrayOf('N'.code.toByte(), 2, 3, 4)
        val header = ByteBuffer.allocate(36).putInt(0x424c5445).putInt(36).putInt(0x0f000001)
            .putInt(chunk.size).putInt(4).array()
        val output = ByteArrayOutputStream()
        assertThrows(IOException::class.java) { WowClientDownloader.blteDecode(header + chunk, output) }
        assertEquals(0, output.size())
    }
}
