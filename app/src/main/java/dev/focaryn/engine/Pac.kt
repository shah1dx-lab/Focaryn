package dev.focaryn.engine

/**
 * The PAC file. It sends only blocked hosts to the sink inside the
 * app; every other host is DIRECT, so normal traffic never passes through Focaryn. A blocked host
 * has no DIRECT fallback: if the app is down the request fails instead of going through.
 * Pure Kotlin, so it is unit tested.
 */
object Pac {
    /** The hidden host used by the browser coverage test. It never resolves anywhere. */
    const val TEST_HOST = "selftest.focaryn.invalid"

    /** At most this many domains go into the PAC file. */
    const val MAX_DOMAINS = 5000

    fun build(domains: List<String>, port: Int): String {
        val list = domains.take(MAX_DOMAINS)
        val sb = StringBuilder(64 + list.size * 24)
        sb.append("// Focaryn site rules. Generated. Do not edit.\n")
        sb.append("var P = \"PROXY 127.0.0.1:").append(port).append("\";\n")
        sb.append("var B = {")
        var first = true
        for (d in list) {
            if (!first) sb.append(',')
            first = false
            sb.append("\".").append(d).append("\":1")
        }
        sb.append("};\n")
        sb.append("function FindProxyForURL(url, host) {\n")
        sb.append("  var h = String(host).toLowerCase();\n")
        sb.append("  if (h.length > 0 && h.charAt(h.length - 1) == \".\") h = h.substring(0, h.length - 1);\n")
        sb.append("  while (true) {\n")
        sb.append("    if (B[\".\" + h] === 1) return P;\n")
        sb.append("    var i = h.indexOf(\".\");\n")
        sb.append("    if (i < 0) return \"DIRECT\";\n")
        sb.append("    h = h.substring(i + 1);\n")
        sb.append("  }\n")
        sb.append("}\n")
        return sb.toString()
    }

    /** A short stamp of the PAC text, used as the "?v=" part of its address. */
    fun version(text: String): String {
        var h = 1125899906842597L
        for (ch in text) h = 31L * h + ch.code
        return java.lang.Long.toHexString(h and 0xffffffffffL)
    }
}

/** The page a plain-http request to a blocked site gets. */
object BlockPage {
    fun esc(s: String): String {
        val sb = StringBuilder(s.length + 8)
        for (ch in s) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&#39;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    /** [title] and [lockLine] may be empty when the host is not found (for example a test host). */
    fun html(host: String, title: String, lockLine: String): String {
        val h = esc(host)
        val sb = StringBuilder()
        sb.append("<!doctype html><html><head><meta charset=\"utf-8\">")
        sb.append("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
        sb.append("<title>Blocked by Focaryn</title>")
        sb.append("<style>body{margin:0;background:#000;color:#e6e6e6;font-family:sans-serif;")
        sb.append("display:flex;min-height:100vh;align-items:center;justify-content:center}")
        sb.append("div{max-width:22em;padding:24px}h1{font-size:1.3em;margin:0 0 .6em}")
        sb.append("p{color:#9a9a9a;line-height:1.5;margin:.3em 0}b{color:#e6e6e6}</style></head><body><div>")
        sb.append("<h1>This site is locked</h1>")
        sb.append("<p><b>").append(h).append("</b> is blocked by Focaryn.</p>")
        if (title.isNotEmpty()) sb.append("<p>Item: ").append(esc(title)).append("</p>")
        if (lockLine.isNotEmpty()) sb.append("<p>").append(esc(lockLine)).append("</p>")
        sb.append("</div></body></html>")
        return sb.toString()
    }
}

/**
 * Where a blocked site sends the person. Only a plain-http request can be answered with a redirect:
 * https is encrypted end to end, so for it the browser can only show its own "cannot connect" page.
 * The address is one constant, so it is a one-line change.
 */
object BlockRedirect {
    const val URL = "https://www.oggy-oggy.com"

    /** The coverage test host keeps the normal page, so a test never opens the redirect target. */
    fun applies(route: SinkRoute): Boolean = route is SinkRoute.Http && route.host != Pac.TEST_HOST

    /** The whole reply: no body, no cookies, no mention of which site was asked for. */
    fun reply(): String =
        "HTTP/1.1 302 Found\r\n" +
            "Location: $URL\r\n" +
            "Content-Length: 0\r\n" +
            "Cache-Control: no-store\r\n" +
            "Connection: close\r\n\r\n"
}

/** What a request to the sink is asking for. */
sealed class SinkRoute {
    object PacFile : SinkRoute()
    object Ping : SinkRoute()

    /** An https request sent through the proxy ("CONNECT host:443"). */
    data class Connect(val host: String) : SinkRoute()

    /** A plain http request sent through the proxy ("GET http://host/path"). */
    data class Http(val host: String) : SinkRoute()
    data class Other(val host: String) : SinkRoute()
}

/** Reads the first line of a request and decides the route. Pure, so it is unit tested. */
object SinkProtocol {
    /** "CONNECT a.com:443 HTTP/1.1" -> method CONNECT, target a.com:443. Null if it is not a request line. */
    fun parseRequestLine(line: String): Pair<String, String>? {
        val parts = line.trim().split(' ').filter { it.isNotEmpty() }
        if (parts.size < 2) return null
        return parts[0].uppercase() to parts[1]
    }

    private fun hostOf(authority: String): String {
        var a = authority.substringAfterLast('@')
        if (a.startsWith("[")) return a.substringAfter('[').substringBefore(']').lowercase()
        a = a.substringBefore(':')
        return a.trim('.').lowercase()
    }

    fun route(method: String, target: String, hostHeader: String?): SinkRoute {
        if (method == "CONNECT") return SinkRoute.Connect(hostOf(target))
        val lower = target.lowercase()
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            val rest = target.substringAfter("://")
            val auth = rest.substringBefore('/').substringBefore('?').substringBefore('#')
            return SinkRoute.Http(hostOf(auth))
        }
        val path = target.substringBefore('?')
        if (path == "/focaryn.pac") return SinkRoute.PacFile
        if (path == "/ping") return SinkRoute.Ping
        return SinkRoute.Other(hostOf(hostHeader ?: ""))
    }
}
