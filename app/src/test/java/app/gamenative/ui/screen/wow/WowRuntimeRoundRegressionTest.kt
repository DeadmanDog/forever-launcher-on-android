package app.gamenative.ui.screen.wow

import android.app.Application
import com.winlator.container.Container
import com.winlator.core.envvars.EnvVars
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.MessageDigest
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
class WowRuntimeRoundRegressionTest {
    @get:Rule val temp = TemporaryFolder()
    private val context get() = RuntimeEnvironment.getApplication()
    private val key = ByteArray(16) { (it + 33).toByte() }
    private fun template() = context.assets.open("casc/shmem.template").use { it.readBytes() }

    @Test fun anInactiveD3d12LimitDoesNotSelectApiPacingInD3d11() {
        val container = Container("wow_forever").apply { envVars = "VKD3D_FRAME_RATE=45" }
        assertTrue(WowRuntimeTuning.appPacing(context, container))
        container.putExtra(WowVkd3dComponents.API_KEY, WowVkd3dComponents.DX12)
        assertFalse(WowRuntimeTuning.appPacing(context, container))
    }

    @Test fun driverTargetUsesTheLowerPresentLimitOnTheSameLaunch() {
        val container = Container("wow_forever").apply {
            envVars = "VKD3D_FRAME_RATE=60"
            putExtra(WowVkd3dComponents.API_KEY, WowVkd3dComponents.DX12)
            putExtra("fpsLimiterTarget", 30)
        }
        val env = EnvVars(container.envVars)
        WowRuntimeTuning.apply(context, container, env)
        val expected = WowRuntimeTuning.driverTarget(30, WowRuntimeTuning.panelHz(context)).toString()
        assertEquals(expected, env.get("TU_ADPF_TARGET_FPS"))
        assertEquals(expected, WowRuntimeTuning.fpsFile(context).readText().trim().substringBefore(' '))
    }

    @Test fun aFreshConfigUsesTheSelectedGameAccountOnFirstPlay() {
        val root = temp.newFolder()
        WowGameConfig.prepare(root, gameAccount = 2)
        assertTrue(File(root, "_forever_/WTF/Config.wtf").readLines().contains("SET accountList \"!WoW2|\""))
    }

    @Test fun missingCommittedCascIndexStopsBeforeRepairCanPublishIncompleteData() {
        val root = temp.newFolder()
        WowCasc.Storage.open(root, template()).close()
        val shmem = File(root, "shmem")
        val before = shmem.readBytes()
        assertTrue(File(root, "0000000001.idx").delete())
        assertThrows(IOException::class.java) {
            WowCasc.Storage.open(root, template()).close()
        }
        assertArrayEquals(before, shmem.readBytes())
    }

    @Test fun aTruncatedCascArchiveDoesNotCountAsDownloaded() {
        val dir = temp.newFolder()
        WowCasc.Storage.open(dir, template()).apply {
            add(key, ByteArray(100) { 5 })
            close()
        }
        RandomAccessFile(File(dir, "data.000"), "rw").use { it.setLength(it.length() - 12) }
        val reloaded = WowCasc.Storage.open(dir, template())
        try {
            assertFalse(ByteBuffer.wrap(key).long in reloaded.presentPrefixes())
        } finally { reloaded.close() }
    }

    @Test fun chunkedBlteRejectsAnAccidentallyDamagedChunkBeforeWritingCasc() {
        val chunk = byteArrayOf('N'.code.toByte(), 2, 3, 4)
        val header = ByteBuffer.allocate(36).putInt(0x424c5445).putInt(36).putInt(0x0f000001)
            .putInt(chunk.size).putInt(chunk.size - 1).put(md5(chunk)).array()
        val real = header + chunk
        val damaged = real.copyOf().apply { this[lastIndex] = 9 }
        WowGameDataDownloader.verify(md5(header), 0, real, 0, real.size)
        assertThrows(IllegalStateException::class.java) {
            WowGameDataDownloader.verify(md5(header), 0, damaged, 0, damaged.size)
        }
    }

    @Test fun aRangeIgnoredByOneCdnHostDoesNotConsumeAnEntireArchive() {
        MockWebServer().use { first ->
            MockWebServer().use { second ->
                first.start()
                second.start()
                first.enqueue(MockResponse().setResponseCode(200).setBody("whole archive"))
                second.enqueue(MockResponse().setResponseCode(206).setHeader("Content-Range", "bytes 5-7/20").setBody("abc"))
                val cdn = WowClientDownloader.Cdn(listOf("127.0.0.1:${first.port}", "127.0.0.1:${second.port}"), "tpr/wow")
                assertEquals("abc", cdn.fetch("data", "1".repeat(32), 5L..7L)!!.decodeToString())
                assertEquals(1, second.requestCount)
            }
        }
    }

    @Test fun aStopBeforeDownloadPreparationDoesNotReadBuildInfoOrStartNetworkWork() {
        val root = temp.newFolder()
        var callbacks = 0
        WowGameDataDownloader.run(context, root, { true }) { callbacks++ }
        assertEquals(0, callbacks)
        assertFalse(File(root, "Data").exists())
    }

    private fun md5(value: ByteArray) = MessageDigest.getInstance("MD5").digest(value)
}
