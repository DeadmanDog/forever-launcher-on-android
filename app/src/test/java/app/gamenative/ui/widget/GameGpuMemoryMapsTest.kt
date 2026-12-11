package app.gamenative.ui.widget

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class GameGpuMemoryMapsTest {
    private lateinit var root: File
    private val savedProc = GameGpuMemory.procRoot
    private val savedKgsl = GameGpuMemory.kgslProcRoot

    @Before fun setUp() {
        root = Files.createTempDirectory("maps").toFile()
        GameGpuMemory.procRoot = File(root, "proc")
        GameGpuMemory.kgslProcRoot = File(root, "denied")
    }

    @After fun tearDown() {
        GameGpuMemory.procRoot = savedProc
        GameGpuMemory.kgslProcRoot = savedKgsl
        root.deleteRecursively()
    }

    private fun maps(pid: Int, text: String) = File(root, "proc/$pid").apply { mkdirs() }.resolve("maps").writeText(text)

    @Test fun sumsOnlyKgslMappingsOfOwnProcesses() {
        maps(100, "7000000000-7000100000 rw-s 00000000 00:05 12 /dev/kgsl-3d0\n7000100000-7000200000 r--p 00000000 00:05 13 /system/lib64/libc.so\n")
        maps(200, "6000000000-6010000000 rw-s 00000000 00:05 12 /dev/kgsl-3d0\n6010000000-6010001000 rw-s 00000000 00:05 12 /dev/kgsl-3d0\n")
        assertEquals(0x100000L, GameGpuMemory.mappedBytes(100))
        assertEquals(0x10000000L + 0x1000L, GameGpuMemory.mappedBytes(200))
        assertEquals(0x100000L + 0x10000000L + 0x1000L, GameGpuMemory.mappedBytes(listOf(100, 200)))
    }

    @Test fun noKgslMappingIsNull() {
        maps(300, "7000100000-7000200000 r--p 00000000 00:05 13 /system/lib64/libc.so\n")
        assertNull(GameGpuMemory.mappedBytes(300))
        assertNull(GameGpuMemory.mappedBytes(999))
    }
}
