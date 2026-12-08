package com.flowchat.app.presentation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flowchat.app.R
import com.flowchat.app.ui.theme.AppAppearance
import com.flowchat.app.ui.theme.PaperWordmark
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

@Composable
internal fun BloomSplashContent(
    elapsedMillis: Float,
    appAppearance: AppAppearance,
    modifier: Modifier = Modifier
) = BloomSplashContent({ elapsedMillis }, appAppearance, modifier)

@Composable
internal fun BloomSplashContent(
    elapsedMillis: () -> Float,
    appAppearance: AppAppearance,
    modifier: Modifier = Modifier
) {
    val dark = when (appAppearance) {
        AppAppearance.System -> isSystemInDarkTheme()
        AppAppearance.Dark -> true
        AppAppearance.Light -> false
    }
    val colors = if (dark) DarkBloomColors else LightBloomColors
    val title = stringResource(R.string.app_name)

    BoxWithConstraints(
        modifier.fillMaxSize()
            .graphicsLayer { alpha = BloomSplashMotion.alpha(elapsedMillis()) }
            .background(MaterialTheme.colorScheme.background)
            .testTag("bloom_splash")
            .semantics { paneTitle = title }
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        val compact = maxHeight < 400.dp
        val fontScale = LocalDensity.current.fontScale
        val wordmarkSize = min(
            if (compact) 32f else 48f,
            (maxWidth.value - 56f).coerceAtLeast(0f) / (3.4f * fontScale)
        ).sp

        val handoff = 1f - BloomSplashMotion.alpha(elapsedMillis())
        val groupScale = 1f - 0.10f * handoff

        Column(
            Modifier.fillMaxWidth().align(Alignment.Center)
                .offset(y = if (compact) 0.dp else -maxHeight * .07f)
                .graphicsLayer {
                    scaleX = groupScale
                    scaleY = groupScale
                }
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            BloomFlower(
                elapsedMillis = elapsedMillis,
                colors = colors,
                isImprint = false,
                modifier = Modifier.size(if (compact) 52.dp else 96.dp)
            )
            Spacer(Modifier.height(if (compact) 10.dp else 20.dp))
            Text(
                text = title,
                style = PaperWordmark.copy(
                    fontSize = wordmarkSize,
                    lineHeight = wordmarkSize * 1.25f,
                    letterSpacing = (-1).sp
                ),
                color = colors.wordmark,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.fillMaxWidth().testTag("bloom_wordmark").graphicsLayer {
                    val progress = BloomSplashMotion.wordmark(elapsedMillis())
                    val wordmarkScale = 0.97f + 0.03f * progress
                    alpha = progress
                    translationY = 6.dp.toPx() * (1f - progress)
                    scaleX = wordmarkScale
                    scaleY = wordmarkScale
                }
            )
        }
    }
}

/**
 * Settled "温润印记" bloom left on ready empty conversations so the opening
 * animation lands directly on the blank chat paper without disappearing abruptly.
 */
@Composable
internal fun BloomEmptyChatImprint(
    appAppearance: AppAppearance,
    modifier: Modifier = Modifier
) {
    val dark = when (appAppearance) {
        AppAppearance.System -> isSystemInDarkTheme()
        AppAppearance.Dark -> true
        AppAppearance.Light -> false
    }
    val colors = if (dark) DarkBloomColors else LightBloomColors
    val title = stringResource(R.string.app_name)
    val readyMillis = remember { BloomSplashBrandReadyMillis.toFloat() }
    val elapsedProvider = remember { { readyMillis } }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .testTag("chat_bloom_imprint")
    ) {
        val compact = maxHeight < 400.dp
        val fontScale = LocalDensity.current.fontScale
        val wordmarkSize = min(
            if (compact) 32f else 48f,
            (maxWidth.value - 56f).coerceAtLeast(0f) / (3.4f * fontScale)
        ).sp

        Column(
            Modifier.fillMaxWidth().align(Alignment.Center)
                .offset(y = if (compact) 0.dp else -maxHeight * .07f)
                .graphicsLayer {
                    scaleX = 0.90f
                    scaleY = 0.90f
                }
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            BloomFlower(
                elapsedMillis = elapsedProvider,
                colors = colors,
                isImprint = true,
                modifier = Modifier
                    .size(if (compact) 52.dp else 96.dp)
                    .graphicsLayer { alpha = 0.78f },
                testTag = "chat_bloom_imprint_flower"
            )
            Spacer(Modifier.height(if (compact) 10.dp else 20.dp))
            Text(
                text = title,
                style = PaperWordmark.copy(
                    fontSize = wordmarkSize,
                    lineHeight = wordmarkSize * 1.25f,
                    letterSpacing = (-1).sp
                ),
                color = colors.wordmark,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = 0.84f }
            )
        }
    }
}

