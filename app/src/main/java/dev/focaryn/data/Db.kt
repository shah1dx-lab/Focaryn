package dev.focaryn.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * One small SQLite database in device-protected storage, so boot receivers can read it before the
 * first unlock. Tables:
 *   items(id, kind, title, status, json, created)
 *   events(id, ts_trusted, ts_wall, cat, text, item_id)
 *   browsers(pkg, version, covered, tested_at)
 * Settings live in SharedPreferences (see AppSettings), not here.
 */
class Db private constructor(ctx: Context) : SQLiteOpenHelper(ctx, NAME, null, VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE items(" +
                "id TEXT PRIMARY KEY NOT NULL, " +
                "kind TEXT NOT NULL, " +
                "title TEXT NOT NULL, " +
                "status TEXT NOT NULL, " +
                "json TEXT NOT NULL, " +
                "created INTEGER NOT NULL)"
        )
        db.execSQL(
            "CREATE TABLE events(" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "ts_trusted INTEGER, " +
                "ts_wall INTEGER NOT NULL, " +
                "cat TEXT NOT NULL, " +
                "text TEXT NOT NULL, " +
                "item_id TEXT)"
        )
        db.execSQL("CREATE INDEX events_wall ON events(ts_wall)")
        db.execSQL(
            "CREATE TABLE browsers(" +
                "pkg TEXT PRIMARY KEY NOT NULL, " +
                "version TEXT, " +
                "covered INTEGER NOT NULL DEFAULT 0, " +
                "tested_at INTEGER NOT NULL DEFAULT 0)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Version 1 is the first schema. Future versions add migrations here, never drop items.
    }

    companion object {
        const val NAME = "focaryn.db"
        const val VERSION = 1

        @Volatile
        private var instance: Db? = null

        fun get(ctx: Context): Db {
            val existing = instance
            if (existing != null) return existing
            return synchronized(this) {
                instance ?: Db(deviceContext(ctx)).also { instance = it }
            }
        }

        /** Device-protected storage context (readable at boot, before the first unlock). */
        fun deviceContext(ctx: Context): Context {
            val app = ctx.applicationContext ?: ctx
            return if (app.isDeviceProtectedStorage) app else app.createDeviceProtectedStorageContext()
        }
    }
}
