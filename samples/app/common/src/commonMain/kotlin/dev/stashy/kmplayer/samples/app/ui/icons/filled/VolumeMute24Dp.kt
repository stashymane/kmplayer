package dev.stashy.kmplayer.samples.app.ui.icons.filled

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import dev.stashy.kmplayer.samples.app.ui.icons.Icons

val Icons.Filled.VolumeMute24Dp: ImageVector
    get() {
        if (_VolumeMute24Dp != null) {
            return _VolumeMute24Dp!!
        }
        _VolumeMute24Dp = ImageVector.Builder(
            name = "Filled.VolumeMute24Dp",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color(0xFFE3E3E3))) {
                moveTo(7f, 15f)
                verticalLineTo(9f)
                horizontalLineToRelative(4f)
                lineToRelative(5f, -5f)
                verticalLineTo(20f)
                lineToRelative(-5f, -5f)
                horizontalLineTo(7f)
                close()
            }
        }.build()

        return _VolumeMute24Dp!!
    }

@Suppress("ObjectPropertyName")
private var _VolumeMute24Dp: ImageVector? = null
