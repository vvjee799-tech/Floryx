package com.flowchat.app.presentation.common

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** All moving parts fit inside the icon's fixed slot. The clock is read only during draw. */
internal fun ContentDrawScope.drawToolMotion(motion: ToolMotion, phase: Float, ink: Color) {
    val unit = size.minDimension / 24f
    val angle = phase * (2 * PI).toFloat()
    val wave = sin(angle)
    val lift = (1f - cos(angle)) * 0.5f
    when (motion) {
        ToolMotion.Scan -> {
            drawContent()
            val y = (5f + 14f * FastOutSlowInEasing.transform(phase)) * unit
            val strength = sin(phase * PI.toFloat()).coerceIn(0f, 1f)
            drawLine(ink, Offset(3f * unit, y), Offset(21f * unit, y), strokeWidth = 5f * unit,
                cap = StrokeCap.Round, alpha = strength * 0.16f)
            drawLine(ink, Offset(3f * unit, y), Offset(21f * unit, y), strokeWidth = 1.8f * unit,
                cap = StrokeCap.Round, alpha = strength)
        }
        ToolMotion.Tap, ToolMotion.DoubleTap -> {
            val double = motion == ToolMotion.DoubleTap
            // Anchor at the target center or at the fingertip of Material TouchApp.
            val tip = if (double) center else Offset(9f * unit, 8f * unit)
            val progress = when {
                !double -> phase / 0.53f
                phase < 0.26f -> phase / 0.26f
                else -> (phase - 0.26f) / 0.26f
            }
            val pulse = progress.coerceIn(0f, 1f)
            val press = sin((pulse * 2.8f).coerceAtMost(1f) * PI.toFloat())
            scale(1f - press * 0.14f, pivot = tip) { this@drawToolMotion.drawContent() }
            drawCircle(ink, (3f + 8f * pulse) * unit, tip, style = Stroke(1.25.dp.toPx()),
                alpha = (1f - pulse) * 0.85f)
        }
        ToolMotion.Type -> {
            drawContent()
            // Light a short sequence of keys, then rest before the next phrase.
            val beat = phase * 5f
            val key = beat.toInt()
            if (key < 4) {
                val x = when (key) { 0 -> 6f; 1 -> 12f; 2 -> 9f; else -> 18f }
                val y = if (key % 2 == 0) 9f else 12f
                drawCircle(ink, 2.35f * unit, Offset(x * unit, y * unit),
                    alpha = sin((beat - key) * PI.toFloat()).coerceIn(0f, 1f))
            }
        }
        ToolMotion.Cursor -> {
            drawContent()
            drawLine(ink, Offset(18f * unit, 11f * unit), Offset(18f * unit, 16f * unit),
                strokeWidth = 1.5f * unit, alpha = (wave * wave).coerceIn(0f, 1f))
        }
        ToolMotion.Search -> translate(2.3f * unit * wave, -1.6f * unit * sin(2f * angle)) {
            this@drawToolMotion.drawContent()
        }
        ToolMotion.Write -> translate(2f * unit * wave, -unit * sin(3f * angle)) {
            rotate(wave * 8f) { this@drawToolMotion.drawContent() }
        }
        ToolMotion.Scroll -> translate(top = -2.7f * unit * wave) { this@drawToolMotion.drawContent() }
        ToolMotion.Drag -> translate(left = 2.7f * unit * wave) { this@drawToolMotion.drawContent() }
        ToolMotion.Launch -> translate(2f * unit * lift, -2f * unit * lift) { this@drawToolMotion.drawContent() }
        ToolMotion.Return -> translate(left = -3f * unit * lift) { this@drawToolMotion.drawContent() }
        ToolMotion.Lift -> translate(top = -2.6f * unit * lift) { this@drawToolMotion.drawContent() }
        ToolMotion.Lower -> translate(top = 2.6f * unit * lift) { this@drawToolMotion.drawContent() }
        ToolMotion.Turn -> rotate(14f * wave) { this@drawToolMotion.drawContent() }
        ToolMotion.Flip -> rotate(360f * FastOutSlowInEasing.transform(phase)) { this@drawToolMotion.drawContent() }
        ToolMotion.Pulse -> scale(1f - 0.15f * lift) { this@drawToolMotion.drawContent() }
    }
}
