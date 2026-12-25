package app.gamenative.ui.screen.wow

import android.os.SystemClock
import android.os.Process
import com.winlator.core.OneShotTasks
import com.winlator.core.RuntimeLog
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Created only for an enabled session; no worker, sysfs reads or files while off. */
internal class DiagnosticSampler(val directory: File, detailed: Boolean, private val context: android.content.Context? = null) : AutoCloseable {
    init {
        if (app.gamenative.ui.widget.GameGpuMemory.driverMemFile == null)
            directory.parentFile?.parentFile?.parentFile?.let { app.gamenative.ui.widget.GameGpuMemory.driverMemFile = File(it, "turnrip-mem") }
    }
    val frames = DiagnosticFrames()
    val display = WowDisplayGeometry(directory)
    // New columns are appended so existing CSV readers keep their column positions.
    private val performanceHeader = "elapsed_ms,frame_source,frame_intervals,mean_interval_ms,max_interval_ms,over33ms,cpu0_cap_khz,cpu0_cur_khz,cpu6_cap_khz,cpu6_cur_khz,app_rss_kb,gpu_busy,scanout_frames,compositor_frames,scanout_state,frame_window,frame_windows," +
        com.winlator.renderer.VulkanRenderer.DISPLAY_STATS_HEADER + "," + com.winlator.xserver.extensions.PresentPhase.RELEASE_STATS_HEADER +
        ",power_mw,gpu_mhz,battery_status,gpu_mhz_kgsl,kgsl_cp0_mhz,kgsl_cp1_mhz,kgsl_alwayson_mhz,game_gpu_mem_mb," +
        "cpu0_min_khz,cpu6_min_khz,own_cpu_pct,phone_cpu_pct,batt_power_mw,batt_status,batt_temp_c,thermal_status"
    // Both CSVs rotate (the newest part plus a .previous one) and repeat their header: a log that stopped at its size limit lost
    // the end of a long session, which is where the player saw the problem (1.1.1: frames.csv ended ~32 min into a 58 min game).
    private val writer = RuntimeLog(File(directory,"performance.csv"), 1024L*1024, true, (performanceHeader + "\n").toByteArray())
    // One row per game frame (see VulkanRenderer.takeFrameLog): when its content arrived, went to the panel and was shown.
    private val frameWriter = RuntimeLog(File(directory,"frames.csv"), 8L*1024*1024, true,
        "present_id,kind,content_gen,content_updates,content_ns,queue_ns,display_ns,margin_us\n".toByteArray())
    private val logcatWriter=RuntimeLog(File(directory,"app-logcat.log"),RuntimeLog.MAX_BYTES,true)
    private val logcat = try {
        ProcessBuilder("/system/bin/logcat","--uid=${Process.myUid()}","-v","threadtime","-T","1",if(detailed) "*:D" else "*:W")
            .redirectErrorStream(true).start()
    } catch (e:Exception) {
        val b=("Own-UID logcat unavailable: ${e.javaClass.simpleName}\n").toByteArray();logcatWriter.append(b,b.size)
        null
    }
    private val executor = Executors.newSingleThreadScheduledExecutor { task -> Thread(task,"wow-diagnostic-sampler") }
    init {
        // A header line, so an empty capture (no warnings from this app) can be told from a capture that never ran.
        if (logcat != null) {
            val b = ("# own-UID logcat, ${if (detailed) "*:D" else "*:W (warnings and errors only)"}, started ${java.util.Date()}\n").toByteArray()
            logcatWriter.append(b, b.size)
        }
        logcat?.let { child -> OneShotTasks.execute {
            try { child.inputStream.use { input -> val buffer=ByteArray(8192);while(true) { val n=input.read(buffer);if(n<0)break;logcatWriter.append(buffer,n) } } }
            catch (_:Exception) { }
            finally { logcatWriter.close() }
        } }
        com.winlator.renderer.ScanoutStats.reset()
        com.winlator.renderer.FrameTrace.set(true)
        executor.scheduleWithFixedDelay({
            try {
                val f=frames.take()
                val values=listOf(SystemClock.elapsedRealtime(),f.source,f.intervals,f.meanMs,f.maxMs,f.over33Ms,
                    read("/sys/devices/system/cpu/cpufreq/policy0/scaling_max_freq"),read("/sys/devices/system/cpu/cpufreq/policy0/scaling_cur_freq"),
                    read("/sys/devices/system/cpu/cpufreq/policy6/scaling_max_freq"),read("/sys/devices/system/cpu/cpufreq/policy6/scaling_cur_freq"),
                    try { File("/proc/self/status").useLines { lines -> lines.firstOrNull { it.startsWith("VmRSS:") }?.substringAfter(':')?.trim() ?: "N/A" } } catch (_:Exception) { "N/A" },
                    read("/sys/class/kgsl/kgsl-3d0/gpubusy"))
                line(values.joinToString(",") { it.toString().replace(',',' ').replace('\n',' ') } + "," +
                    com.winlator.renderer.ScanoutStats.take() + ",${f.windowId},${f.windows}," +
                    com.winlator.renderer.VulkanRenderer.takeDisplayStats() + "," + com.winlator.xserver.extensions.PresentPhase.takeReleaseStats() +
                    "," + powerMilliwatts() + "," + read("/sys/class/kgsl/kgsl-3d0/clock_mhz") + "," + read("/sys/class/power_supply/battery/status").replace(',',' ') +
                    "," + counterColumns() + "," + (app.gamenative.ui.widget.GameGpuMemory.bytes()?.let { it / (1024L * 1024L) }?.toString() ?: "N/A") +
                    "," + read("/sys/devices/system/cpu/cpufreq/policy0/scaling_min_freq") + "," + read("/sys/devices/system/cpu/cpufreq/policy6/scaling_min_freq") +
                    "," + loadColumns() + "," + batteryColumns())
                probeAt(SystemClock.elapsedRealtime())
                writeFrameLog()
            } catch (_:Exception) { }
        },1,1,TimeUnit.SECONDS)
    }
    /**
     * 1.3.8 (A850 1.3.7 diag: every core at max from the first second, 15 W, same build normal the evening before): whose load it
     * is. own_cpu_pct = CPU time of the app and the game processes (100 = one core busy), phone_cpu_pct = the whole phone from
     * /proc/stat (N/A where denied); the min clocks show a floor set from outside; battery and thermal state from the system.
     */
    private var ownTicksBefore: Map<Int, Long>? = null
    private var phoneBefore: LongArray? = null
    private var loadAtNs = 0L
    private val clockTicks = runCatching { android.system.Os.sysconf(android.system.OsConstants._SC_CLK_TCK) }.getOrDefault(100L).coerceAtLeast(1L)
    private fun loadColumns(): String {
        val now = System.nanoTime()
        val own = app.gamenative.ui.widget.SystemMetricsSources.readProcessCpuTicks()
        val phone = phoneTicks(File("/proc/stat"))
        val elapsedNs = now - loadAtNs
        val previous = ownTicksBefore
        val ownPct = if (own != null && previous != null && elapsedNs > 0)
            (app.gamenative.ui.widget.SystemMetricsSources.deltaTicks(previous, own) * 100.0e9 / clockTicks / elapsedNs).toLong().toString()
        else "N/A"
        val before = phoneBefore
        val phonePct = if (before != null && phone != null) busyPercent(before, phone)?.toString() ?: "N/A" else "N/A"
        ownTicksBefore = own
        phoneBefore = phone
        loadAtNs = now
        return "$ownPct,$phonePct"
    }
    private fun batteryColumns(): String {
        val ctx = context ?: return "N/A,N/A,N/A,N/A"
        return runCatching {
            val bm = ctx.getSystemService(android.os.BatteryManager::class.java)
            val intent = ctx.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
            val ua = kotlin.math.abs(bm.getLongProperty(android.os.BatteryManager.BATTERY_PROPERTY_CURRENT_NOW))
            val mv = intent?.getIntExtra(android.os.BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
            val mw = if (ua > 0 && mv > 0) (ua * mv / 1_000_000L).toString() else "N/A"
            val status = when (intent?.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1)) {
                android.os.BatteryManager.BATTERY_STATUS_CHARGING -> "charging"
                android.os.BatteryManager.BATTERY_STATUS_DISCHARGING, android.os.BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "battery"
                android.os.BatteryManager.BATTERY_STATUS_FULL -> "full"
                else -> "N/A"
            }
            val temp = intent?.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0)?.takeIf { it > 0 }?.let { (it / 10).toString() } ?: "N/A"
            val thermal = if (android.os.Build.VERSION.SDK_INT >= 29)
                ctx.getSystemService(android.os.PowerManager::class.java).currentThermalStatus.toString() else "N/A"
            "$mw,$status,$temp,$thermal"
        }.getOrDefault("N/A,N/A,N/A,N/A")
    }
    /** 1.3.4: the GPU cycle counter (KGSL perfcounters) next to the sysfs clock, so phones that deny clock_mhz (Adreno 850) still log it. */
    private var counterBefore: app.gamenative.ui.widget.KgslCounters.Sample? = null
    private fun counterColumns(): String {
        val counters = app.gamenative.ui.widget.KgslCounters
        val now = counters.read() ?: return "N/A,N/A,N/A,N/A"
        val before = counterBefore
        counterBefore = now
        if (before == null) return "${now.directMhz ?: "N/A"},N/A,N/A,N/A"
        val elapsed = now.timeNs - before.timeNs
        fun rate(a: Long, b: Long) = counters.mhz(a, b, elapsed)?.toString() ?: "N/A"
        return (counters.gpuMHz(before, now)?.toString() ?: "N/A") + "," + rate(before.cp0, now.cp0) + "," + rate(before.cp1, now.cp1) + "," +
            rate(before.alwaysOn, now.alwaysOn)
    }
    /** gpu-probe.txt: what this phone lets the app read for the GPU clock and memory, at 1 min and 5 min into the session. */
    private val startedAt = SystemClock.elapsedRealtime()
    private var probesDone = 0
    private fun probeAt(now: Long) {
        val due = when (probesDone) { 0 -> 60_000L; 1 -> 300_000L; else -> return }
        if (now - startedAt < due) return
        probesDone++
        val text = StringBuilder("# ${java.util.Date()} (${(now - startedAt) / 1000} s into the session)\n")
        text.append("KGSL counters: ").append(app.gamenative.ui.widget.KgslCounters.status()).append('\n')
        for (path in listOf("/sys/class/kgsl/kgsl/page_alloc", "/sys/class/kgsl/kgsl/coherent", "/sys/class/kgsl/kgsl-3d0/gpu_model",
                "/sys/class/kgsl/kgsl-3d0/clock_mhz", "/sys/class/kgsl/kgsl/proc"))
            text.append(path).append(": ").append(probeFile(File(path))).append('\n')
        for (pid in app.gamenative.ui.widget.GameGpuMemory.ownPids()) {
            val comm = read("/proc/$pid/comm")
            val dir = File("/sys/class/kgsl/kgsl/proc/$pid")
            text.append("pid ").append(pid).append(' ').append(comm).append(": kgsl ")
            text.append(if (dir.isDirectory) dir.list().orEmpty().sorted().joinToString(" ") { "$it=" + probeFile(File(dir, it)) } else probeFile(dir))
            text.append("; smaps kgsl ").append(smapsKgsl(pid)).append('\n')
        }
        runCatching { File(directory, "gpu-probe.txt").appendText(text.toString()) }
    }
    private fun probeFile(file: File): String = when {
        !file.exists() -> "missing"
        file.isDirectory -> if (file.list() == null) "denied" else "dir(${file.list()!!.size})"
        !file.canRead() -> "denied"
        else -> runCatching { file.readText().trim().replace('\n', ' ').take(80) }.getOrElse { "error" }
    }
    /** Size and Rss (kB) of a process's /dev/kgsl mappings; only twice per session (smaps holds the mmap lock). */
    private fun smapsKgsl(pid: Int): String = runCatching {
        var inKgsl = false
        var size = 0L
        var rss = 0L
        File("/proc/$pid/smaps").forEachLine { line ->
            val first = line.substringBefore(' ')
            if (first.contains('-') && first.all { it.isLetterOrDigit() || it == '-' }) inKgsl = line.contains("kgsl")
            else if (inKgsl && line.startsWith("Size:")) size += line.filter(Char::isDigit).toLongOrNull() ?: 0L
            else if (inKgsl && line.startsWith("Rss:")) rss += line.filter(Char::isDigit).toLongOrNull() ?: 0L
        }
        "size=${size / 1024}MB rss=${rss / 1024}MB"
    }.getOrElse { it.javaClass.simpleName }
    /**
     * Whole-phone draw from the battery (|current| x voltage), like the HUD's PWR; "N/A" when unreadable. Only meaningful while
     * not charging (battery_status), so power A/B tests (settings) can be compared from the logs.
     */
    private fun powerMilliwatts(): String {
        val ua = read("/sys/class/power_supply/battery/current_now").toLongOrNull() ?: return "N/A"
        val uv = read("/sys/class/power_supply/battery/voltage_now").toLongOrNull() ?: return "N/A"
        return (kotlin.math.abs(ua) * uv / 1_000_000_000L).toString()
    }
    internal companion object {
        /** utime + stime of one /proc/<pid>/stat line (fields 14 and 15, counted after the ')' of the command name). */
        fun processTicks(file: File): Long = runCatching {
            app.gamenative.ui.widget.SystemMetricsSources.readFirstLine(file.path)
                ?.let(app.gamenative.ui.widget.SystemMetricsSources::processCpuTicks) ?: 0L
        }.getOrDefault(0L)

        /** All-CPU tick counters from /proc/stat ("cpu  user nice system idle iowait irq softirq steal"), or null when denied. */
        fun phoneTicks(file: File): LongArray? = runCatching {
            file.useLines { lines -> lines.first { it.startsWith("cpu ") } }.substringAfter("cpu").trim().split(Regex("\\s+")).take(8).map { it.toLong() }.toLongArray()
        }.getOrNull()

        /** Busy share between two /proc/stat samples, in percent of all cores. */
        fun busyPercent(before: LongArray, after: LongArray): Int? {
            if (before.size < 4 || before.size != after.size) return null
            if (after.indices.any { after[it] < before[it] }) return null
            val total = after.sum() - before.sum()
            if (total <= 0) return null
            val idle = (after[3] + after.getOrElse(4) { 0 }) - (before[3] + before.getOrElse(4) { 0 })
            return ((total - idle) * 100 / total).toInt()
        }
    }
    private fun read(path: String) = app.gamenative.ui.widget.SystemMetricsSources.readFirstLine(path)?.trim()?.take(128) ?: "N/A"
    @Synchronized private fun line(value:String) { val b=(value+"\n").toByteArray();writer.append(b,b.size) }
    @Synchronized private fun frameLine(value:String) { val b=(value+"\n").toByteArray();frameWriter.append(b,b.size) }
    private fun writeFrameLog() {
        val rows = com.winlator.renderer.VulkanRenderer.takeFrameLog()
        if (rows.isEmpty()) return
        val text = StringBuilder(rows.size * 12)
        var i = 0
        while (i + 7 < rows.size) {
            val kind = when (rows[i + 1].toInt()) { 1 -> "shown"; 2 -> "dropped"; 3 -> "missing"; 4 -> "skipped"; else -> "?" }
            text.append(rows[i]).append(',').append(kind).append(',').append(rows[i + 2]).append(',').append(rows[i + 3]).append(',')
                .append(rows[i + 4]).append(',').append(rows[i + 5]).append(',').append(rows[i + 6]).append(',').append(rows[i + 7] / 1000).append('\n')
            i += 8
        }
        val bytes = text.toString().toByteArray()
        synchronized(this) { frameWriter.append(bytes, bytes.size) }
    }
    @Synchronized override fun close() { com.winlator.renderer.FrameTrace.set(false);executor.shutdownNow();logcat?.destroy();logcatWriter.close();writer.close();frameWriter.close() }
}
