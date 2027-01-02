package dev.focaryn.watch

/** What a view id says about a node in a browser window. */
enum class BarId {
    /** An address bar Focaryn knows by name. */
    KNOWN,

    /** A name that looks like an address bar, for browsers not in the list. */
    GUESS,

    /** The box the person is typing in. Never acted on. */
    EDITOR,
    NONE,
}

/** The decisions of Browser watch that do not need Android. */
object WatchRules {
    private val KNOWN = setOf(
        "url_bar", // Chrome, Edge, Brave, Vivaldi and most Chromium browsers
        "location_bar_edit_text", // Samsung Internet
        "url_field", // Opera
        "mozac_browser_toolbar_url_view", // Firefox family, older toolbar
        "ADDRESSBAR_URL_BOX", // Firefox family, newer toolbar
        "ADDRESSBAR_URL",
        "omnibarTextInput", // DuckDuckGo
        "bro_omnibar_address_title_text", // Yandex
        "addressbar_url",
        "url_bar_title",
        "display_url",
    )

    private val EDITORS = setOf("mozac_browser_toolbar_edit_url_view", "ADDRESSBAR_SEARCH_BOX")

    private val GUESS = Regex("(url|address|omni|location)_?(bar|box|field|view|text|edit|input|title)", RegexOption.IGNORE_CASE)

    /** Lists that also show addresses (history, suggestions, shortcuts) are not the bar. */
    private val NOT_A_BAR = Regex("suggest|history|bookmark|hint|list|item|row|tab_|shortcut|top_?site|recent|download|share", RegexOption.IGNORE_CASE)

    /** "com.android.chrome:id/url_bar" -> "url_bar". The newer Firefox toolbar uses bare names. */
    fun entry(viewId: String?): String {
        if (viewId == null) return ""
        val at = viewId.indexOf(":id/")
        return if (at >= 0) viewId.substring(at + 4) else viewId
    }

    fun idKind(viewId: String?): BarId {
        val e = entry(viewId)
        if (e.isEmpty()) return BarId.NONE
        if (e in EDITORS) return BarId.EDITOR
        if (e in KNOWN) return BarId.KNOWN
        return if (GUESS.containsMatchIn(e) && !NOT_A_BAR.containsMatchIn(e)) BarId.GUESS else BarId.NONE
    }

    /** True for the box that holds the web page. Nothing inside it is ever read. */
    fun isWebContent(className: CharSequence?): Boolean {
        val c = className?.toString() ?: return false
        return c.endsWith("WebView") || c.endsWith("GeckoView")
    }

    private val CHROME = setOf("com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary")

    /**
     * Browsers that already block the sites themselves are left to it: Chrome with the block list
     * written into it, and any browser whose coverage test passed while the system rules are set.
     */
    fun leftAlone(pkg: String, policyWritten: Collection<String>, covered: Collection<String>, proxyOn: Boolean): Boolean =
        (pkg in CHROME && pkg in policyWritten) || (proxyOn && pkg in covered)

    // ------------------------------------------- Android's list of switched-on accessibility services

    /** The list is "package/class:package/class". A class may be written short, as ".watch.Name". */
    private fun same(entry: String, pkg: String, cls: String): Boolean {
        val slash = entry.indexOf('/')
        if (slash < 0 || entry.substring(0, slash) != pkg) return false
        val c = entry.substring(slash + 1)
        val full = if (c.startsWith(".")) pkg + c else c
        return full == cls
    }

    private fun entries(list: String?): List<String> = (list ?: "").split(':').filter { it.isNotBlank() }

    fun hasService(list: String?, pkg: String, cls: String): Boolean = entries(list).any { same(it, pkg, cls) }

    /** The list with our service added; other apps' services stay as they were. */
    fun withService(list: String?, pkg: String, cls: String): String =
        (entries(list).filterNot { same(it, pkg, cls) } + "$pkg/$cls").joinToString(":")

    fun withoutService(list: String?, pkg: String, cls: String): String =
        entries(list).filterNot { same(it, pkg, cls) }.joinToString(":")
}

/** Android's list of switched-on services: "package/class" entries joined by colons. */
object ServiceList {
    fun all(list: String?): List<String> = (list ?: "").split(':').map { it.trim() }.filter { it.isNotEmpty() }

    fun without(list: String?, drop: Set<String>): String = all(list).filter { it !in drop }.joinToString(":")

    fun plus(list: String?, add: Set<String>): String = (all(list) + add).distinct().joinToString(":")
}

/** When the pause for a payment app ends. */
object PayRules {
    /** How long the payment app may be away from the screen before accessibility comes back. */
    const val AWAY_MS = 60_000L

    /** [front] is the last app brought to the front, or null when nothing changed since the pause. */
    fun inUse(front: String?, payApp: String, screenOn: Boolean): Boolean =
        screenOn && (front == null || front == payApp)

    fun isOver(awayMs: Long): Boolean = awayMs >= AWAY_MS
}
