package dev.stashy.kmplayer.samples.app.ui.icons.filled

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import dev.stashy.kmplayer.samples.app.ui.icons.Icons

val Icons.Filled.VolumeUp24Dp: ImageVector
    get() {
        if (_VolumeUp24Dp != null) {
            return _VolumeUp24Dp!!
        }
        _VolumeUp24Dp = ImageVector.Builder(
            name = "Filled.VolumeUp24Dp",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color(0xFFE3E3E3))) {
                moveTo(14f, 20.73f)
                lineTo(14f, 18.68f)
                quadToRelative(2.25f, -0.65f, 3.63f, -2.5f)
                reflectiveQuadTo(19f, 11.98f)
                reflectiveQuadToRelative(-1.38f, -4.2f)
                quadTo(16.25f, 5.93f, 14f, 5.27f)
                lineTo(14f, 3.22f)
                quadToRelative(3.1f, 0.7f, 5.05f, 3.14f)
                reflectiveQuadTo(21f, 11.98f)
                reflectiveQuadToRelative(-1.95f, 5.61f)
                reflectiveQuadTo(14f, 20.73f)
                close()
                moveTo(3f, 15f)
                lineTo(3f, 9f)
                lineTo(7f, 9f)
                lineToRelative(5f, -5f)
                lineTo(12f, 20f)
                lineTo(7f, 15f)
                lineTo(3f, 15f)
                close()
                moveTo(14f, 16f)
                lineTo(14f, 7.95f)
                quadTo(15.18f, 8.5f, 15.84f, 9.6f)
                reflectiveQuadTo(16.5f, 12f)
                quadToRelative(0f, 1.27f, -0.66f, 2.36f)
                reflectiveQuadTo(14f, 16f)
                close()
            }
        }.build()

        return _VolumeUp24Dp!!
    }

@Suppress("ObjectPropertyName")
private var _VolumeUp24Dp: ImageVector? = null
