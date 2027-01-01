package dev.focaryn.watch

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import dev.focaryn.engine.BlockLines
import dev.focaryn.guard

/**
 * Puts Focaryn's own box over Android's "blocked by work policy" box. It only looks for our line
 * or the words "IT admin" in a small Settings window, and stores nothing.
 */
class BlockCover(private val service: AccessibilityService) {
    private val main = Handler(Looper.getMainLooper())
    private var view: View? = null

    private fun windows() = service.getSystemService(WindowManager::class.java)

    fun check() {
        if (view != null) return
        val root = service.rootInActiveWindow ?: return
        if (root.packageName?.toString() != SETTINGS) return
        val box = Rect()
        root.getBoundsInScreen(box)
        // A dialog, not a whole Settings page.
        if (box.height() >= service.resources.displayMetrics.heightPixels * 0.8) return
        val found = (BlockLines.ALL + "IT admin").any { root.findAccessibilityNodeInfosByText(it).isNotEmpty() }
        if (found) show()
    }

    private fun show() {
        val column = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
            setPadding(64, 64, 64, 64)
        }
        column.addView(TextView(service).apply {
            text = BlockLines.today()
            setTextColor(Color.WHITE)
            textSize = 22f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 48)
        })
        column.addView(Button(service).apply {
            text = "Close"
            setOnClickListener {
                hide()
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            }
        })
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE,
        )
        guard {
            windows().addView(column, params)
            view = column
            // Never stays on screen by itself for long.
            main.postDelayed({ hide() }, 15_000L)
        }
    }

    fun hide() {
        val v = view ?: return
        view = null
        main.removeCallbacksAndMessages(null)
        guard { windows().removeView(v) }
    }

    companion object {
        const val SETTINGS = "com.android.settings"
    }
}
