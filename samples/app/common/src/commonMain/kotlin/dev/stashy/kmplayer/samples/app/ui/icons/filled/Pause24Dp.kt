package dev.stashy.kmplayer.samples.app.ui.icons.filled

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import dev.stashy.kmplayer.samples.app.ui.icons.Icons

val Icons.Filled.Pause24Dp: ImageVector
    get() {
        if (_Pause24Dp != null) {
            return _Pause24Dp!!
        }
        _Pause24Dp = ImageVector.Builder(
            name = "Filled.Pause24Dp",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color(0xFFE3E3E3))) {
                moveTo(14f, 19f)
                verticalLineTo(5f)
                horizontalLineToRelative(4f)
                verticalLineTo(19f)
                horizontalLineTo(14f)
                close()
                moveTo(6f, 19f)
                verticalLineTo(5f)
                horizontalLineToRelative(4f)
                verticalLineTo(19f)
                horizontalLineTo(6f)
                close()
            }
        }.build()

        return _Pause24Dp!!
    }

@Suppress("ObjectPropertyName")
private var _Pause24Dp: ImageVector? = null
