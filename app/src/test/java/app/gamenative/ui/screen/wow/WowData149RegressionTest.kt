package app.gamenative.ui.screen.wow

import com.winlator.container.Container
import com.winlator.core.envvars.EnvVars
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import java.io.File
import java.io.IOException
import java.lang.reflect.InvocationTargetException
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [29])
class WowData149RegressionTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun aLegacySavedWindowsCachePathKeepsItsBackslashes() {
        val rawPath = "G:\\_forever_\\shader-cache"
        val env = EnvVars("DXVK_SHADER_CACHE_PATH=$rawPath")
        assertEquals(rawPath, env.get("DXVK_SHADER_CACHE_PATH"))
        assertEquals(rawPath, EnvVars(env.toString()).get("DXVK_SHADER_CACHE_PATH"))
    }

    @Test fun clearingTheDxvkCacheFollowsWinesCaseInsensitiveWindowsPath() {
        val root = temp.newFolder("game")
        val dir = File(root, "_forever_/ShaderCache").apply { mkdirs() }
        val cache = File(dir, "cache.dxvk-cache").apply { writeText("discardable cache") }
        val c = Container("wow_forever").apply {
            rootDir = temp.newFolder("container")
            drives = "G:" + root.path
            executablePath = "G:\\_forever_\\Wow-ARM64.exe"
            envVars = EnvVars().apply { put("DXVK_SHADER_CACHE_PATH", "g:\\_FOREVER_\\shadercache") }.toString()
        }
        WowCacheCleaner.clear(WowCacheCleaner.plan(c, temp.newFolder("appcache")), setOf(WowCacheCleaner.Kind.DXVK)) { false }
        assertFalse(cache.exists())
    }

    @Test fun repeatedReadsInOneEncodingChunkDoNotMakeAnotherModeRequest() {
        encoding { lookup, count ->
            assertArrayEquals("ab".toByteArray(), readEncoding(lookup, 0, 2))
            assertArrayEquals("cd".toByteArray(), readEncoding(lookup, 2, 2))
            assertEquals(1, count.get())
        }
    }

    @Test fun encodingLookupDoesNotInventZeroBytesPastTheDeclaredChunks() {
        encoding { lookup, _ ->
            assertThrows(IOException::class.java) { readEncoding(lookup, 2, 4) }
        }
    }

    @Test fun aTabBetweenBuildConfigKeysDoesNotMakeThemOneKey() {
        val ckey = "a".repeat(32)
        val ekey = "b".repeat(32)
        assertEquals(listOf(ckey, ekey), WowClientDownloader.parseConfig("encoding = $ckey\t$ekey")["encoding"])
    }

    @Test fun anEmptyDownloadManifestHasZeroBytes() {
        val data = byteArrayOf('D'.code.toByte(), 'L'.code.toByte(), 1, 16, 0, 0, 0, 0, 0, 0, 0)
        val counter = WowClientDownloader.DownloadManifestCounter(emptySet(), keep = true)
        counter.write(data)
        assertEquals(0L, counter.total())
        assertEquals(0, counter.selectedEntries().count)
    }

    private fun encoding(test: (Any, AtomicInteger) -> Unit) {
        val header = ByteBuffer.allocate(36).putInt(0x424c5445).putInt(36).putInt(0x0f000001)
            .putInt(5).putInt(4).array()
        val payload = header + "Nabcd".toByteArray()
        val modeRequests = AtomicInteger()
        MockWebServer().use { server ->
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val range = request.getHeader("Range")!!.removePrefix("bytes=")
                    val start = range.substringBefore('-').toInt()
                    val end = range.substringAfter('-').toInt()
                    if (start == 36 && end == 36) modeRequests.incrementAndGet()
                    return MockResponse().setResponseCode(206)
                        .setHeader("Content-Range", "bytes " + range + "/" + payload.size)
                        .setBody(Buffer().write(payload.copyOfRange(start, end + 1)))
                }
            }
            val cdn = WowClientDownloader.Cdn(listOf("127.0.0.1:" + server.port), "tpr/wow")
            val klass = WowClientDownloader::class.java.declaredClasses.single { it.simpleName == "EncodingLookup" }
            val constructor = klass.getDeclaredConstructor(WowClientDownloader.Cdn::class.java, String::class.java)
            constructor.isAccessible = true
            test(constructor.newInstance(cdn, "c".repeat(32)), modeRequests)
        }
    }

    private fun readEncoding(lookup: Any, start: Long, length: Int): ByteArray {
        val method = lookup.javaClass.getDeclaredMethod("read", Long::class.javaPrimitiveType, Int::class.javaPrimitiveType)
        method.isAccessible = true
        return try {
            method.invoke(lookup, start, length) as ByteArray
        } catch (e: InvocationTargetException) {
            throw e.targetException
        }
    }
}