@Composable
private fun BloomFlower(
    elapsedMillis: () -> Float,
    colors: BloomColors,
    isImprint: Boolean,
    modifier: Modifier,
    testTag: String = "bloom_flower"
) {
    // Same outline as docs/assets/floryx-title-v2.svg, folded in top-down 3D arc length.
    val petalPaths = remember { Array(BloomSplashPetalCount) { Path() } }
    val petalClosed = remember { FloatArray(BloomSplashPetalCount) }
    val petalProgress = remember { FloatArray(BloomSplashPetalCount) }
    val projX = remember { FloatArray(8) }
    val projY = remember { FloatArray(8) }
    val creaseStroke = remember { Stroke(width = 0.9f, join = StrokeJoin.Round) }

    Canvas(modifier.testTag(testTag).clearAndSetSemantics {}) {
        val millis = elapsedMillis()
        val enter = if (isImprint) 1f else BloomSplashMotion.enter(millis)
        val enterScale = if (isImprint) 1f else (0.90f + 0.10f * enter)
        val flowerAlpha = if (isImprint) 1f else (0.45f + 0.55f * enter)
        val wholeRot = if (isImprint) 0f else BloomSplashMotion.wholeRotationDegrees(millis)
        val breath = if (isImprint) 1f else BloomSplashMotion.breathScale(millis)
        val globalScale = enterScale * breath

        var closedSum = 0f
        for (i in 0 until BloomSplashPetalCount) {
            val isOuter = i % 2 == 0
            val u = if (isImprint) 1f else BloomSplashMotion.petal(millis, i)
            val closed = 1f - u
            petalProgress[i] = u
            petalClosed[i] = closed
            closedSum += closed

            val budTwist = (if (isOuter) 14f else 20f) * closed
            val psiRad = (BaseAngles[i] + budTwist + wholeRot) * DegToRad
            populateTopDown3DPetalPath(
                path = petalPaths[i],
                closed = closed,
                u = u,
                isOuter = isOuter,
                psiRad = psiRad,
                globalScale = globalScale,
                projX = projX,
                projY = projY
            )
        }
        val meanClosed = closedSum / BloomSplashPetalCount

        translate(center.x, center.y) {
            scale(size.minDimension / 248f, pivot = Offset.Zero) {
                if (!isImprint) {
                    for (i in OuterOrder) {
                        val closed = petalClosed[i]
                        if (closed > 0.002f) {
                            drawFeatheredShadowPath(
                                path = petalPaths[i],
                                color = colors.shadow,
                                shiftX = 2.0f * closed,
                                shiftY = 3.8f * closed,
                                alpha = colors.shadowOuterAlpha * closed * flowerAlpha
                            )
                        }
                    }
                }

                for (i in OuterOrder) {
                    val u = petalProgress[i]
                    val closed = petalClosed[i]
                    val path = petalPaths[i]
                    drawPath(path, lerp(colors.budPink, colors.openPink, u), alpha = flowerAlpha)
                    if (!isImprint && closed > 0.002f) {
                        drawPath(
                            path = path,
                            color = colors.crease,
                            alpha = colors.creaseMaxAlpha * closed * flowerAlpha,
                            style = creaseStroke
                        )
                    }
                }

                if (!isImprint) {
                    for (i in InnerOrder) {
                        val closed = petalClosed[i]
                        if (closed > 0.002f) {
                            drawFeatheredShadowPath(
                                path = petalPaths[i],
                                color = colors.shadow,
                                shiftX = 2.4f * closed,
                                shiftY = 4.4f * closed,
                                alpha = colors.shadowInnerAlpha * closed * flowerAlpha
                            )
                        }
                    }
                }

                for (i in InnerOrder) {
                    val u = petalProgress[i]
                    val closed = petalClosed[i]
                    val path = petalPaths[i]
                    drawPath(path, lerp(colors.budApricot, colors.openApricot, u), alpha = flowerAlpha)
                    if (!isImprint && closed > 0.002f) {
                        drawPath(
                            path = path,
                            color = colors.crease,
                            alpha = colors.creaseMaxAlpha * closed * flowerAlpha,
                            style = creaseStroke
                        )
                    }
                }

                val seedScale = if (isImprint) {
                    1f
                } else {
                    (0.86f + 0.14f * BloomSplashMotion.seed(millis)) *
                        BloomSplashMotion.seedBreath(millis) * globalScale
                }

                if (!isImprint && meanClosed > 0.002f) {
                    drawFeatheredShadowCircle(
                        color = colors.shadow,
                        radius = 19f * seedScale,
                        shiftX = 1.5f * meanClosed,
                        shiftY = 3.0f * meanClosed,
                        alpha = colors.seedShadowAlpha * meanClosed * flowerAlpha
                    )
                }

                scale(seedScale, pivot = Offset.Zero) {
                    drawCircle(colors.center, radius = 19f, center = Offset.Zero, alpha = flowerAlpha)
                    val pollenAlpha = (if (isImprint) 0.75f else BloomSplashMotion.pollenAlpha(millis)) * flowerAlpha
                    drawCircle(colors.pollen, 2f, Offset(-6f, -5f), alpha = pollenAlpha)
                    drawCircle(colors.pollen, 2f, Offset(6f, -7f), alpha = pollenAlpha)
                    drawCircle(colors.pollen, 2f, Offset(2f, 5f), alpha = pollenAlpha)
                    drawCircle(colors.pollen, 1.5f, Offset(-7f, 7f), alpha = pollenAlpha)
                }
            }
        }
    }
}

