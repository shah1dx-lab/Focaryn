package dev.focaryn.data

import android.content.ContentValues
import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/** Log filter groups (the chips on the Log tab). */
enum class Cat(val label: String) {
    APPS("Apps"),
    SITES("Sites"),
    LOCKS("Locks"),
    DEBUG("Debug"),
    SYSTEM("System"),
}

data class Event(
    val id: Long,
    val tsTrusted: Long?,
    val tsWall: Long,
    val cat: Cat,
    val text: String,
    val itemId: String?,
) {
    /** Trusted time when we had it, otherwise the phone clock. */
    val shownTime: Long get() = tsTrusted ?: tsWall
}

/** The event log. Never throws: logging must not be able to break the lock. */
object EventLog {
    const val MAX_ROWS = 5000
    const val MAX_DAYS = 180L

    /** The trusted clock (arrives with the engine) plugs in here. Returns epoch millis or null. */
    @Volatile
    var trustedNow: () -> Long? = { null }

    private val sinceLastPrune = AtomicInteger(0)

    fun add(ctx: Context, cat: Cat, text: String, itemId: String? = null) {
        try {
            val values = ContentValues().apply {
                val trusted = trustedNow()
                if (trusted != null) put("ts_trusted", trusted) else putNull("ts_trusted")
                put("ts_wall", System.currentTimeMillis())
                put("cat", cat.name)
                put("text", text)
                if (itemId != null) put("item_id", itemId) else putNull("item_id")
            }
            Db.get(ctx).writableDatabase.insert("events", null, values)
            if (sinceLastPrune.incrementAndGet() >= 50) {
                sinceLastPrune.set(0)
                prune(ctx)
            }
        } catch (_: Exception) {
            // Never let logging break anything.
        }
    }

    /** Newest first. */
    fun list(ctx: Context, cat: Cat? = null, limit: Int = 500): List<Event> {
        val out = ArrayList<Event>()
        try {
            val db = Db.get(ctx).readableDatabase
            val sql = StringBuilder("SELECT id, ts_trusted, ts_wall, cat, text, item_id FROM events")
            val args = ArrayList<String>()
            if (cat != null) {
                sql.append(" WHERE cat = ?")
                args.add(cat.name)
            }
            sql.append(" ORDER BY id DESC LIMIT ").append(limit)
            db.rawQuery(sql.toString(), args.toTypedArray()).use { c ->
                while (c.moveToNext()) {
                    val catName = c.getString(3)
                    val parsed = Cat.values().firstOrNull { it.name == catName } ?: Cat.SYSTEM
                    out.add(
                        Event(
                            id = c.getLong(0),
                            tsTrusted = if (c.isNull(1)) null else c.getLong(1),
                            tsWall = c.getLong(2),
                            cat = parsed,
                            text = c.getString(4),
                            itemId = if (c.isNull(5)) null else c.getString(5),
                        )
                    )
                }
            }
        } catch (_: Exception) {
        }
        return out
    }

    /** Clearing the log never touches items. */
    fun clear(ctx: Context) {
        try {
            Db.get(ctx).writableDatabase.delete("events", null, null)
        } catch (_: Exception) {
        }
    }

    /** Keep at most MAX_ROWS rows and MAX_DAYS days. */
    fun prune(ctx: Context) {
        try {
            val db = Db.get(ctx).writableDatabase
            val cutoff = System.currentTimeMillis() - MAX_DAYS * 24L * 3600L * 1000L
            db.delete("events", "ts_wall < ?", arrayOf(cutoff.toString()))
            db.execSQL(
                "DELETE FROM events WHERE id <= " +
                    "(SELECT id FROM events ORDER BY id DESC LIMIT 1 OFFSET " + MAX_ROWS + ")"
            )
        } catch (_: Exception) {
        }
    }

    fun format(e: Event): String = timeFormat().format(Date(e.shownTime)) + " [" + e.cat.label + "] " + e.text

    /** The whole log as plain text, oldest first, newest 1500 lines at most. */
    fun exportText(ctx: Context): String {
        val lines = list(ctx, null, 1500).asReversed()
        val sb = StringBuilder("Focaryn log\n")
        for (e in lines) sb.append(format(e)).append('\n')
        return sb.toString()
    }

    fun timeFormat(): SimpleDateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
}
