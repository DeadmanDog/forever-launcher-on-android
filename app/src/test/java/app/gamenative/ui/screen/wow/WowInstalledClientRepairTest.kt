package app.gamenative.ui.screen.wow

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WowInstalledClientRepairTest {
    @get:Rule val temp = TemporaryFolder()

    private val oldKey = "0123456789abcdef0123456789abcdef"
    private val currentKey = "11111111111111111111111111111111"
    private val newKey = "22222222222222222222222222222222"

    private fun buildInfo() = temp.newFile(".build.info").apply {
        writeText("Branch!STRING:0|Active!DEC:1|Build Key!HEX:16|Version!STRING:0|Product!STRING:0\n" +
            "us|0|$oldKey|1.0.0|wowf\n" +
            "eu|1|$currentKey|1.0.1|wowf\n")
    }

    @Test fun regionFollowsTheSameActiveBuildAsIntegrity() {
        val info = buildInfo()
        assertEquals(currentKey, WowClientDownloader.activeBuild(info)["Build Key"])
        assertEquals("eu", WowClientDownloader.region(temp.root))
    }

    @Test fun updatingAnImportedInstallDoesNotLeaveAnOlderActiveRowFirst() {
        val info = buildInfo()
        WowClientDownloader.upsertBuildInfo(info,
            WowClientDownloader.VersionCheckResult("1.0.1", "1.0.2", true, remoteBuildConfig = newKey))
        val row = WowClientDownloader.activeBuild(info)
        assertEquals(newKey, row["Build Key"])
        assertEquals("eu", row["Branch"])
        assertTrue(info.readText().contains("us|0|$oldKey"))
    }

    private fun entry(path: String, bytes: String): WowClientDownloader.InstallEntry {
        val file = temp.newFile().apply { writeText(bytes) }
        return WowClientDownloader.InstallEntry(path, WowClientIntegrity.md5(file)!!, setOf("Windows", "arm64"))
    }

    @Test fun repairPlansOnlyReportedMismatchesAndLeavesCorrectFilesAlone() {
        val client = temp.newFolder("_forever_")
        val exe = entry("WOW-ARM64.EXE", "release program")
        val dll = entry("live.dll", "release DLL")
        File(client, "Wow-ARM64.exe").writeText("release program")
        File(client, "live.dll").writeText("different DLL")
        val entries = listOf(exe, dll)
        assertTrue(WowClientDownloader.pendingClientFiles(client, entries, setOf("Wow-ARM64.exe")).isEmpty())
        assertEquals(listOf(dll), WowClientDownloader.pendingClientFiles(client, entries, setOf("live.dll")))
        assertEquals("different DLL", File(client, "live.dll").readText())
        File(client, "live.dll").writeText("release DLL")
        assertTrue(WowClientDownloader.pendingClientFiles(client, entries, setOf("live.dll")).isEmpty())
    }

    @Test fun absentOrAmbiguousManifestEntriesFailBeforeDownload() {
        val client = temp.newFolder("_forever_")
        val exe = entry("Wow-ARM64.exe", "release program")
        val other = entry("WOW-ARM64.EXE", "different program")
        assertThrows(IllegalStateException::class.java) {
            WowClientDownloader.pendingClientFiles(client, listOf(exe), setOf("other.dll"))
        }
        assertThrows(IllegalStateException::class.java) {
            WowClientDownloader.pendingClientFiles(client, listOf(exe, other), setOf("Wow-ARM64.exe"))
        }
        assertTrue(client.list().orEmpty().isEmpty())
    }

    @Test fun manifestCaseMatchesTheExecutableActuallyLaunchedOnAndroid() {
        val file = WowClientDownloader.InstallEntry("WOW-ARM64.EXE", currentKey, setOf("Windows", "arm64"))
        assertEquals("Wow-ARM64.exe", file.relativePath)
    }
}
