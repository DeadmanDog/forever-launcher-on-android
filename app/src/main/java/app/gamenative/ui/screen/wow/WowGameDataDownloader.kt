package app.gamenative.ui.screen.wow

import android.content.Context
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Downloads the whole game data (the build's download manifest for Windows ARM64 + the game language + region) straight into
 * WoW's local storage, before the game runs: CDN archive pieces of up to 8 MB, 8 at a time, from Blizzard's own regional CDN.
 * The game streams the same files itself while it runs, but only what it is about to show, at about 2 MB/s on the phone; this
 * runs at the line's speed (15-18 MB/s measured on LTE from eu.cdn.blizzard.com). Priority 0 first (what the game needs to
 * start), then 1, then 2. Files the storage already has are skipped, so a stopped download continues where it was.
 */
internal object WowGameDataDownloader {
    data class Progress(val done: Long, val total: Long, val bytesPerSecond: Double, val preparing: Boolean)

    private const val THREADS = 8
    private const val RANGE_MAX = 8L * 1024 * 1024
    private const val GAP_MAX = 256L * 1024
    private const val CHECKPOINT_BYTES = 512L * 1024 * 1024

    private class Job(val archive: Int, val start: Long, val end: Long, val items: IntArray)
    private class Result(val job: Job, val data: ByteArray)

    fun run(context: Context, gameRoot: File, cancelled: () -> Boolean, onProgress: (Progress) -> Unit) {
        if (cancelled()) return
        onProgress(Progress(0, 0, 0.0, true))
        if (cancelled()) return
        val row = WowClientDownloader.activeBuild(File(gameRoot, ".build.info"))
        check(row["Product"] == WowClientDownloader.TARGET_PRODUCT) { "Install the game first." }
        val cdn = WowClientDownloader.Cdn(row.getValue("CDN Hosts").split(" ").filter { it.isNotBlank() }, row.getValue("CDN Path"), row["Branch"])
        val buildConfig = WowClientDownloader.parseConfig(String(cdn.requireConfig(row.getValue("Build Key"))))
        if (cancelled()) return
        val cdnConfig = WowClientDownloader.parseConfig(String(cdn.requireConfig(row.getValue("CDN Key"))))
        if (cancelled()) return
        val locale = WowGameData.locale(context, gameRoot)
        val counter = WowClientDownloader.DownloadManifestCounter(
            setOf("Windows", "arm64", locale, row["Branch"].orEmpty().uppercase(java.util.Locale.ROOT), "speech", "text"), keep = true)
        WowClientDownloader.blteDecode(cdn.require("data", buildConfig.getValue("download")[1]), counter)
        val entries = counter.selectedEntries()
        if (cancelled()) return
        val total = entries.sizes.sum()

        val template = context.assets.open("casc/shmem.template").use { it.readBytes() }
        val done = WowCasc.Storage.open(File(gameRoot, "Data/data"), template).use { storage ->
            downloadMissing(gameRoot, storage, entries, total, cdn, cdnConfig.getValue("archives"), cancelled, onProgress)
        }
        onProgress(Progress(done, total, 0.0, false))
    }

