package dev.focaryn.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Small hand-drawn tab icons (black; the screens tint them). */
object FIcons {
    /** Four squares. */
    val Apps: ImageVector by lazy {
        ImageVector.Builder("Apps", 24.dp, 24.dp, 24f, 24f)
            .path(fill = SolidColor(Color.Black)) {
                moveTo(4f, 4f); horizontalLineTo(10.5f); verticalLineTo(10.5f); horizontalLineTo(4f); close()
                moveTo(13.5f, 4f); horizontalLineTo(20f); verticalLineTo(10.5f); horizontalLineTo(13.5f); close()
                moveTo(4f, 13.5f); horizontalLineTo(10.5f); verticalLineTo(20f); horizontalLineTo(4f); close()
                moveTo(13.5f, 13.5f); horizontalLineTo(20f); verticalLineTo(20f); horizontalLineTo(13.5f); close()
            }
            .build()
    }

    /** A globe: circle, equator and two meridian curves. */
    val Sites: ImageVector by lazy {
        ImageVector.Builder("Sites", 24.dp, 24.dp, 24f, 24f)
            .path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f) {
                moveTo(12f, 3f)
                arcTo(9f, 9f, 0f, true, true, 12f, 21f)
                arcTo(9f, 9f, 0f, true, true, 12f, 3f)
                close()
                moveTo(3f, 12f); horizontalLineTo(21f)
                moveTo(12f, 3f)
                arcTo(4.5f, 9f, 0f, false, true, 12f, 21f)
                moveTo(12f, 3f)
                arcTo(4.5f, 9f, 0f, false, false, 12f, 21f)
            }
            .build()
    }

    /** Three lines with dots. */
    val Log: ImageVector by lazy {
        ImageVector.Builder("Log", 24.dp, 24.dp, 24f, 24f)
            .path(fill = SolidColor(Color.Black)) {
                moveTo(4f, 5.5f); horizontalLineTo(6f); verticalLineTo(7.5f); horizontalLineTo(4f); close()
                moveTo(9f, 5.5f); horizontalLineTo(20f); verticalLineTo(7.5f); horizontalLineTo(9f); close()
                moveTo(4f, 11f); horizontalLineTo(6f); verticalLineTo(13f); horizontalLineTo(4f); close()
                moveTo(9f, 11f); horizontalLineTo(20f); verticalLineTo(13f); horizontalLineTo(9f); close()
                moveTo(4f, 16.5f); horizontalLineTo(6f); verticalLineTo(18.5f); horizontalLineTo(4f); close()
                moveTo(9f, 16.5f); horizontalLineTo(20f); verticalLineTo(18.5f); horizontalLineTo(9f); close()
            }
            .build()
    }

    /** A crescent moon. */
    val Moon: ImageVector by lazy {
        ImageVector.Builder("Moon", 24.dp, 24.dp, 24f, 24f)
            .path(fill = SolidColor(Color.Black)) {
                moveTo(14f, 3.5f)
                arcTo(9f, 9f, 0f, true, false, 20.5f, 15f)
                arcTo(7f, 7f, 0f, false, true, 14f, 3.5f)
                close()
            }
            .build()
    }
}
