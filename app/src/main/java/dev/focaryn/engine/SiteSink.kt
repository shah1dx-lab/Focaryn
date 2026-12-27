package dev.focaryn.engine

import android.content.Context
import android.os.SystemClock
import dev.focaryn.data.Cat
import dev.focaryn.data.Db
import dev.focaryn.data.EventLog
import dev.focaryn.lock.Fmt
import dev.focaryn.lock.ItemData
import dev.focaryn.lock.LockType
import dev.focaryn.lock.ScheduleRule
import dev.focaryn.net.Drand
import dev.focaryn.net.Http
import dev.focaryn.net.TrustedClock
import java.io.BufferedInputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * The local "sink": a tiny HTTP server on 127.0.0.1 only.
 * It serves the PAC file and /ping, and answers every request that the PAC sent here: a plain-http
 * request is redirected to [BlockRedirect.URL], an https request (CONNECT) gets a 403. Nothing leaves the phone.
 *
 * Four worker threads, a 5 second read limit, hits written to the Log once per host per minute.
 * [SiteSinkService] (Components.kt) keeps it alive as a foreground service.
 */
object SiteSink {
    const val FIRST_PORT = 38017
    private const val PORT_TRIES = 20
    private const val MAX_HEAD = 8192
    private const val PING_BODY = "focaryn-sink"

    private fun prefs(ctx: Context) =
        Db.deviceContext(ctx).getSharedPreferences("focaryn_sites", Context.MODE_PRIVATE)

    /** The port in use (or the first choice before the first start). */
    fun port(ctx: Context): Int = prefs(ctx).getInt("port", FIRST_PORT)

    @Volatile
    private var server: ServerSocket? = null

    @Volatile
    private var pool: ExecutorService? = null

    /** Host -> elapsedRealtime of the latest request. Used by the browser coverage test. */
    private val hits = ConcurrentHashMap<String, Long>()
    private val logged = ConcurrentHashMap<String, Long>()

    fun isListening(): Boolean = server?.isClosed == false

    fun lastHit(host: String): Long? = hits[host]

    fun clearHit(host: String) {
        hits.remove(host)
    }

    /** Opens the port. Returns true when it is listening. A moved port is saved and logged. */
    @Synchronized
    fun start(ctx: Context): Boolean {
        if (isListening()) return true
        val app = ctx.applicationContext
        val saved = port(app)
        val loop = InetAddress.getByName("127.0.0.1")
        var chosen = -1
        var ss: ServerSocket? = null
        for (p in (listOf(saved) + (FIRST_PORT until FIRST_PORT + PORT_TRIES)).distinct()) {
            try {
                val s = ServerSocket()
                s.reuseAddress = true
                s.bind(InetSocketAddress(loop, p), 50)
                ss = s
                chosen = p
                break
            } catch (_: Throwable) {
            }
        }
        if (ss == null) {
            EventLog.add(app, Cat.SITES, "The site blocker could not open a local port")
            return false
        }
        if (chosen != saved) {
            prefs(app).edit().putInt("port", chosen).commit()
            EventLog.add(app, Cat.SITES, "The site blocker moved to port $chosen")
        }
        val workers = Executors.newFixedThreadPool(4)
        server = ss
        pool = workers
        val listener = ss
        Thread({ acceptLoop(app, listener, workers) }, "focaryn-sink").apply {
            isDaemon = true
            start()
        }
        return true
    }

    @Synchronized
    fun stop() {
        try {
            server?.close()
        } catch (_: Throwable) {
        }
        server = null
        try {
            pool?.shutdownNow()
        } catch (_: Throwable) {
        }
        pool = null
    }

    /** True when something on 127.0.0.1:port answers /ping like the sink does. */
    fun ping(ctx: Context): Boolean =
        Http.get("http://127.0.0.1:${port(ctx)}/ping", 1500) == PING_BODY

    private fun acceptLoop(app: Context, ss: ServerSocket, workers: ExecutorService) {
        while (!ss.isClosed) {
            val s = try {
                ss.accept()
            } catch (_: Throwable) {
                break
            }
            try {
                workers.execute { handle(app, s) }
            } catch (_: Throwable) {
                closeQuietly(s)
            }
        }
        synchronized(this) {
            if (server === ss) server = null
        }
    }