    private fun downloadMissing(
        gameRoot: File,
        storage: WowCasc.Storage,
        entries: WowClientDownloader.DownloadManifestCounter.Entries,
        total: Long,
        cdn: WowClientDownloader.Cdn,
        archives: List<String>,
        cancelled: () -> Boolean,
        onProgress: (Progress) -> Unit,
    ): Long {
        val present = storage.presentPrefixes()
        fun prefix(i: Int) = ByteBuffer.wrap(entries.keys, i * 16, 8).long
        val todo = (0 until entries.count).filter { present.binarySearch(prefix(it)) < 0 }.toIntArray()
        var done = total - todo.sumOf { entries.sizes[it] }
        onProgress(Progress(done, total, 0.0, true))
        if (todo.isEmpty() || cancelled()) return done

        // Where each missing file sits: the CDN archive indexes the install keeps in Data/indices (fetched when missing).
        val byPrefix = todo.sortedBy { prefix(it) }.toIntArray()
        val prefixes = LongArray(byPrefix.size) { prefix(byPrefix[it]) }
        val archiveOf = IntArray(entries.count) { -1 }
        val offsetOf = LongArray(entries.count)
        val sizeOf = IntArray(entries.count)
        val indices = File(gameRoot, "Data/indices").apply { mkdirs() }
        val locator = Executors.newFixedThreadPool(4)
        try {
            archives.mapIndexed { ai, archive ->
                locator.submit {
                    if (cancelled()) return@submit
                    val local = File(indices, "$archive.index")
                    val cached = if (local.isFile) local.readBytes().takeIf { wholeIndex(it.size) } else null
                    val data = cached ?: (cdn.fetch("data", "$archive.index") ?: return@submit).also { writeAtomically(local, it) }
                    val bb = ByteBuffer.wrap(data)
                    var block = 0
                    val dataEnd = indexBlocks(data.size) * 4096
                    while (block + 4096 <= dataEnd) {
                        var p = block
                        while (p <= block + 4096 - 24) {
                            val pre = bb.getLong(p)
                            if (pre == 0L && bb.getLong(p + 8) == 0L) break
                            val at = prefixes.binarySearch(pre)
                            if (at >= 0) {
                                val i = byPrefix[at]
                                if ((0 until 16).all { data[p + it] == entries.keys[i * 16 + it] }) synchronized(archiveOf) {
                                    archiveOf[i] = ai; sizeOf[i] = bb.getInt(p + 16); offsetOf[i] = bb.getInt(p + 20).toLong() and 0xFFFFFFFFL
                                }
                            }
                            p += 24
                        }
                        block += 4096
                    }
                }
            }.forEach { it.get() }
        } finally { locator.shutdownNow() }
        if (cancelled()) return done

        // Jobs: priority first, then archive and offset; neighbouring files of an archive are fetched as one range.
        val ordered = todo.sortedWith(compareBy<Int>({ entries.priorities[it].toInt() }, { archiveOf[it] }, { offsetOf[it] })).toIntArray()
        val jobs = ArrayList<Job>()
        var i = 0
        while (i < ordered.size) {
            val first = ordered[i]
            if (archiveOf[first] < 0) { jobs += Job(-1, 0, entries.sizes[first] - 1, intArrayOf(first)); i++; continue }
            val group = arrayListOf(first)
            var end = offsetOf[first] + sizeOf[first]
            var j = i + 1
            while (j < ordered.size) {
                val n = ordered[j]
                if (archiveOf[n] != archiveOf[first] || entries.priorities[n] != entries.priorities[first]) break
                if (offsetOf[n] - end > GAP_MAX || offsetOf[n] + sizeOf[n] - offsetOf[first] > RANGE_MAX) break
                group += n; end = maxOf(end, offsetOf[n] + sizeOf[n]); j++
            }
            jobs += Job(archiveOf[first], offsetOf[first], end - 1, group.toIntArray())
            i = j
        }

        val pool = Executors.newFixedThreadPool(THREADS)
        val slots = Semaphore(THREADS * 2)
        val results = LinkedBlockingQueue<Result>()
        val failure = AtomicReference<Throwable?>(null)
        val meter = WowClientDownloader.TransferMeter()
        var lastReport = 0L
        var sinceCheckpoint = 0L
        var submitted = 0
        var received = 0
        fun submitNext(): Boolean {
            if (submitted >= jobs.size || cancelled() || failure.get() != null) return false
            if (!slots.tryAcquire()) return false
            val job = jobs[submitted++]
            pool.submit {
                try {
                    val data = if (job.archive < 0) {
                        cdn.fetchFast("data", hexKey(entries.keys, job.items[0]), null, onBytes = meter::add)
                    } else {
                        cdn.fetchFast("data", archives[job.archive], job.start..job.end, onBytes = meter::add)
                    } ?: throw IOException("Missing on the CDN: ${if (job.archive < 0) hexKey(entries.keys, job.items[0]) else archives[job.archive]}")
                    results.put(Result(job, data))
                } catch (e: Throwable) {
                    failure.compareAndSet(null, e); results.put(Result(job, ByteArray(0)))
                }
            }
            return true
        }
        try {
            while (true) {
                while (submitNext()) Unit
                if (received == submitted && (submitted >= jobs.size || cancelled() || failure.get() != null)) break
                val r = results.poll(500, TimeUnit.MILLISECONDS) ?: continue
                received++; slots.release()
                if (failure.get() != null) continue
                for (item in r.job.items) {
                    val (off, len) = if (r.job.archive < 0) 0 to r.data.size else (offsetOf[item] - r.job.start).toInt() to sizeOf[item]
                    verify(entries.keys, item, r.data, off, len)
                    storage.add(entries.keys.copyOfRange(item * 16, item * 16 + 16), r.data, off, len)
                    done += entries.sizes[item]; sinceCheckpoint += len
                }
                if (sinceCheckpoint >= CHECKPOINT_BYTES) { storage.checkpoint(); sinceCheckpoint = 0 }
                val now = System.currentTimeMillis()
                if (now - lastReport > 500) { lastReport = now; onProgress(Progress(done, total, meter.speed().toDouble() * 1048576, false)) }
            }
        } finally {
            pool.shutdownNow()
        }
        failure.get()?.let { throw it }
        return done
    }

