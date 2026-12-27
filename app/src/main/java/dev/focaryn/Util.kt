package dev.focaryn

import android.util.Log

/** Run a block and swallow any failure: one broken policy call must never stop the others. */
inline fun guard(block: () -> Unit) {
    try {
        block()
    } catch (t: Throwable) {
        Log.w("Focaryn", t)
    }
}
