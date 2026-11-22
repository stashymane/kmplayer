package dev.stashy.kmplayer.samples.app.ui.icons.filled

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import dev.stashy.kmplayer.samples.app.ui.icons.Icons

val Icons.Filled.VolumeDown24Dp: ImageVector
    get() {
        if (_VolumeDown24Dp != null) {
            return _VolumeDown24Dp!!
        }
        _VolumeDown24Dp = ImageVector.Builder(
            name = "Filled.VolumeDown24Dp",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color(0xFFE3E3E3))) {
                moveTo(5f, 15f)
                lineTo(5f, 9f)
                lineTo(9f, 9f)
                lineToRelative(5f, -5f)
                lineTo(14f, 20f)
                lineTo(9f, 15f)
                lineTo(5f, 15f)
                close()
                moveTo(16f, 16f)
                lineTo(16f, 7.95f)
                quadToRelative(1.13f, 0.53f, 1.81f, 1.63f)
                reflectiveQuadTo(18.5f, 12f)
                reflectiveQuadToRelative(-0.69f, 2.4f)
                quadTo(17.13f, 15.48f, 16f, 16f)
                close()
            }
        }.build()

        return _VolumeDown24Dp!!
    }

@Suppress("ObjectPropertyName")
private var _VolumeDown24Dp: ImageVector? = null