    /**
     * A CDN archive index is N 4096-byte blocks of 24-byte entries, then a table of contents (each block's last key, 16 bytes,
     * and its 8-byte hash) and a 28-byte footer. Only the blocks hold entries: the table repeats real keys, so reading it as
     * entries gave a file a wrong size and offset.
     */
    internal fun indexBlocks(size: Int): Int = if (size < 28) 0 else (size - 28) / (4096 + 24)

    /** True when the size is exactly whole blocks plus their table and footer (a half-written copy is not). */
    internal fun wholeIndex(size: Int): Boolean = size >= 28 && (size - 28) % (4096 + 24) == 0

    /** Writes through a temp file and renames it, so a crash never leaves a half-written index that later loads as valid. */
    internal fun writeAtomically(target: File, data: ByteArray) {
        val temp = File(target.parentFile, ".${target.name}.${Thread.currentThread().id}.tmp")
        temp.writeBytes(data)
        if (!temp.renameTo(target)) { temp.delete(); error("Could not save ${target.name}") }
    }

    private fun hexKey(keys: ByteArray, i: Int) = (0 until 16).joinToString("") { "%02x".format(keys[i * 16 + it]) }

    /** Validates the existing BLTE checksums before adding an asset to the playable CASC data. */
    internal fun verify(keys: ByteArray, item: Int, data: ByteArray, off: Int, len: Int) {
        check(len >= 8 && off >= 0 && off <= data.size - len) { "Corrupt download: truncated BLTE" }
        val entry = ByteBuffer.wrap(data, off, len).slice()
        check(entry.int == 0x424c5445) { "Corrupt download: not BLTE" }
        val headerSize = entry.int
        check(headerSize == 0 || headerSize in 12..len) { "Corrupt download: invalid BLTE header size" }
        val digest = MessageDigest.getInstance("MD5")
        digest.update(data, off, if (headerSize > 0) headerSize else len)
        val contentKey = digest.digest()
        check(contentKey.indices.all { contentKey[it] == keys[item * 16 + it] }) { "Corrupt download: checksum mismatch" }
        if (headerSize == 0) return

        val count = entry.int and 0xffffff
        check(count > 0 && count <= (headerSize - 12) / 24) { "Corrupt download: truncated BLTE chunk table" }
        var offset = headerSize
        repeat(count) {
            val size = entry.int
            entry.int // Decoded size; the encoded bytes below are what the chunk checksum covers.
            check(size > 0 && size <= len - offset) { "Corrupt download: truncated BLTE chunk" }
            digest.update(data, off + offset, size)
            check(digest.digest().all { it == entry.get() }) { "Corrupt download: BLTE chunk checksum mismatch" }
            offset += size
        }
        check(offset == len) { "Corrupt download: unexpected BLTE data length" }
    }
}
