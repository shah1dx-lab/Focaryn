package dev.focaryn.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import dev.focaryn.R
import dev.focaryn.guard

/** A plain notification (default importance). Never throws. */
object Notice {
    private const val CHANNEL = "focaryn_events"

    fun cancel(ctx: Context, id: Int) {
        guard { (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(id) }
    }

    fun show(ctx: Context, id: Int, title: String, text: String) {
        guard {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Focaryn alerts", NotificationManager.IMPORTANCE_DEFAULT),
            )
            val n = Notification.Builder(ctx, CHANNEL)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setSmallIcon(R.drawable.ic_stat_focaryn)
                .setAutoCancel(true)
                .build()
            nm.notify(id, n)
        }
    }
}
