package dev.focaryn.data

import android.content.ContentValues
import android.content.Context

enum class ItemKind { APP, SITE }

/** Draft: on the list, not locked yet. Locked: protections are on. Released: the lock ended. */
enum class ItemStatus { DRAFT, LOCKED, RELEASED }

/**
 * One row per app or site, each with its own lock. [json] holds the matchers and the lock details;
 * its structure is defined by lock/LockModel.kt, so this layer stays schema-neutral.
 */
data class Item(
    val id: String,
    val kind: ItemKind,
    val title: String,
    val status: ItemStatus,
    val json: String,
    val created: Long,
)

object Items {
    fun insert(ctx: Context, item: Item): Boolean = try {
        Db.get(ctx).writableDatabase.insertOrThrow("items", null, values(item))
        true
    } catch (_: Exception) {
        false
    }

    fun update(ctx: Context, item: Item): Boolean = try {
        Db.get(ctx).writableDatabase.update("items", values(item), "id = ?", arrayOf(item.id)) > 0
    } catch (_: Exception) {
        false
    }

    fun delete(ctx: Context, id: String): Boolean = try {
        Db.get(ctx).writableDatabase.delete("items", "id = ?", arrayOf(id)) > 0
    } catch (_: Exception) {
        false
    }

    fun get(ctx: Context, id: String): Item? = query(ctx, "id = ?", arrayOf(id)).firstOrNull()

    /** Newest first. */
    fun list(ctx: Context, kind: ItemKind? = null): List<Item> =
        if (kind == null) query(ctx, null, null) else query(ctx, "kind = ?", arrayOf(kind.name))

    fun anyLocked(ctx: Context): Boolean = try {
        Db.get(ctx).readableDatabase
            .rawQuery("SELECT 1 FROM items WHERE status = ? LIMIT 1", arrayOf(ItemStatus.LOCKED.name))
            .use { it.moveToFirst() }
    } catch (_: Exception) {
        false
    }

    fun count(ctx: Context): Int = try {
        Db.get(ctx).readableDatabase.rawQuery("SELECT COUNT(*) FROM items", null)
            .use { if (it.moveToFirst()) it.getInt(0) else 0 }
    } catch (_: Exception) {
        0
    }

    private fun values(item: Item) = ContentValues().apply {
        put("id", item.id)
        put("kind", item.kind.name)
        put("title", item.title)
        put("status", item.status.name)
        put("json", item.json)
        put("created", item.created)
    }

    private fun query(ctx: Context, where: String?, args: Array<String>?): List<Item> {
        val out = ArrayList<Item>()
        try {
            val sql = "SELECT id, kind, title, status, json, created FROM items" +
                (if (where != null) " WHERE $where" else "") + " ORDER BY created DESC"
            Db.get(ctx).readableDatabase.rawQuery(sql, args).use { c ->
                while (c.moveToNext()) {
                    val kind = ItemKind.values().firstOrNull { it.name == c.getString(1) } ?: continue
                    val status = ItemStatus.values().firstOrNull { it.name == c.getString(3) } ?: continue
                    out.add(Item(c.getString(0), kind, c.getString(2), status, c.getString(4), c.getLong(5)))
                }
            }
        } catch (_: Exception) {
        }
        return out
    }
}
