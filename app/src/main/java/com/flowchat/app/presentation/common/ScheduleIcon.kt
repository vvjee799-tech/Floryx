package com.flowchat.app.presentation.common

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

internal val ScheduleIcon by lazy {
    ImageVector.Builder("CalendarClock", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(9f, 21f)
            lineTo(5f, 21f)
            quadTo(3f, 21f, 3f, 19f)
            lineTo(3f, 6f)
            quadTo(3f, 4f, 5f, 4f)
            lineTo(18f, 4f)
            quadTo(20f, 4f, 20f, 6f)
            lineTo(20f, 9f)
            moveTo(7f, 2f)
            verticalLineTo(6f)
            moveTo(16f, 2f)
            verticalLineTo(6f)
            moveTo(3f, 9f)
            horizontalLineTo(20f)
            moveTo(22.5f, 17f)
            curveTo(22.5f, 20f, 20f, 22.5f, 17f, 22.5f)
            curveTo(14f, 22.5f, 11.5f, 20f, 11.5f, 17f)
            curveTo(11.5f, 14f, 14f, 11.5f, 17f, 11.5f)
            curveTo(20f, 11.5f, 22.5f, 14f, 22.5f, 17f)
            close()
            moveTo(17f, 14.2f)
            verticalLineTo(17f)
            lineTo(19f, 18.4f)
        }
    }.build()
}
