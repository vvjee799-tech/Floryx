package com.flowchat.app.presentation

import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

internal const val BloomSplashDurationMillis = 1500
internal const val BloomSplashBrandReadyMillis = 1100
internal const val BloomSplashPetalCount = 6

internal data class BloomSplashFrame(
    val seedProgress: Float,
    val petalProgress: List<Float>,
    val wordmarkProgress: Float,
    val splashAlpha: Float
)

// Shared timing functions keep the live draw path free of per-frame frame/list allocations.
internal object BloomSplashMotion {
    // Petals unfurl sequentially clockwise around the bud (0 -> 1 -> 2 -> 3 -> 4 -> 5).
    private val PetalStarts = floatArrayOf(220f, 305f, 390f, 475f, 560f, 645f)
    private const val PetalDurationMillis = 435f

    fun enter(elapsedMillis: Float) = silkEase(elapsedMillis, 0f, 240f)
    fun seed(elapsedMillis: Float) = silkEase(elapsedMillis, 0f, 320f)
    fun seedBreath(elapsedMillis: Float) =
        1f + 0.03f * sin(PI.toFloat() * smoothstep(elapsedMillis, 360f, 560f))

    fun pollenAlpha(elapsedMillis: Float) =
        0.45f + 0.30f * smoothstep(elapsedMillis, 320f, 560f)

    fun petal(elapsedMillis: Float, index: Int) =
        silkEase(elapsedMillis, PetalStarts[index], PetalDurationMillis)

    fun wordmark(elapsedMillis: Float) = enter(elapsedMillis)
    fun wholeRotationDegrees(elapsedMillis: Float) =
        -12f * (1f - silkEase(elapsedMillis, 180f, 900f))

    fun breathScale(elapsedMillis: Float) =
        1f + 0.014f * sin(((elapsedMillis - 700f) / 800f).coerceIn(0f, 1f) * PI.toFloat())

    fun alpha(elapsedMillis: Float) = 1f - smoothstep(elapsedMillis, 1220f, 280f)

    private fun smoothstep(elapsedMillis: Float, start: Float, duration: Float): Float {
        val x = ((elapsedMillis - start) / duration).coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    private fun silkEase(elapsedMillis: Float, start: Float, duration: Float): Float {
        // Smoothstep velocity at both ends with a gentle deceleration tail.
        val s = smoothstep(elapsedMillis, start, duration)
        return 1f - (1f - s).pow(2.2f)
    }
}

internal fun bloomSplashFrame(elapsedMillis: Float) = BloomSplashFrame(
    seedProgress = BloomSplashMotion.seed(elapsedMillis),
    petalProgress = List(BloomSplashPetalCount) { BloomSplashMotion.petal(elapsedMillis, it) },
    wordmarkProgress = BloomSplashMotion.wordmark(elapsedMillis),
    splashAlpha = BloomSplashMotion.alpha(elapsedMillis)
)