private fun populateTopDown3DPetalPath(
    path: Path,
    closed: Float,
    u: Float,
    isOuter: Boolean,
    psiRad: Float,
    globalScale: Float,
    projX: FloatArray,
    projY: FloatArray
) {
    val theta0 = (if (isOuter) 42f else 52f) * DegToRad * closed
    val curlTotal = (if (isOuter) 34f else 30f) * DegToRad * closed
    val kappa = curlTotal / 104f
    val wShrink = if (isOuter) 0.30f else 0.36f
    val boost = 1f + 0.018f * sin(PI.toFloat() * u) * (1f - u * 0.35f)
    val cosP = cos(psiRad)
    val sinP = sin(psiRad)
    val zLayerLift = if (isOuter) 0f else 12f * closed

    for (k in 0 until 8) {
        val lx = OpenPetalX[k]
        val ly = OpenPetalY[k]
        val s = max(0f, -ly)
        val rAxis: Float
        val zAxis: Float
        if (abs(kappa) < 1e-4f) {
            rAxis = s * cos(theta0)
            zAxis = s * sin(theta0)
        } else {
            val radius = 1f / kappa
            val ang = theta0 + kappa * s
            rAxis = radius * (sin(ang) - sin(theta0))
            zAxis = radius * (cos(theta0) - cos(ang))
        }
        val xLocal = lx * (1f - wShrink * closed) * boost
        val rFinal = rAxis * boost
        val zFinal = zAxis + zLayerLift
        val wx = xLocal * cosP + rFinal * sinP
        val wy = xLocal * sinP - rFinal * cosP
        val persp = CamDist / (CamDist - zFinal * globalScale)
        projX[k] = wx * globalScale * persp
        projY[k] = wy * globalScale * persp
    }

    path.reset()
    path.moveTo(0f, 0f)
    path.cubicTo(projX[0], projY[0], projX[1], projY[1], projX[2], projY[2])
    path.cubicTo(projX[3], projY[3], projX[4], projY[4], projX[5], projY[5])
    path.cubicTo(projX[6], projY[6], projX[7], projY[7], 0f, 0f)
    path.close()
}

