package dev.focaryn.engine

import android.content.Context
import dev.focaryn.data.Cat
import dev.focaryn.data.Db
import dev.focaryn.data.EventLog
import dev.focaryn.guard
import dev.focaryn.net.TrustedClock
import rikka.shizuku.Shizuku

/**
 * Listens for Shizuku's connection (the "binder") and does nothing else with Shizuku: no
 * permission request, no command, never its power.
 * If Shizuku does not send the connection to an app that is not approved inside Shizuku, the
 * listener simply never fires and the countdown does the closing.
 */
object ShizukuWatch {
    @Volatile private var alive = false
    private var installed = false
    private var app: Context? = null

    private val onReceived = Shizuku.OnBinderReceivedListener { received() }
    private val onDead = Shizuku.OnBinderDeadListener { died() }

    private fun prefs(ctx: Context) =
        Db.deviceContext(ctx).getSharedPreferences("focaryn_debug", Context.MODE_PRIVATE)

    @Synchronized
    fun install(ctx: Context) {
        if (installed) return
        installed = true
        app = ctx.applicationContext
        guard { Shizuku.addBinderReceivedListenerSticky(onReceived) }
        guard { Shizuku.addBinderDeadListener(onDead) }
    }

    /** True while Shizuku's connection is alive in this process. */
    fun isAlive(): Boolean {
        if (alive) return true
        return try {
            Shizuku.pingBinder()
        } catch (_: Throwable) {
            false
        }
    }

    /** Was the connection seen at any time since the last reboot? (kept across process restarts) */
    fun seenThisBoot(ctx: Context): Boolean =
        prefs(ctx).getInt("shizuku_seen_boot", -3) == TrustedClock.bootCount(ctx)

    private fun received() {
        alive = true
        val c = app ?: return
        guard {
            val boot = TrustedClock.bootCount(c)
            val first = prefs(c).getInt("shizuku_seen_boot", -3) != boot
            prefs(c).edit().putInt("shizuku_seen_boot", boot).commit()
            if (first) EventLog.add(c, Cat.DEBUG, "Shizuku seen (its connection arrived)")
        }
        Thread { DebugEngine.step(c, "shizuku") }.start()
    }

    private fun died() {
        alive = false
        val c = app ?: return
        guard { EventLog.add(c, Cat.DEBUG, "Shizuku connection ended (Shizuku stopped)") }
    }
}
