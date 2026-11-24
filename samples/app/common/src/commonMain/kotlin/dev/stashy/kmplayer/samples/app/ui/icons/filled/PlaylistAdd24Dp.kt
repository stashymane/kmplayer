package dev.stashy.kmplayer.samples.app.ui.icons.filled

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import dev.stashy.kmplayer.samples.app.ui.icons.Icons

val Icons.Filled.PlaylistAdd24Dp: ImageVector
    get() {
        if (_PlaylistAdd24Dp != null) {
            return _PlaylistAdd24Dp!!
        }
        _PlaylistAdd24Dp = ImageVector.Builder(
            name = "Filled.PlaylistAdd24Dp",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color(0xFFE3E3E3))) {
                // first line
                moveTo(3f, 5f)
                horizontalLineTo(15f)
                verticalLineTo(7f)
                horizontalLineTo(3f)
                close()
                // second line
                moveTo(3f, 10f)
                horizontalLineTo(15f)
                verticalLineTo(12f)
                horizontalLineTo(3f)
                close()
                // third line
                moveTo(3f, 15f)
                horizontalLineTo(10f)
                verticalLineTo(17f)
                horizontalLineTo(3f)
                close()
                // plus
                moveTo(18f, 8f)
                horizontalLineTo(20f)
                verticalLineTo(12f)
                horizontalLineTo(23f)
                verticalLineTo(14f)
                horizontalLineTo(20f)
                verticalLineTo(18f)
                horizontalLineTo(18f)
                verticalLineTo(14f)
                horizontalLineTo(15f)
                verticalLineTo(12f)
                horizontalLineTo(18f)
                close()
            }
        }.build()

        return _PlaylistAdd24Dp!!
    }

@Suppress("ObjectPropertyName")
private var _PlaylistAdd24Dp: ImageVector? = null
