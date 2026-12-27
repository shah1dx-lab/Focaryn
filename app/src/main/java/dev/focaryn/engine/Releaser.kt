package dev.focaryn.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import dev.focaryn.R
import dev.focaryn.data.Cat
import dev.focaryn.data.EventLog
import dev.focaryn.data.Item
import dev.focaryn.data.ItemStatus
import dev.focaryn.data.Items
import dev.focaryn.guard
import dev.focaryn.lock.ItemData
import dev.focaryn.lock.LockRules
import dev.focaryn.net.TrustedClock

/** Ends locks. Only the trusted clock (or a correct secret) can do this. */
object Releaser {
    private const val CHANNEL = "focaryn_events"

    /** Release every Date lock whose round has arrived. Returns how many were released. */
    @Synchronized
    fun releaseDue(ctx: Context): Int {
        val round = TrustedClock.nowRound(ctx, allowBackup = true) ?: return 0
        var n = 0
        for (item in Items.list(ctx)) {
            if (item.status != ItemStatus.LOCKED) continue
            val lock = ItemData.fromJson(item.json).lock ?: continue
            if (LockRules.dateDue(lock, round)) {
                release(ctx, item, "its date has arrived")
                n++
            }
        }
        return n
    }

    /** Mark one item Released, log it and tell the person. */
    fun release(ctx: Context, item: Item, why: String) {
        val updated = item.copy(status = ItemStatus.RELEASED)
        if (!Items.update(ctx, updated)) return
        EventLog.add(ctx, Cat.LOCKS, "Released ${item.title}: $why", item.id)
        notify(ctx, "Lock ended", item.title + " is no longer locked.")
    }

    private fun notify(ctx: Context, title: String, text: String) {
        guard {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Focaryn alerts", NotificationManager.IMPORTANCE_DEFAULT),
            )
            val n = Notification.Builder(ctx, CHANNEL)
                .setContentTitle(title)
                .setContentText(text)
                .setSmallIcon(R.drawable.ic_stat_focaryn)
                .setAutoCancel(true)
                .build()
            nm.notify((System.nanoTime() and 0x7fffffff).toInt(), n)
        }
    }
}
