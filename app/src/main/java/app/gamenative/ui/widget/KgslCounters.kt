package app.gamenative.ui.widget

/**
 * 1.3.4: the GPU's own cycle counter through KGSL performance counters (libwow_kgsl_counters.so), for phones whose sysfs clock
 * files are denied to apps (RedMagic 12 Pro / Adreno 850: clock_mhz, gpuclk, devfreq all denied, only gpubusy readable).
 * CP countable 0 (A7xx) or 1 (A8xx) is CP_ALWAYS_COUNT: GPU core clock cycles. Cycles per microsecond between two reads is the
 * average clock while the GPU was clocked. Each caller keeps its own previous [Sample] (the HUD and the diagnostics both read).
 */
object KgslCounters {
    /** [directMhz]: 1.4.1, the clock measured inside one GPU-side read (A850: the CP counters restart whenever the GPU sleeps). */
    class Sample(val timeNs: Long, val cp0: Long, val cp1: Long, val alwaysOn: Long, val directMhz: Int? = null)

    private val loaded: Boolean by lazy { runCatching { System.loadLibrary("wow_kgsl_counters") }.isSuccess }

    @JvmStatic private external fun nativeStatus(): String
    @JvmStatic private external fun nativeRead(): LongArray?

    /** Which counters KGSL gave this process ("g0/c1=ok ..."), or why not. */
    fun status(): String = if (!loaded) "library not loaded" else runCatching { nativeStatus() }.getOrElse { it.javaClass.simpleName }

    // Both HUD and diagnostics poll once a second. Nearby requests can share the same GPU submission.
    private val shared = SampleWindow(System::nanoTime, ::readNative)
    fun read(): Sample? = shared.read()

    internal class SampleWindow(private val clock: () -> Long, private val fetch: () -> Sample?) {
        private var sampledAt: Long? = null
        private var value: Sample? = null

        @Synchronized fun read(): Sample? {
            val now = clock()
            val previous = sampledAt
            if (previous != null && now - previous in 0 until 500_000_000L) return value
            value = fetch()
            sampledAt = now
            return value
        }
    }

    private fun readNative(): Sample? {
        if (!loaded) return null
        val values = runCatching { nativeRead() }.getOrNull() ?: return null
        if (values.size < 4) return null
        return Sample(values[0], values[1], values[2], values[3], values.getOrNull(4)?.takeIf { it in 1..4_000 }?.toInt())
    }

    /** Average MHz of one counter between two samples, or null (counter missing, wrapped, implausible). */
    fun mhz(before: Long, after: Long, elapsedNs: Long): Int? {
        if (before < 0 || after < 0 || after < before || elapsedNs < 50_000_000L) return null
        val value = (after - before) * 1000L / elapsedNs
        return value.takeIf { it in 1..4_000 }?.toInt()
    }

    /** The GPU clock between two samples: the larger plausible CP cycle count (the other countable counts nothing). */
    fun gpuMHz(before: Sample, after: Sample): Int? {
        after.directMhz?.let { return it }
        val elapsed = after.timeNs - before.timeNs
        return listOfNotNull(mhz(before.cp0, after.cp0, elapsed), mhz(before.cp1, after.cp1, elapsed)).maxOrNull()
    }
}
