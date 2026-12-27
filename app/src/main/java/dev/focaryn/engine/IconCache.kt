package dev.focaryn.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.graphics.drawable.toBitmap
import java.io.File

/**
 * Keeps a small copy of an app's icon, so the list can still show the logo after the app has
 * been removed. Stored in the app's private folder; nothing leaves the phone.
 */
object IconCache {
    private fun dir(ctx: Context): File = File(ctx.filesDir, "icons").also { it.mkdirs() }

    private fun safe(pkg: String) = pkg.replace(Regex("[^A-Za-z0-9._-]"), "_")

    /** Save the launcher icon of an installed package. Returns the file name or "". */
    fun save(ctx: Context, pkg: String): String {
        return try {
            val f = File(dir(ctx), safe(pkg) + ".png")
            if (f.exists()) return f.name
            val d = ctx.packageManager.getApplicationIcon(pkg)
            val bmp = d.toBitmap(96, 96, Bitmap.Config.ARGB_8888)
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            f.name
        } catch (_: Throwable) {
            ""
        }
    }

    /** Load a saved icon, or null. */
    fun load(ctx: Context, name: String): Bitmap? {
        if (name.isEmpty()) return null
        return try {
            BitmapFactory.decodeFile(File(dir(ctx), name).path)
        } catch (_: Throwable) {
            null
        }
    }

    fun nameFor(pkg: String): String = safe(pkg) + ".png"

    /** Save a downloaded logo (any format Android can decode) as a small PNG. Returns the file name or "". */
    fun saveBytes(ctx: Context, name: String, bytes: ByteArray): String {
        return try {
            val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return ""
            val bmp = Bitmap.createScaledBitmap(raw, 96, 96, true)
            val f = File(dir(ctx), name)
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            f.name
        } catch (_: Throwable) {
            ""
        }
    }

    fun siteName(domain: String): String = "site_" + safe(domain) + ".png"
}
