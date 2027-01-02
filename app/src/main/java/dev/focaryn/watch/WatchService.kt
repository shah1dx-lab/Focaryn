package dev.focaryn.watch

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast
import dev.focaryn.Guardian
import dev.focaryn.data.Cat
import dev.focaryn.data.EventLog
import dev.focaryn.engine.BlockRedirect
import dev.focaryn.engine.Domains
import dev.focaryn.engine.Sites
import dev.focaryn.guard
import java.util.concurrent.Executors

/**
 * Browser watch. Android sends it events from web browsers only. It reads the address bar, and when
 * the address is one of the locked sites it moves that browser away: first to the redirect page,
 * then Back, then the Home screen. Other addresses are not stored or sent anywhere.
 */
class WatchService : AccessibilityService() {

    /** The address bar of one browser window, as far as it was found. */
    private class Bar(val node: AccessibilityNodeInfo?, val host: String?, val editing: Boolean)

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()

    private var browsers: Set<String> = emptySet()
    private var domains: List<String> = emptyList()
    private var leftAlone: Set<String> = emptySet()
    private var loadedAt = 0L
    private var queued = false
    private var busy = false
    private var busySince = 0L
    private var ticks = 0

    /** Browsers whose bar was found by its name; the position guess is not used for them. */
    private val knownBars = HashSet<String>()
    private val seenNow = HashSet<String>()
    private val cover by lazy { BlockCover(this) }
    private val lastEscape = HashMap<String, Long>()
    private val logged = HashMap<String, Long>()
    private var receiverOn = false

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            updateBrowsers()
        }
    }

    private val checkNow = Runnable {
        queued = false
        guard {
            refresh()
            scan()
        }
    }

    /** A slow look as well: a site can become blocked while its page is already on the screen. */
    private val ticker = object : Runnable {
        override fun run() {
            guard {
                ticks++
                if (ticks % 30 == 0) updateBrowsers()
                if (browserRoots().isNotEmpty()) {
                    refresh()
                    scan()
                }
            }
            main.postDelayed(this, TICK_MS)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        connected = true
        guard { Watch.setWanted(this, true) }
        updateBrowsers()
        guard {
            val f = IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addDataScheme("package")
            }
            if (!receiverOn) {
                registerReceiver(packageReceiver, f, Context.RECEIVER_EXPORTED)
                receiverOn = true
            }
        }
        main.removeCallbacks(ticker)
        main.post(ticker)
        enginePass("browser watch on", 0L)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg == BlockCover.SETTINGS) {
            guard { cover.check() }
            return
        }
        if (pkg == PayPause.GPAY) {
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                val app = applicationContext
                background { PayPause.start(app) }
            }
            return
        }
        if (pkg !in browsers) return
        queue()
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        stopped()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        stopped()
        guard { worker.shutdown() }
        super.onDestroy()
    }

    private fun stopped() {
        if (instance !== this) return
        instance = null
        connected = false
        main.removeCallbacksAndMessages(null)
        guard { cover.hide() }
        if (receiverOn) {
            guard { unregisterReceiver(packageReceiver) }
            receiverOn = false
        }
        // The browsers that relied on the watch are handled by the engine again.
        enginePass("browser watch off", 1500L)
    }

    private fun enginePass(why: String, waitMs: Long) {
        val app = applicationContext
        Thread {
            guard {
                Thread.sleep(waitMs)
                Guardian.tick(app, why)
            }
        }.start()
    }

    private fun background(block: () -> Unit) {
        guard { worker.execute { guard(block = { block() }) } }
    }

    /** Ask for events from the installed browsers and nothing else. */
    private fun updateBrowsers() {
        val app = applicationContext
        background {
            val found = Sites.browserPackages(app)
            main.post {
                browsers = found
                guard {
                    val info = serviceInfo
                    if (info != null) {
                        // Settings is only for Android's "blocked" box (BlockCover).
                        // Google Pay only when the person switched its pause on, to see it open.
                        val pay = if (PayPause.chosen(app)) setOf(PayPause.GPAY) else emptySet()
                        info.packageNames = (found + BlockCover.SETTINGS + pay).toTypedArray()
                        serviceInfo = info
                    }
                }
            }
        }
    }

    private fun queue() {
        if (queued) return
        queued = true
        main.postDelayed(checkNow, DEBOUNCE_MS)
    }

    private fun refresh() {
        val now = SystemClock.elapsedRealtime()
        if (loadedAt > 0L && now - loadedAt < CACHE_MS) return
        loadedAt = now
        val app = applicationContext
        background {
            val d = Sites.activeDomains(app)
            val left = if (d.isEmpty()) emptySet() else Sites.leftAlone(app)
            main.post {
                val changed = d != domains || left != leftAlone
                domains = d
                leftAlone = left
                if (changed) queue()
            }
        }
    }

    private fun blocked(host: String): Boolean = domains.any { Domains.covers(it, host) }

    // ---------------------------------------------------------------- reading

    private fun browserRoots(): List<AccessibilityNodeInfo> {
        val out = ArrayList<AccessibilityNodeInfo>()
        guard {
            for (w in windows) {
                if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
                val root = w.root ?: continue
                val pkg = root.packageName?.toString() ?: continue
                if (pkg in browsers) out.add(root)
            }
        }
        if (out.isEmpty()) {
            guard {
                val root = rootInActiveWindow
                val pkg = root?.packageName?.toString()
                if (root != null && pkg != null && pkg in browsers) out.add(root)
            }
        }
        return out
    }

    private fun rootOf(pkg: String): AccessibilityNodeInfo? =
        browserRoots().firstOrNull { it.packageName?.toString() == pkg }

    private fun barOf(pkg: String): Bar? = rootOf(pkg)?.let { look(pkg, it) }

    /** The text of a bar node, or of the few nodes inside it. */
    private fun hostIn(node: AccessibilityNodeInfo, depth: Int): String? {
        BarText.host(node.text)?.let { return it }
        BarText.host(node.contentDescription)?.let { return it }
        if (depth >= 3) return null
        for (i in 0 until minOf(node.childCount, 6)) {
            val child = node.getChild(i) ?: continue
            hostIn(child, depth + 1)?.let { return it }
        }
        return null
    }

    /**
     * Walks the browser's own controls. The box that holds the web page is skipped, so nothing on
     * the page is read and a page cannot pretend to be the address bar.
     */
    private fun look(pkg: String, root: AccessibilityNodeInfo): Bar {
        var known: AccessibilityNodeInfo? = null
        var knownHost: String? = null
        var guessed: AccessibilityNodeInfo? = null
        var guessedHost: String? = null
        var placed: AccessibilityNodeInfo? = null
        var placedHost: String? = null
        var editing = false

        val screen = resources.displayMetrics.heightPixels
        val box = Rect()
        val todo = ArrayList<AccessibilityNodeInfo>()
        todo.add(root)
        var at = 0
        while (at < todo.size && at < MAX_NODES) {
            val node = todo[at++]
            if (WatchRules.isWebContent(node.className)) continue
            val kind = WatchRules.idKind(node.viewIdResourceName)
            if (kind == BarId.KNOWN) knownBars.add(pkg)
            if (node.isVisibleToUser) {
                if (kind == BarId.EDITOR) {
                    editing = true
                } else if (kind == BarId.KNOWN || kind == BarId.GUESS) {
                    if (node.isFocused && node.isEditable) {
                        // Being typed in: suggestions would set it off too early.
                        editing = true
                    } else {
                        val host = hostIn(node, 0)
                        if (host != null && kind == BarId.KNOWN && knownHost == null) {
                            known = node
                            knownHost = host
                        } else if (host != null && kind == BarId.GUESS && guessedHost == null) {
                            guessed = node
                            guessedHost = host
                        }
                    }
                } else if (placedHost == null && node.childCount == 0 && !node.isFocused &&
                    (node.isClickable || node.isEditable)
                ) {
                    // A browser with unnamed controls: a lone address at the very top or bottom.
                    val host = BarText.host(node.text)
                    if (host != null) {
                        node.getBoundsInScreen(box)
                        if (box.centerY() < screen * 0.16 || box.centerY() > screen * 0.84) {
                            placed = node
                            placedHost = host
                        }
                    }
                }
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let { todo.add(it) }
        }
        return when {
            knownHost != null -> Bar(known, knownHost, editing)
            guessedHost != null -> Bar(guessed, guessedHost, editing)
            placedHost != null && pkg !in knownBars -> Bar(placed, placedHost, editing)
            else -> Bar(null, null, editing)
        }
    }

    private fun scan() {
        if (busy && SystemClock.elapsedRealtime() - busySince > BUSY_MAX_MS) busy = false
        if (busy || domains.isEmpty()) return
        for (root in browserRoots()) {
            val pkg = root.packageName?.toString() ?: continue
            if (pkg in leftAlone) continue
            val bar = look(pkg, root)
            val host = bar.host ?: continue
            if (seenNow.add(pkg)) Watch.markSeen(this, pkg)
            if (bar.editing || !blocked(host)) continue
            escape(pkg, host, bar.node)
            return
        }
    }

    // ---------------------------------------------------------------- acting

    private fun escape(pkg: String, host: String, bar: AccessibilityNodeInfo?) {
        val now = SystemClock.elapsedRealtime()
        if (now - (lastEscape[pkg] ?: -ESCAPE_GAP_MS) < ESCAPE_GAP_MS) return
        busy = true
        busySince = now
        lastEscape[pkg] = now
        note(pkg, host)
        // If the redirect page itself is locked, use an empty page.
        val target = if (blocked("www.oggy-oggy.com")) "about:blank" else BlockRedirect.URL
        var opened = false
        guard { opened = bar != null && bar.performAction(AccessibilityNodeInfo.ACTION_CLICK) }
        if (opened) main.postDelayed({ guard { typeAddress(pkg, target) } }, 500L) else goBack(pkg, 0)
    }

    private fun insideWebPage(node: AccessibilityNodeInfo): Boolean {
        var p: AccessibilityNodeInfo? = node
        var steps = 0
        while (p != null && steps < 40) {
            if (WatchRules.isWebContent(p.className)) return true
            p = p.parent
            steps++
        }
        return false
    }

    /** The bar was tapped: type the redirect address into it and press Enter. */
    private fun typeAddress(pkg: String, target: String) {
        val field = rootOf(pkg)?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (field == null || !field.isEditable || insideWebPage(field)) {
            goBack(pkg, 0)
            return
        }
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, target)
        if (!field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            goBack(pkg, 0)
            return
        }
        main.postDelayed({
            guard {
                field.refresh()
                field.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
            }
            main.postDelayed({ guard { verify(pkg) } }, 1200L)
        }, 250L)
    }

    private fun stillThere(bar: Bar?): Boolean {
        if (bar == null) return false
        val host = bar.host
        return bar.editing || (host != null && blocked(host))
    }

    private fun verify(pkg: String) {
        if (stillThere(barOf(pkg))) goBack(pkg, 0) else done()
    }

    /** Back up to two times (the first one may only close the typing box), then Home. */
    private fun goBack(pkg: String, before: Int) {
        if (rootOf(pkg) == null) {
            done()
            return
        }
        performGlobalAction(GLOBAL_ACTION_BACK)
        main.postDelayed({
            guard {
                if (!stillThere(barOf(pkg))) {
                    done()
                } else if (before < 1) {
                    goBack(pkg, before + 1)
                } else {
                    performGlobalAction(GLOBAL_ACTION_HOME)
                    done()
                }
            }
        }, 800L)
    }

    private fun done() {
        busy = false
    }

    private fun note(pkg: String, host: String) {
        val now = SystemClock.elapsedRealtime()
        val key = "$pkg|$host"
        if (now - (logged[key] ?: -LOG_GAP_MS) < LOG_GAP_MS) return
        logged[key] = now
        guard { Toast.makeText(this, "Focaryn blocked $host", Toast.LENGTH_SHORT).show() }
        val app = applicationContext
        background {
            val pm = app.packageManager
            val name = try {
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            } catch (_: Throwable) {
                pkg
            }
            EventLog.add(app, Cat.SITES, "Browser watch blocked $host in $name", Sites.matchItem(app, host)?.id)
        }
    }

    companion object {
        private const val DEBOUNCE_MS = 150L
        private const val CACHE_MS = 3000L
        private const val TICK_MS = 2000L
        private const val ESCAPE_GAP_MS = 1200L
        private const val LOG_GAP_MS = 60_000L
        private const val BUSY_MAX_MS = 9000L
        private const val MAX_NODES = 600

        /** True while Android has the service running. */
        @Volatile
        var connected = false
            private set

        @Volatile
        private var instance: WatchService? = null

        /** Reads the list of apps to listen to again. */
        fun reload() {
            guard { instance?.let { s -> s.main.post { s.updateBrowsers() } } }
        }

        /** Switches the service off from inside. */
        fun stop() {
            guard { instance?.disableSelf() }
        }
    }
}