private fun DrawScope.drawFeatheredShadowPath(
    path: Path,
    color: Color,
    shiftX: Float,
    shiftY: Float,
    alpha: Float
) {
    translate(shiftX, shiftY) {
        for (pass in 0 until 3) {
            scale(ShadowScales[pass], pivot = Offset.Zero) {
                drawPath(path, color, alpha = alpha * ShadowWeights[pass])
            }
        }
    }
}

private fun DrawScope.drawFeatheredShadowCircle(
    color: Color,
    radius: Float,
    shiftX: Float,
    shiftY: Float,
    alpha: Float
) {
    val center = Offset(shiftX, shiftY)
    for (pass in 0 until 3) {
        drawCircle(color, radius = radius * ShadowScales[pass], center = center, alpha = alpha * ShadowWeights[pass])
    }
}

private val BaseAngles = floatArrayOf(-8f, 52f, 112f, 172f, 232f, 292f)
private val OpenPetalX = floatArrayOf(-30f, -48f, -31f, -21f, -3f, 9f, 34f, 27f)
private val OpenPetalY = floatArrayOf(-13f, -56f, -82f, -99f, -104f, -91f, -65f, -25f)
private val OuterOrder = intArrayOf(0, 2, 4)
private val InnerOrder = intArrayOf(1, 3, 5)
private val ShadowScales = floatArrayOf(1.00f, 1.035f, 1.07f)
private val ShadowWeights = floatArrayOf(0.45f, 0.33f, 0.22f)
private const val CamDist = 700f
private const val DegToRad = (PI / 180.0).toFloat()

private data class BloomColors(
    val openPink: Color,
    val openApricot: Color,
    val budPink: Color,
    val budApricot: Color,
    val center: Color,
    val pollen: Color,
    val crease: Color,
    val creaseMaxAlpha: Float,
    val shadow: Color,
    val shadowOuterAlpha: Float,
    val shadowInnerAlpha: Float,
    val seedShadowAlpha: Float,
    val wordmark: Color
)

private val LightBloomColors = BloomColors(
    openPink = Color(0xFFE8BCAC),
    openApricot = Color(0xFFF0D5BF),
    budPink = Color(0xFFDFB09F),
    budApricot = Color(0xFFECD0B9),
    center = Color(0xFFB97955),
    pollen = Color(0xFFF9F7F2),
    crease = Color(0xFFC99A85),
    creaseMaxAlpha = 0.22f,
    shadow = Color(0xFF9E6E54),
    shadowOuterAlpha = 0.11f,
    shadowInnerAlpha = 0.14f,
    seedShadowAlpha = 0.10f,
    wordmark = Color(0xFF345644)
)

private val DarkBloomColors = BloomColors(
    openPink = Color(0xFFC58F7C),
    openApricot = Color(0xFFD9B497),
    budPink = Color(0xFFBD8875),
    budApricot = Color(0xFFD4AF92),
    center = Color(0xFFBC8967),
    pollen = Color(0xFFF1DFC8),
    crease = Color(0xFF2B2520),
    creaseMaxAlpha = 0.30f,
    shadow = Color(0xFF0A0908),
    shadowOuterAlpha = 0.24f,
    shadowInnerAlpha = 0.30f,
    seedShadowAlpha = 0.22f,
    wordmark = Color(0xFFE5E9D9)
)
