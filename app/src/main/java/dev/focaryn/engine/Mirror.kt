package dev.focaryn.engine

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.RestrictionsManager
import android.os.Bundle
import dev.focaryn.Policy
import dev.focaryn.data.Cat
import dev.focaryn.data.Db
import dev.focaryn.data.EventLog
import dev.focaryn.data.Item
import dev.focaryn.data.ItemKind
import dev.focaryn.data.ItemStatus
import dev.focaryn.data.Items
import dev.focaryn.guard
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/**
 * State copy that may survive `pm clear`.
 * The items are also written as application restrictions that the Device Owner sets for the
 * app's own package; the system keeps those outside the app's data folder. Whether a shell
 * `pm clear` really leaves them alone depends on the phone. Best effort: nothing depends on it working.
 */
object Mirror {
    private const val CHUNK = 100_000
    private const val MAX_TOTAL = 800_000
    private const val K_VERSION = "focaryn_v"
    private const val K_COUNT = "focaryn_n"
    private const val K_PREFIX = "focaryn_c"

    private fun prefs(ctx: Context) =
        Db.deviceContext(ctx).getSharedPreferences("focaryn_engine", Context.MODE_PRIVATE)

    fun snapshotJson(items: List<Item>): String {
        val arr = JSONArray()
        for (i in items) {
            val o = JSONObject()
            o.put("id", i.id)
            o.put("kind", i.kind.name)
            o.put("title", i.title)
            o.put("status", i.status.name)
            o.put("json", i.json)
            o.put("created", i.created)
            arr.put(o)
        }
        return JSONObject().put("v", 1).put("items", arr).toString()
    }

    fun parse(json: String): List<Item> {
        val out = ArrayList<Item>()
        try {
            val arr = JSONObject(json).getJSONArray("items")
            for (n in 0 until arr.length()) {
                val o = arr.getJSONObject(n)
                val kind = ItemKind.values().firstOrNull { it.name == o.optString("kind") } ?: continue
                val status = ItemStatus.values().firstOrNull { it.name == o.optString("status") } ?: continue
                out.add(Item(o.getString("id"), kind, o.optString("title", ""), status, o.optString("json", "{}"), o.optLong("created", 0L)))
            }
        } catch (_: Throwable) {
        }
        return out
    }

    private fun sha(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    /** Write the copy when something changed. Device owner only. */
    @Synchronized
    fun write(ctx: Context) {
        if (!Policy.isOwner(ctx)) return
        val json = snapshotJson(Items.list(ctx))
        if (json.length > MAX_TOTAL) return
        val h = sha(json)
        if (prefs(ctx).getString("mirror_hash", "") == h) return
        val b = Bundle()
        val chunks = json.chunked(CHUNK)
        b.putString(K_VERSION, "1")
        b.putString(K_COUNT, chunks.size.toString())
        for ((n, c) in chunks.withIndex()) b.putString(K_PREFIX + n, c)
        try {
            Policy.dpm(ctx).setApplicationRestrictions(Policy.admin(ctx), ctx.packageName, b)
            prefs(ctx).edit().putString("mirror_hash", h).commit()
        } catch (_: Throwable) {
        }
    }

    /** Read the copy back, or null if there is none. */
    fun read(ctx: Context): List<Item>? {
        return try {
            val rm = ctx.getSystemService(Context.RESTRICTIONS_SERVICE) as RestrictionsManager
            val b = rm.applicationRestrictions
            val n = b.getString(K_COUNT)?.toIntOrNull() ?: return null
            if (n < 1 || n > 20) return null
            val sb = StringBuilder()
            for (i in 0 until n) sb.append(b.getString(K_PREFIX + i) ?: return null)
            parse(sb.toString())
        } catch (_: Throwable) {
            null
        }
    }

    /** If the database is empty but a copy exists, put the items back. Returns true if it did. */
    @Synchronized
    fun restoreIfNeeded(ctx: Context): Boolean {
        if (Items.count(ctx) > 0) return false
        val copy = read(ctx) ?: return false
        if (copy.isEmpty()) return false
        var n = 0
        for (i in copy) if (Items.insert(ctx, i)) n++
        if (n > 0) {
            EventLog.add(ctx, Cat.SYSTEM, "Restored $n item(s) after data loss")
            guard { prefs(ctx).edit().remove("mirror_hash").commit() }
        }
        return n > 0
    }
}
