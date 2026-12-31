package dev.focaryn.sleep

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import dev.focaryn.R
import dev.focaryn.guard

/** The sleep reminders. Their own channels, normal notices, the person can swipe them away. */
object SleepNotices {
    private const val LOUD = "focaryn_sleep_warn"
    private const val QUIET = "focaryn_sleep_quiet"
    private const val ID_WARN = 301
    private const val ID_REMIND = 302
    private const val ID_OPEN = 303
    private const val ID_MINUTE = 304

    private fun manager(c: Context) = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun builder(c: Context, channel: String, title: String, text: String): Notification.Builder {
        val nm = manager(c)
        nm.createNotificationChannel(NotificationChannel(LOUD, "Sleep warning", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(QUIET, "Sleep reminder", NotificationManager.IMPORTANCE_LOW))
        return Notification.Builder(c, channel)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setSmallIcon(R.drawable.ic_stat_focaryn)
            .setAutoCancel(true)
    }

    fun warn(c: Context, at: String) = guard {
        manager(c).notify(ID_WARN, builder(c, LOUD, "Sleep in 30 minutes", "Your phone locks at $at.").build())
    }

    fun remind(c: Context, at: String) = guard {
        manager(c).notify(ID_REMIND, builder(c, QUIET, "Sleep in 15 minutes", "Set your alarm and finish your work. Locks at $at.").build())
    }

    /** The countdown shown while a try or the extra minutes run. */
    fun open(c: Context, untilMs: Long) = guard {
        val n = builder(c, QUIET, "Phone is open", "It locks again when this reaches zero.")
            .setWhen(untilMs)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setOnlyAlertOnce(true)
            .setTimeoutAfter((untilMs - System.currentTimeMillis()).coerceAtLeast(1000L))
            .build()
        manager(c).notify(ID_OPEN, n)
    }

    fun oneMinute(c: Context) = guard {
        manager(c).notify(ID_MINUTE, builder(c, LOUD, "1 minute left", "The phone locks again in a minute.").setTimeoutAfter(60_000L).build())
    }

    fun clearReminders(c: Context) = guard {
        manager(c).cancel(ID_WARN)
        manager(c).cancel(ID_REMIND)
    }

    fun clearOpen(c: Context) = guard {
        manager(c).cancel(ID_OPEN)
        manager(c).cancel(ID_MINUTE)
    }
}
