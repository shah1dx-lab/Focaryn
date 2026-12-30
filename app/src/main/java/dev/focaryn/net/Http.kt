package dev.focaryn.net

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL

/**
 * The only way the app talks to the internet. Every request:
 *  - bypasses the system proxy (so Focaryn's own site-blocking proxy never sees or breaks it),
 *  - sends the user agent "Focaryn", no cookies, no account, nothing about the installed apps,
 *  - has a hard time limit and a size limit.
 */
object Http {
    const val UA = "Focaryn"
    private const val MAX_BYTES = 1_500_000

    /** Returns the body as text, or null on any failure (including a non-200 answer). */
    fun get(url: String, timeoutMs: Int = 6000, headers: Map<String, String> = emptyMap()): String? {
        var c: HttpURLConnection? = null
        return try {
            c = URL(url).openConnection(Proxy.NO_PROXY) as HttpURLConnection
            c.requestMethod = "GET"
            c.connectTimeout = timeoutMs
            c.readTimeout = timeoutMs
            c.instanceFollowRedirects = true
            c.useCaches = false
            c.setRequestProperty("User-Agent", UA)
            c.setRequestProperty("Accept", "application/json, text/plain, */*")
            for ((k, v) in headers) c.setRequestProperty(k, v)
            if (c.responseCode != 200) return null
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            c.inputStream.use { ins ->
                while (true) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > MAX_BYTES) return null
                }
            }
            out.toString("UTF-8")
        } catch (_: Throwable) {
            null
        } finally {
            try {
                c?.disconnect()
            } catch (_: Throwable) {
            }
        }
    }

    /** Raw bytes (used for logos). */
    fun getBytes(url: String, timeoutMs: Int = 6000): ByteArray? {
        var c: HttpURLConnection? = null
        return try {
            c = URL(url).openConnection(Proxy.NO_PROXY) as HttpURLConnection
            c.connectTimeout = timeoutMs
            c.readTimeout = timeoutMs
            c.instanceFollowRedirects = true
            c.useCaches = false
            c.setRequestProperty("User-Agent", UA)
            if (c.responseCode != 200) return null
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            c.inputStream.use { ins ->
                while (true) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > MAX_BYTES) return null
                }
            }
            out.toByteArray()
        } catch (_: Throwable) {
            null
        } finally {
            try {
                c?.disconnect()
            } catch (_: Throwable) {
            }
        }
    }

    /**
     * Only the beginning of a page, at most [max] bytes. For pages that are long but name what we
     * need at the top.
     */
    fun getStart(url: String, max: Int = 900_000, timeoutMs: Int = 6000): String? {
        var c: HttpURLConnection? = null
        return try {
            c = URL(url).openConnection(Proxy.NO_PROXY) as HttpURLConnection
            c.connectTimeout = timeoutMs
            c.readTimeout = timeoutMs
            c.instanceFollowRedirects = true
            c.useCaches = false
            c.setRequestProperty("User-Agent", UA)
            if (c.responseCode != 200) return null
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            c.inputStream.use { ins ->
                while (out.size() < max) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                }
            }
            out.toString("UTF-8")
        } catch (_: Throwable) {
            null
        } finally {
            try {
                c?.disconnect()
            } catch (_: Throwable) {
            }
        }
    }

    /** Percent-encode one query value. */
    fun enc(s: String): String = java.net.URLEncoder.encode(s, "UTF-8")
}
