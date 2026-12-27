package dev.focaryn.net

import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL

/**
 * Backup clock for Date locks only: the HTTPS "Date" header of several big sites. System CAs only
 * (no user certificates are allowed while locked), so a fake date cannot be fed in. Only a HEAD
 * request is made; nothing about you is sent beyond a normal TLS connection.
 */
object DateHeaderTime {
    private val HOSTS = listOf(
        "https://www.cloudflare.com/",
        "https://www.wikipedia.org/",
        "https://www.microsoft.com/",
    )

    private fun fetchOne(url: String): Long? {
        var c: HttpURLConnection? = null
        return try {
            c = URL(url).openConnection(Proxy.NO_PROXY) as HttpURLConnection
            c.requestMethod = "HEAD"
            c.connectTimeout = 8000
            c.readTimeout = 8000
            c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", Http.UA)
            c.connect()
            val date = c.getHeaderFieldDate("Date", -1L)
            val age = c.getHeaderField("Age")?.toLongOrNull() ?: 0L
            if (date > 0) date + age * 1000 else null
        } catch (_: Throwable) {
            null
        } finally {
            try {
                c?.disconnect()
            } catch (_: Throwable) {
            }
        }
    }

    /** Median of the hosts that answered, but only if at least two agree within 2 minutes. */
    fun fetch(): Long? = pick(HOSTS.mapNotNull { fetchOne(it) })

    /** The agreement rule, separate so it can be unit tested. */
    fun pick(times: List<Long>): Long? {
        if (times.size < 2) return null
        val sorted = times.sorted()
        val median = sorted[sorted.size / 2]
        val agree = times.count { Math.abs(it - median) < 120_000L }
        return if (agree >= 2) median else null
    }
}
