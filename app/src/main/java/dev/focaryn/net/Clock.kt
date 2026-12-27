package dev.focaryn.net

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import dev.focaryn.data.Cat
import dev.focaryn.data.Db
import dev.focaryn.data.EventLog
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The trusted clock. It never reads the phone's wall clock.
 *
 * An anchor is (trusted time, elapsedRealtime, boot count). elapsedRealtime cannot be set by the
 * user and restarts at a reboot; then the anchor is void until the next successful check, so
 * every lock stays locked while offline (fail closed).
 *
 * Primary source: drand. Backup, for Date locks only: HTTPS Date headers.
 */
object TrustedClock {
    enum class Source(val label: String) { DRAND("drand"), DATE_HEADER("web date") }

    data class Status(
        val verified: Boolean,
        val source: Source?,
        val nowMs: Long?,
        /** How long ago the last successful check was, or null if none since boot. */
        val lastOkAgoMs: Long?,
    )

    private const val PREFS = "focaryn_clock"
    private const val RESYNC_MS = 30L * 60L * 1000L
    private const val RETRY_MS = 2L * 60L * 1000L

    @Volatile private var lastTryElapsed = -1L
    @Volatile private var infoOk = false

    private fun prefs(ctx: Context) =
        Db.deviceContext(ctx).getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun bootCount(ctx: Context): Int =
        Settings.Global.getInt(ctx.contentResolver, Settings.Global.BOOT_COUNT, -1)

    private fun anchorNow(ctx: Context, key: String): Long? {
        val p = prefs(ctx)
        val t = p.getLong(key + "_t", 0L)
        if (t == 0L) return null
        val e = p.getLong(key + "_e", 0L)
        val b = p.getInt(key + "_b", -2)
        val el = SystemClock.elapsedRealtime()
        if (b != bootCount(ctx) || el < e) return null
        return t + (el - e)
    }

    private fun saveAnchor(ctx: Context, key: String, trustedMs: Long) {
        // Never move the clock backwards: a stale relay must not undo a better anchor.
        val existing = anchorNow(ctx, key)
        if (existing != null && existing > trustedMs) return
        prefs(ctx).edit()
            .putLong(key + "_t", trustedMs)
            .putLong(key + "_e", SystemClock.elapsedRealtime())
            .putInt(key + "_b", bootCount(ctx))
            .commit()
    }

    /** Trusted epoch millis, or null when not verified. [allowBackup] adds the web Date source. */
    fun nowMs(ctx: Context, allowBackup: Boolean = true): Long? {
        val d = anchorNow(ctx, "d")
        if (d != null) return d
        return if (allowBackup) anchorNow(ctx, "h") else null
    }

    /** The drand round that is current on the trusted clock, or null. */
    fun nowRound(ctx: Context, allowBackup: Boolean = true): Long? =
        nowMs(ctx, allowBackup)?.let { Drand.roundAt(it) }

    fun status(ctx: Context): Status {
        val d = anchorNow(ctx, "d")
        val h = anchorNow(ctx, "h")
        val ok = prefs(ctx).getLong("ok_e", 0L)
        val okBoot = prefs(ctx).getInt("ok_b", -2)
        val el = SystemClock.elapsedRealtime()
        val ago = if (ok > 0L && okBoot == bootCount(ctx) && el >= ok) el - ok else null
        return when {
            d != null -> Status(true, Source.DRAND, d, ago)
            h != null -> Status(true, Source.DATE_HEADER, h, ago)
            else -> Status(false, null, null, ago)
        }
    }

    /** True when a check should be made now. [needed] is false when no locked item uses time. */
    fun dueForSync(ctx: Context, needed: Boolean): Boolean {
        if (!needed) return false
        val now = SystemClock.elapsedRealtime()
        val st = status(ctx)
        if (lastTryElapsed in 0..now && now - lastTryElapsed < RETRY_MS) return false
        val ago = st.lastOkAgoMs
        return !st.verified || st.source != Source.DRAND || ago == null || ago > RESYNC_MS
    }

    /** Ask the relays (and, failing that, the Date headers). Call off the main thread. */
    fun sync(ctx: Context): Boolean {
        val app = ctx.applicationContext
        lastTryElapsed = SystemClock.elapsedRealtime()
        var saved = false

        val round = fetchDrandRound(app)
        if (round != null) {
            saveAnchor(app, "d", Drand.timeOf(round))
            saved = true
        } else {
            val t = DateHeaderTime.fetch()
            if (t != null) {
                saveAnchor(app, "h", t)
                saved = true
            }
        }
        if (saved) {
            prefs(app).edit()
                .putLong("ok_e", SystemClock.elapsedRealtime())
                .putInt("ok_b", bootCount(app))
                .commit()
        }
        return saved
    }

    private fun fetchDrandRound(ctx: Context): Long? {
        if (!infoOk) {
            var answered = false
            for (relay in Drand.RELAYS) {
                val body = Http.get(relay + "/" + Drand.CHAIN_HASH + "/info", 5000) ?: continue
                answered = true
                if (Drand.infoMatches(body)) {
                    infoOk = true
                } else {
                    EventLog.add(ctx, Cat.SYSTEM, "Drand answer does not match the pinned chain. Drand features are off.")
                }
                break
            }
            if (!answered || !infoOk) return null
        }
        val pool = Executors.newFixedThreadPool(Drand.RELAYS.size)
        try {
            val futures = Drand.RELAYS.map { relay ->
                pool.submit(Callable<Long?> {
                    val body = Http.get(relay + "/" + Drand.CHAIN_HASH + "/public/latest", 6000)
                    if (body == null) null else Drand.parseRound(body)
                })
            }
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(9)
            val rounds = ArrayList<Long>()
            for (f in futures) {
                val left = deadline - System.nanoTime()
                try {
                    val r = f.get(if (left > 0) left else 1L, TimeUnit.NANOSECONDS)
                    if (r != null) rounds.add(r)
                } catch (_: Throwable) {
                }
            }
            return Drand.agree(rounds)
        } finally {
            pool.shutdownNow()
        }
    }
}
