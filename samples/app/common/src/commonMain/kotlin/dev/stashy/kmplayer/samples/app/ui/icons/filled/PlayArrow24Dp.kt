package dev.stashy.kmplayer.samples.app.ui.icons.filled

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import dev.stashy.kmplayer.samples.app.ui.icons.Icons

val Icons.Filled.PlayArrow24Dp: ImageVector
    get() {
        if (_PlayArrow24Dp != null) {
            return _PlayArrow24Dp!!
        }
        _PlayArrow24Dp = ImageVector.Builder(
            name = "Filled.PlayArrow24Dp",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color(0xFFE3E3E3))) {
                moveTo(8f, 19f)
                verticalLineTo(5f)
                lineToRelative(11f, 7f)
                lineTo(8f, 19f)
                close()
            }
        }.build()

        return _PlayArrow24Dp!!
    }

@Suppress("ObjectPropertyName")
private var _PlayArrow24Dp: ImageVector? = null
