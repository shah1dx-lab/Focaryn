package dev.focaryn.lock

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Small text helpers for times. Pure Kotlin so they can be unit tested. */
object Fmt {
    /** "4d 1h", "3h 20m", "12m", "less than 1m". Never negative. */
    fun span(ms: Long): String {
        val total = if (ms < 0) 0L else ms / 1000L
        val d = total / 86400L
        val h = (total % 86400L) / 3600L
        val m = (total % 3600L) / 60L
        return when {
            d > 0 -> "${d}d ${h}h"
            h > 0 -> "${h}h ${m}m"
            m > 0 -> "${m}m"
            else -> "less than 1m"
        }
    }

    /** Long waits in words: "about 4 years", "about 5 months". Shorter ones as [span]. */
    fun longSpan(ms: Long): String {
        val days = ms / 86_400_000L
        return when {
            days >= 700L -> "about " + (days + 182L) / 365L + " years"
            days >= 60L -> "about " + (days + 15L) / 30L + " months"
            else -> span(ms)
        }
    }

    /** "Jan 3, 14:20" in the phone's time zone. */
    fun dateTime(ms: Long): String = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(ms))

    /** "Jan 3 2027, 14:20" for dates far away. */
    fun dateTimeYear(ms: Long): String = SimpleDateFormat("MMM d yyyy, HH:mm", Locale.getDefault()).format(Date(ms))
}
