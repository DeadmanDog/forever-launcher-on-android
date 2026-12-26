package app.gamenative.ui.widget

import java.io.File

/**
 * 1.3.4: GPU memory of the game's own processes. KGSL's system-wide page_alloc is denied on some phones (RedMagic 12 Pro /
 * Adreno 850), and the app's own graphics memory misses the game: it runs in separate Wine processes (the HUD showed ~73 MB).
 * Android hides other users' processes from /proc, so the listed pids are the app and the processes it started; KGSL keeps
 * per-process totals in /sys/class/kgsl/kgsl/proc/<pid>/ (gpumem_mapped + gpumem_unmapped, bytes).
 */
internal object GameGpuMemory {
    internal var procRoot: File = File("/proc")
    internal var kgslProcRoot: File = File("/sys/class/kgsl/kgsl/proc")

    fun ownPids(): List<Int> = procRoot.listFiles { file -> file.name.all(Char::isDigit) }.orEmpty().mapNotNull { it.name.toIntOrNull() }

    private fun readBytes(file: File): Long? = SystemMetricsSources.readLongFromLine(file.path)?.takeIf { it >= 0 }

    /** One pid's KGSL memory, or null when its directory is unreadable. */
    fun kgslBytes(pid: Int): Long? {
        val dir = File(kgslProcRoot, pid.toString())
        val mapped = readBytes(File(dir, "gpumem_mapped"))
        val unmapped = readBytes(File(dir, "gpumem_unmapped"))
        if (mapped == null && unmapped == null) return null
        return (mapped ?: 0L) + (unmapped ?: 0L)
    }

    /**
     * 1.3.6: Adreno 850 denies /sys/class/kgsl/kgsl/proc, but the game's own /proc/<pid>/maps is readable: the summed size of its
     * /dev/kgsl-3d0 mappings (Wow-ARM64: ~270 MB in Darkshore). maps, not smaps: no page walk; still at most every 5 s.
     */
    internal var mappedClock: () -> Long = { System.nanoTime() / 1_000_000L }
    private var mappedAt = Long.MIN_VALUE
    private var mapped: Long? = null

    fun mappedBytes(pid: Int): Long? = runCatching {
        var sum = 0L
        var any = false
        File(procRoot, "$pid/maps").forEachLine { line ->
            val device = "/dev/kgsl-3d0"
            val path = line.indexOf(device)
            val endOfPath = path + device.length
            if (path <= 0 || !line[path - 1].isWhitespace() ||
                (endOfPath < line.length && !line[endOfPath].isWhitespace())) return@forEachLine
            val range = line.substringBefore(' ')
            val start = range.substringBefore('-').toLongOrNull(16) ?: return@forEachLine
            val end = range.substringAfter('-').toLongOrNull(16) ?: return@forEachLine
            if (end > start) { sum += end - start; any = true }
        }
        if (any) sum else null
    }.getOrNull()

    fun mappedBytes(pids: List<Int>): Long? {
        var any = false
        var sum = 0L
        for (pid in pids) {
            val bytes = mappedBytes(pid) ?: continue
            any = true
            sum += bytes
        }
        return if (any) sum else null
    }

    /**
     * 1.3.7: the Vulkan memory the driver itself has allocated (TurnRIP A850 test11 writes it to <driverMemFile>.<pid> every
     * second): every image and buffer, not only the CPU-mapped ones. Files older than 5 s belong to exited processes.
     */
    @Volatile internal var driverMemFile: File? = null
    internal var wallClock: () -> Long = { System.currentTimeMillis() }

    fun driverBytes(base: File? = driverMemFile): Long? {
        val dir = base?.parentFile ?: return null
        val now = wallClock()
        var any = false
        var sum = 0L
        val prefix = base.name + "."
        dir.listFiles { f ->
            val name = f.name
            name.startsWith(prefix) && name.length > prefix.length && (prefix.length until name.length).all { name[it] in '0'..'9' }
        }.orEmpty().forEach { f ->
            if (now - f.lastModified() !in 0L..5_000L) return@forEach
            val bytes = SystemMetricsSources.readLongFromLine(f.path) ?: return@forEach
            if (bytes < 0) return@forEach
            any = true
            sum += bytes
        }
        return if (any && sum > 0) sum else null
    }

    /** The driver's own count, else KGSL per-process totals, else the mapped size of the own processes' KGSL buffers (cached 5 s). */
    @Synchronized
    fun bytes(): Long? {
        driverBytes()?.let { return it }
        kgslBytes()?.takeIf { it > 0L }?.let { return it }
        val now = mappedClock()
        if (mappedAt == Long.MIN_VALUE || now - mappedAt >= 5_000L) {
            mapped = mappedBytes(ownPids())?.takeIf { it > 0 }
            mappedAt = now
        }
        return mapped
    }

    /** All own processes together, or null when no process's KGSL totals are readable. */
    fun kgslBytes(pids: List<Int> = ownPids()): Long? {
        var any = false
        var sum = 0L
        for (pid in pids) {
            val bytes = kgslBytes(pid) ?: continue
            any = true
            sum += bytes
        }
        return if (any) sum else null
    }
}
