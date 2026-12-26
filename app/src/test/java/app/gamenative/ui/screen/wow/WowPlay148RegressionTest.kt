package app.gamenative.ui.screen.wow

import android.app.Application
import com.winlator.container.Container
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.io.File
import java.io.IOException
import java.lang.reflect.InvocationTargetException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.runBlocking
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
class WowPlay148RegressionTest {
    @get:Rule val temp = TemporaryFolder()
    private val context get() = RuntimeEnvironment.getApplication()
    private val archive = "1".repeat(32)
    private val clientKey = "2".repeat(32)
    private val buildHeader = "Branch!STRING:0|Active!DEC:1|Version!STRING:0|Product!STRING:0|Build Key!HEX:16"
    private val row = "eu|1|1.60.1.71619|wowf|$clientKey"

    @Test fun rememberedScaleWithInvalidValueDoesNotReplaceCurrentRenderScale() {
        val prefs = temp.newFile()
        prefs.writeText("D3D12=NaN\n")
        val lines = listOf("SET gxApi \"D3D11\"", "SET renderScale \"0.75\"")
        assertEquals(lines, WowGameConfig.renderScalePerApi(lines, "D3D12", prefs))
    }

    @Test fun classicBetaConfigWithTabsDropsTheOldProductAndQuestCache() {
        val root = temp.newFolder()
        File(root, "_classic_beta_/WTF/Config.wtf").apply {
            parentFile.mkdirs()
            writeText("SET\tagentUID\t\"wow_classic_beta\"\nSET\tCACHE-WQST-QuestCacheSize\t\"1\"\nSET farclip \"777\"\n")
        }
        WowGameConfig.prepare(root)
        val lines = File(root, "_forever_/WTF/Config.wtf").readLines()
        assertTrue(lines.contains("SET agentUID \"wowf\""))
        assertTrue(lines.none { "wow_classic_beta" in it || "CACHE-WQST" in it })
        assertTrue(lines.contains("SET farclip \"777\""))
    }

    @Test fun bomInWindowsBuildInfoDoesNotHideTheInstalledEuRegion() {
        val root = temp.newFolder()
        val info = File(root, ".build.info")
        info.writeText("\uFEFF$buildHeader\n$row\n")
        assertEquals("eu", WowClientDownloader.activeBuild(info)["Branch"])
        assertEquals("eu", WowClientDownloader.region(root))
    }

    @Test fun directoryWithClientNameDoesNotCountAsAPlayableClient() {
        val root = temp.newFolder()
        File(root, "_forever_/Wow-ARM64.exe").mkdirs()
        assertFalse(WowGameStatus.scan(root).executable)
    }

    @Test fun directoryWithBuildInfoNameDoesNotCountAsBuildMetadata() {
        val root = temp.newFolder()
        File(root, ".build.info").mkdir()
        assertFalse(WowGameStatus.scan(root).buildInfo)
    }

    @Test fun staleProgressFromAnEndedLaunchDoesNotReopenTheSplash() {
        try {
            WowLaunchProgress.begin()
            WowLaunchProgress.end()
            WowLaunchProgress.reach(0.7f, 0.97f, 9000L)
            assertFalse(WowLaunchProgress.active)
            assertEquals(-1f, WowLaunchProgress.display(), 0f)
        } finally {
            WowLaunchProgress.end()
        }
    }

    @Test fun longImportedComponentVersionDoesNotThrowDuringLaunch() {
        val c = Container("wow_forever").apply {
            envVars = ""
            val suffix = "2147483648"
            wineVersion = "proton-11.0-90639.$suffix-arm64ec-$suffix"
            val vegas = "Vegas-3.1.1-wow-arm64-hybrid-gamenative-r$suffix-$suffix"
            dxWrapper = "dxvk-$vegas"
            dxWrapperConfig = "version=$vegas"
        }
        val env = com.winlator.core.envvars.EnvVars()
        WowLaunchEnvironment.applyRuntimeDefaults(c, env)
        assertFalse(env.has("WINENTSYNC"))
        assertFalse(env.has("DXVK_ASYNC"))
    }

    @Test fun requiredMissingArchiveIndexPreventsFinishedInstallation() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(404))
            val root = temp.newFolder()
            assertThrows(IOException::class.java) { syncIndices(root, server) }
            assertFalse(File(root, "Data/indices/$archive.index").exists())
            assertEquals(1, server.requestCount)
        }
    }

    @Test fun zeroByteCachedArchiveIndexIsFetchedAgain() {
        MockWebServer().use { server ->
            val bytes = ByteArray(4096 + 24 + 28)
            server.enqueue(MockResponse().setBody(okio.Buffer().write(bytes)))
            val root = temp.newFolder()
            val index = File(root, "Data/indices/$archive.index")
            index.parentFile.mkdirs()
            index.createNewFile()
            syncIndices(root, server)
            assertArrayEquals(bytes, index.readBytes())
            assertEquals(1, server.requestCount)
        }
    }

    @Test fun anInvalidCommittedIndexEntryLengthCannotBePublishedAsEmpty() {
        val root = temp.newFolder()
        val template = context.assets.open("casc/shmem.template").use { it.readBytes() }
        WowCasc.Storage.open(root, template).close()
        val manifest = File(root, "shmem")
        val before = manifest.readBytes()
        val idx = File(root, "0000000001.idx")
        val malformed = idx.readBytes()
        ByteBuffer.wrap(malformed).order(ByteOrder.LITTLE_ENDIAN).putInt(0x20, 17)
        idx.writeBytes(malformed)
        assertThrows(IOException::class.java) { WowCasc.Storage.open(root, template).close() }
        assertArrayEquals(before, manifest.readBytes())
    }

    @Test fun aShortAppUpdateLeavesNoInstallablePartialArchive() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("short"))
            val update = WowAppUpdater.Release("v1.4.8", server.url("/apk").toString(), 10, "", "")
            val dir = File(context.cacheDir, "updates")
            assertThrows(IOException::class.java) { WowAppUpdater.download(context, update) {} }
            assertTrue(dir.listFiles().orEmpty().none { it.extension == "apk" })
        }
    }

    @Test fun aResumedMoveThatNeedsNoCopyFinishesWithNoFreeSpace() {
        val from = temp.newFolder()
        val toPath = temp.newFolder()
        val to = object : File(toPath.path) { override fun getUsableSpace() = 0L }
        listOf(".build.info" to "$buildHeader\n$row\n", "data" to "already moved").forEach { (name, value) ->
            File(from, name).writeText(value)
            File(to, name).writeText(value)
        }
        runBlocking { WowGameStorage.move(from, to) {} }
        assertFalse(from.exists())
        assertEquals("already moved", File(to, "data").readText())
    }

    private fun syncIndices(root: File, server: MockWebServer) {
        val cdn = WowClientDownloader.Cdn(listOf("127.0.0.1:" + server.port), "tpr/wow")
        val method = WowClientDownloader::class.java.getDeclaredMethod(
            "syncIndices", File::class.java, WowClientDownloader.Cdn::class.java, Map::class.java, Function1::class.java,
        ).apply { isAccessible = true }
        try {
            method.invoke(WowClientDownloader, root, cdn, mapOf("archives" to listOf(archive)), { _: String -> })
        } catch (e: InvocationTargetException) {
            throw e.targetException
        }
    }
}
