package com.animation.libelulart.ui.timeline

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object TimelineIcons {

    val Play: ImageVector by lazy {
        ImageVector.Builder(
            name = "TimelinePlay",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = SolidColor(Color.White),
                pathFillType = PathFillType.NonZero
            ) {
                moveTo(7f, 5f)
                lineTo(19f, 12f)
                lineTo(7f, 19f)
                close()
            }
        }.build()
    }

    val MusicNote: ImageVector by lazy {
        ImageVector.Builder(
            name = "TimelineMusicNote",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = SolidColor(Color.White),
                pathFillType = PathFillType.NonZero
            ) {
                moveTo(12f, 3f)
                lineTo(12f, 16f)
                curveTo(11.4f, 15.6f, 10.7f, 15.4f, 10f, 15.4f)
                curveTo(8.3f, 15.4f, 7f, 16.7f, 7f, 18.4f)
                curveTo(7f, 20f, 8.3f, 21f, 10f, 21f)
                curveTo(11.7f, 21f, 13f, 19.7f, 13f, 18f)
                lineTo(13f, 7f)
                lineTo(18f, 8.6f)
                lineTo(18f, 5.6f)
                close()
            }
        }.build()
    }

    val Pause: ImageVector by lazy {
        ImageVector.Builder(
            name = "TimelinePause",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.White), pathFillType = PathFillType.NonZero) {
                moveTo(7f, 5f)
                lineTo(10f, 5f)
                lineTo(10f, 19f)
                lineTo(7f, 19f)
                close()
            }
            path(fill = SolidColor(Color.White), pathFillType = PathFillType.NonZero) {
                moveTo(14f, 5f)
                lineTo(17f, 5f)
                lineTo(17f, 19f)
                lineTo(14f, 19f)
                close()
            }
        }.build()
    }

    val OnionSkin: ImageVector by lazy {
        ImageVector.Builder(
            name = "TimelineOnionSkin",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3f)
                curveTo(8f, 5.8f, 6f, 8.8f, 6f, 13f)
                curveTo(6f, 17.7f, 8.9f, 21f, 12f, 21f)
                curveTo(15.1f, 21f, 18f, 17.7f, 18f, 13f)
                curveTo(18f, 8.8f, 16f, 5.8f, 12f, 3f)
                close()
            }
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.5f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 4f)
                lineTo(12f, 20f)
                moveTo(9f, 7f)
                curveTo(10.2f, 10f, 10.2f, 14f, 9f, 17f)
                moveTo(15f, 7f)
                curveTo(13.8f, 10f, 13.8f, 14f, 15f, 17f)
            }
        }.build()
    }

    val Layers: ImageVector by lazy {
        ImageVector.Builder(
            name = "TimelineLayers",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 4f)
                lineTo(4f, 8.5f)
                lineTo(12f, 13f)
                lineTo(20f, 8.5f)
                close()
                moveTo(5.5f, 12f)
                lineTo(12f, 15.6f)
                lineTo(18.5f, 12f)
                moveTo(7f, 15.2f)
                lineTo(12f, 18f)
                lineTo(17f, 15.2f)
            }
        }.build()
    }

    val Info: ImageVector by lazy {
        ImageVector.Builder(
            name = "TimelineInfo",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 4f)
                curveTo(7.6f, 4f, 4f, 7.6f, 4f, 12f)
                curveTo(4f, 16.4f, 7.6f, 20f, 12f, 20f)
                curveTo(16.4f, 20f, 20f, 16.4f, 20f, 12f)
                curveTo(20f, 7.6f, 16.4f, 4f, 12f, 4f)
                close()
            }
            path(fill = SolidColor(Color.White), pathFillType = PathFillType.NonZero) {
                moveTo(11.2f, 10f)
                lineTo(12.8f, 10f)
                lineTo(12.8f, 16.2f)
                lineTo(11.2f, 16.2f)
                close()
            }
            path(fill = SolidColor(Color.White), pathFillType = PathFillType.NonZero) {
                moveTo(11.2f, 7f)
                lineTo(12.8f, 7f)
                lineTo(12.8f, 8.6f)
                lineTo(11.2f, 8.6f)
                close()
            }
        }.build()
    }

    val FrameActions: ImageVector by lazy {
        ImageVector.Builder(
            name = "TimelineFrameActions",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4.5f, 6f)
                lineTo(17f, 6f)
                lineTo(17f, 18f)
                lineTo(4.5f, 18f)
                close()
                moveTo(8f, 12f)
                lineTo(13.5f, 12f)
                moveTo(10.75f, 9.25f)
                lineTo(10.75f, 14.75f)
            }
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(18.4f, 9.2f)
                lineTo(20.5f, 9.2f)
                moveTo(19.45f, 8.1f)
                lineTo(19.45f, 10.3f)
            }
        }.build()
    }

    val DuplicateFrame: ImageVector by lazy {
        ImageVector.Builder(
            name = "TimelineDuplicateFrame",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(8f, 7f)
                lineTo(17f, 7f)
                lineTo(17f, 16f)
                lineTo(8f, 16f)
                close()
                moveTo(5f, 10f)
                lineTo(14f, 10f)
                lineTo(14f, 19f)
                lineTo(5f, 19f)
                close()
            }
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.5f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(18.6f, 8.2f)
                lineTo(20.8f, 8.2f)
                moveTo(19.7f, 7.1f)
                lineTo(19.7f, 9.3f)
            }
        }.build()
    }

    val DeleteFrame: ImageVector by lazy {
        ImageVector.Builder(
            name = "TimelineDeleteFrame",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5.5f, 7f)
                lineTo(16.5f, 7f)
                lineTo(16.5f, 17f)
                lineTo(5.5f, 17f)
                close()
            }
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(18.5f, 8.5f)
                lineTo(21f, 11f)
                moveTo(21f, 8.5f)
                lineTo(18.5f, 11f)
            }
        }.build()
    }

    val Fps: ImageVector by lazy {
        ImageVector.Builder(
            name = "TimelineFps",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.White), pathFillType = PathFillType.NonZero) {
                moveTo(5f, 14f)
                lineTo(7.4f, 14f)
                lineTo(7.4f, 18.5f)
                lineTo(5f, 18.5f)
                close()
                moveTo(10.8f, 10.2f)
                lineTo(13.2f, 10.2f)
                lineTo(13.2f, 18.5f)
                lineTo(10.8f, 18.5f)
                close()
                moveTo(16.6f, 6f)
                lineTo(19f, 6f)
                lineTo(19f, 18.5f)
                lineTo(16.6f, 18.5f)
                close()
            }
        }.build()
    }
}
