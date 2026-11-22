package dev.stashy.kmplayer.samples.app.ui.icons.filled

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import dev.stashy.kmplayer.samples.app.ui.icons.Icons

val Icons.Filled.VolumeOff24Dp: ImageVector
    get() {
        if (_VolumeOff24Dp != null) {
            return _VolumeOff24Dp!!
        }
        _VolumeOff24Dp = ImageVector.Builder(
            name = "Filled.VolumeOff24Dp",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color(0xFFE3E3E3))) {
                moveTo(19.8f, 22.6f)
                lineToRelative(-3.02f, -3.03f)
                quadToRelative(-0.63f, 0.4f, -1.33f, 0.69f)
                reflectiveQuadTo(14f, 20.73f)
                lineTo(14f, 18.68f)
                quadToRelative(0.35f, -0.13f, 0.69f, -0.25f)
                quadToRelative(0.34f, -0.13f, 0.64f, -0.3f)
                lineTo(12f, 14.8f)
                lineTo(12f, 20f)
                lineTo(7f, 15f)
                lineTo(3f, 15f)
                lineTo(3f, 9f)
                lineTo(6.2f, 9f)
                lineTo(1.4f, 4.2f)
                lineTo(2.8f, 2.8f)
                lineTo(21.2f, 21.2f)
                lineToRelative(-1.4f, 1.4f)
                close()
                moveTo(19.6f, 16.8f)
                lineToRelative(-1.45f, -1.45f)
                quadToRelative(0.42f, -0.78f, 0.64f, -1.63f)
                reflectiveQuadTo(19f, 11.98f)
                quadToRelative(0f, -2.35f, -1.38f, -4.2f)
                quadTo(16.25f, 5.93f, 14f, 5.27f)
                lineTo(14f, 3.22f)
                quadToRelative(3.1f, 0.7f, 5.05f, 3.14f)
                reflectiveQuadTo(21f, 11.98f)
                quadToRelative(0f, 1.32f, -0.36f, 2.55f)
                reflectiveQuadTo(19.6f, 16.8f)
                close()
                moveTo(16.25f, 13.45f)
                lineTo(14f, 11.2f)
                lineTo(14f, 7.95f)
                quadTo(15.18f, 8.5f, 15.84f, 9.6f)
                reflectiveQuadTo(16.5f, 12f)
                quadToRelative(0f, 0.38f, -0.06f, 0.74f)
                reflectiveQuadToRelative(-0.19f, 0.71f)
                close()
                moveTo(12f, 9.2f)
                lineTo(9.4f, 6.6f)
                lineTo(12f, 4f)
                lineTo(12f, 9.2f)
                close()
            }
        }.build()

        return _VolumeOff24Dp!!
    }

@Suppress("ObjectPropertyName")
private var _VolumeOff24Dp: ImageVector? = null
