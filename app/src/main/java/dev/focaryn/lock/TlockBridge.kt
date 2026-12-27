package dev.focaryn.lock

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import dev.focaryn.net.Drand
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The bridge to the tlock JavaScript bundle. The bundle
 * (assets/tlock.js, built in CI) runs in a hidden WebView with network loads blocked; Kotlin hands
 * it the pinned chain info and, for decrypting, the beacon it fetched itself. All calls block, so
 * call them off the main thread. The WebView is dropped again a minute after the last call.
 */
object TlockBridge {
    private const val PAGE = "file:///android_asset/tlock.html"
    private const val IDLE_MS = 60_000L

    private val main = Handler(Looper.getMainLooper())
    private val pending = ConcurrentHashMap<String, CompletableFuture<Result<String>>>()

    @Volatile private var view: WebView? = null
    @Volatile private var ready: CountDownLatch? = null

    /** null = not tried yet, true = the self-test passed, false = it failed (see [reason]). */
    @Volatile private var selfTestOk: Boolean? = null

    @Volatile var reason: String = ""
        private set

    private val dropper = Runnable {
        view?.let {
            try {
                it.destroy()
            } catch (_: Throwable) {
            }
        }
        view = null
        ready = null
    }

    private class Bridge {
        @JavascriptInterface
        fun ready() {
            this@TlockBridge.ready?.countDown()
        }

        @JavascriptInterface
        fun done(id: String, ok: Boolean, text: String) {
            val f = pending.remove(id) ?: return
            f.complete(if (ok) Result.success(text) else Result.failure(RuntimeException(text)))
        }
    }

    fun bundlePresent(ctx: Context): Boolean = try {
        ctx.assets.open("tlock.js").use { true }
    } catch (_: Throwable) {
        false
    }

    /** The self-test result so far (null while unknown). Does not start anything. */
    fun cachedAvailable(): Boolean? = selfTestOk

    /**
     * True when the bundle is present and its self-test passes. The first call runs the test (a
     * second or two); the answer is kept until the app process ends.
     */
    @Synchronized
    fun available(ctx: Context): Boolean {
        selfTestOk?.let { return it }
        if (!Drand.pinnedConsistent()) {
            reason = "The pinned drand values do not match the chain hash."
            selfTestOk = false
            return false
        }
        if (!bundlePresent(ctx)) {
            reason = "The tlock bundle was not built into this app."
            selfTestOk = false
            return false
        }
        val r = call(ctx, "selfTest", listOf(Drand.pinnedInfoJson()), 40)
        val ok = r.isSuccess && r.getOrNull() == "ok"
        reason = if (ok) "" else "The tlock self-test failed: " + (r.exceptionOrNull()?.message ?: "no answer")
        selfTestOk = ok
        return ok
    }

    /** Forget the last answer and run the self-test again (Health screen button). */
    fun retest(ctx: Context): Boolean {
        selfTestOk = null
        return available(ctx)
    }

    /** Time-lock [plaintext] to [round]. Returns the armored age text. */
    fun encrypt(ctx: Context, round: Long, plaintext: String): Result<String> =
        call(ctx, "encrypt", listOf(Drand.pinnedInfoJson(), round, plaintext), 60)

    /** Open [armored] with the beacon of its round. Returns the plaintext. */
    fun decrypt(ctx: Context, armored: String, beaconJson: String): Result<String> =
        call(ctx, "decrypt", listOf(Drand.pinnedInfoJson(), armored, beaconJson), 60)

    private fun lit(v: Any): String = if (v is String) JSONObject.quote(v) else v.toString()

    private fun ensureView(ctx: Context): Boolean {
        val have = ready
        if (view != null && have != null) return have.await(20, TimeUnit.SECONDS)
        val latch = CountDownLatch(1)
        ready = latch
        val created = CountDownLatch(1)
        var failed = false
        main.post {
            try {
                val wv = WebView(ctx.applicationContext)
                wv.settings.javaScriptEnabled = true
                wv.settings.blockNetworkLoads = true
                wv.settings.allowContentAccess = false
                wv.webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(v: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                        val scheme = request?.url?.scheme
                        if (scheme == "file") return null
                        return WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                    }
                }
                wv.addJavascriptInterface(Bridge(), "FocarynBridge")
                view = wv
                wv.loadUrl(PAGE)
            } catch (_: Throwable) {
                failed = true
            }
            created.countDown()
        }
        created.await(10, TimeUnit.SECONDS)
        if (failed || view == null) {
            reason = "No WebView is available on this phone."
            ready = null
            return false
        }
        return latch.await(20, TimeUnit.SECONDS)
    }

    private fun call(ctx: Context, fn: String, args: List<Any>, timeoutS: Long): Result<String> {
        // Cancel a pending "drop the WebView" before looking at the view, so it cannot fire in between.
        main.removeCallbacks(dropper)
        if (!ensureView(ctx)) {
            main.post(dropper)
            return Result.failure(RuntimeException(reason.ifEmpty { "The tlock bundle did not start." }))
        }
        val id = UUID.randomUUID().toString()
        val f = CompletableFuture<Result<String>>()
        pending[id] = f
        val js = "FocarynTlock.$fn(" + (listOf<Any>(id) + args).joinToString(",") { lit(it) } + ")"
        main.removeCallbacks(dropper)
        main.post {
            try {
                view?.evaluateJavascript(js, null)
            } catch (t: Throwable) {
                pending.remove(id)?.complete(Result.failure(t))
            }
        }
        val out = try {
            f.get(timeoutS, TimeUnit.SECONDS)
        } catch (t: Throwable) {
            pending.remove(id)
            Result.failure(RuntimeException("timed out"))
        }
        main.postDelayed(dropper, IDLE_MS)
        return out
    }
}