    private fun closeQuietly(s: Socket) {
        try {
            s.close()
        } catch (_: Throwable) {
        }
    }

    /** Reads up to the blank line that ends the request head. Null on timeout or junk. */
    private fun readHead(ins: InputStream): String? {
        val buf = StringBuilder()
        val bin = BufferedInputStream(ins)
        var last4 = 0
        while (buf.length < MAX_HEAD) {
            val b = bin.read()
            if (b < 0) break
            buf.append(b.toChar())
            last4 = (last4 shl 8) or b
            if (last4 == 0x0d0a0d0a) return buf.toString()
        }
        return if (buf.isEmpty()) null else buf.toString()
    }

    private fun handle(app: Context, s: Socket) {
        try {
            s.soTimeout = 5000
            val head = readHead(s.getInputStream()) ?: return
            val lines = head.split("\r\n")
            val first = SinkProtocol.parseRequestLine(lines[0])
            if (first == null) {
                write(s, 400, "text/plain", "bad request")
                return
            }
            val hostHeader = lines.drop(1).firstOrNull { it.startsWith("host:", ignoreCase = true) }
                ?.substringAfter(':')?.trim()
            when (val r = SinkProtocol.route(first.first, first.second, hostHeader)) {
                SinkRoute.PacFile -> write(s, 200, "application/x-ns-proxy-autoconfig", Sites.pacText(app))
                SinkRoute.Ping -> write(s, 200, "text/plain", PING_BODY)
                is SinkRoute.Connect -> {
                    note(app, r.host)
                    write(s, 403, "text/plain", "")
                }
                is SinkRoute.Http -> {
                    note(app, r.host)
                    if (BlockRedirect.applies(r)) {
                        writeRaw(s, BlockRedirect.reply())
                    } else {
                        write(s, 403, "text/html; charset=utf-8", blockPage(app, r.host))
                    }
                }
                is SinkRoute.Other -> {
                    note(app, r.host)
                    write(s, 403, "text/html; charset=utf-8", blockPage(app, r.host))
                }
            }
        } catch (_: Throwable) {
        } finally {
            closeQuietly(s)
        }
    }

    private fun reason(code: Int) = when (code) {
        200 -> "OK"
        400 -> "Bad Request"
        else -> "Forbidden"
    }

    private fun writeRaw(s: Socket, text: String) {
        val out = s.getOutputStream()
        out.write(text.toByteArray(Charsets.US_ASCII))
        out.flush()
    }

    private fun write(s: Socket, code: Int, type: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val head = "HTTP/1.1 $code ${reason(code)}\r\n" +
            "Content-Type: $type\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Cache-Control: no-store\r\n" +
            "Connection: close\r\n\r\n"
        val out = s.getOutputStream()
        out.write(head.toByteArray(Charsets.US_ASCII))
        out.write(bytes)
        out.flush()
    }

    /** Remember the hit (the coverage test reads it) and log it once per host per minute. */
    private fun note(app: Context, host: String) {
        if (host.isEmpty()) return
        val now = SystemClock.elapsedRealtime()
        hits[host] = now
        if (host == Pac.TEST_HOST) return
        val prev = logged[host]
        if (prev != null && now - prev < 60_000L) return
        logged[host] = now
        val item = Sites.matchItem(app, host)
        EventLog.add(app, Cat.SITES, "Blocked " + host + (if (item != null) " (" + item.title + ")" else ""), item?.id)
    }

    private fun blockPage(app: Context, host: String): String {
        val item = Sites.matchItem(app, host)
        if (item == null) return BlockPage.html(host, "", "")
        val lock = ItemData.fromJson(item.json).lock
        val line = when {
            lock == null -> "Locked"
            lock.type == LockType.PERMANENT -> "Locked permanently"
            lock.type == LockType.SCHEDULE -> ScheduleRule.rowLine(lock.schedule, TrustedClock.nowMs(app, allowBackup = false))
            else -> "Locked until " + Fmt.dateTimeYear(Drand.timeOf(lock.round))
        }
        return BlockPage.html(host, item.title, line)
    }
}
