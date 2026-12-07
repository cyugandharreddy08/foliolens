package com.scanforge.ai.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scanforge.ai.ui.theme.FolioBrushes
import com.scanforge.ai.ui.theme.FolioColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Living multi-orb aurora backdrop so translucent glassmorphic cards
 * refract real luminous color depth beneath them.
 */
@Composable
fun AmbientAuroraBackdrop(
    modifier: Modifier = Modifier,
    animateOrbs: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val infinite = rememberInfiniteTransition(label = "AuroraOrbs")
    val drift by if (animateOrbs) {
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(9000, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "OrbDrift"
        )
    } else {
        remember { androidx.compose.runtime.mutableFloatStateOf(0.5f) }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(FolioColors.ObsidianBg)
    ) {
        // Blurred ambient color mesh layer
        Box(
            modifier = Modifier
                .fillMaxSize()
                .blur(48.dp)
        ) {
            // Top-left Cyber Mint orb
            Box(
                modifier = Modifier
                    .size(310.dp)
                    .offset(x = (-70 + drift * 28).dp, y = (-60 + drift * 18).dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(
                                FolioColors.CyberMint.copy(alpha = 0.24f),
                                FolioColors.ElectricAzure.copy(alpha = 0.08f),
                                Color.Transparent
                            )
                        )
                    )
            )
            // Mid-right Electric Azure orb
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(280.dp)
                    .offset(x = (80 - drift * 22).dp, y = (-40 + drift * 32).dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(
                                FolioColors.ElectricAzure.copy(alpha = 0.22f),
                                FolioColors.AuroraViolet.copy(alpha = 0.10f),
                                Color.Transparent
                            )
                        )
                    )
            )
            // Bottom-left Aurora Violet orb
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .size(320.dp)
                    .offset(x = (-60 + drift * 24).dp, y = (70 - drift * 24).dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(
                                FolioColors.AuroraViolet.copy(alpha = 0.22f),
                                FolioColors.CyberMint.copy(alpha = 0.06f),
                                Color.Transparent
                            )
                        )
                    )
            )
        }

        content()
    }
}

/**
 * True Glassmorphic surface with translucent gradient fill, top-lit specular
 * inner sheen, and crisp 0.85dp diagonal rim highlight.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    borderBrush: Brush = FolioBrushes.GlassSpecularBorder,
    borderWidth: Dp = 0.9.dp,
    fillBrush: Brush = FolioBrushes.GlassCardFill,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val clickableMod = if (onClick != null) {
        modifier
            .clip(shape)
            .background(fillBrush)
            .border(borderWidth, borderBrush, shape)
            .clickable(onClick = onClick)
    } else {
        modifier
            .clip(shape)
            .background(fillBrush)
            .border(borderWidth, borderBrush, shape)
    }

    Box(modifier = clickableMod) {
        // Subtle top-edge specular highlight bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = 0.26f),
                            FolioColors.CyberMint.copy(alpha = 0.22f),
                            Color.Transparent
                        )
                    )
                )
        )
        content()
    }
}

/**
 * Bespoke FolioLens "Kinetic Origami Aperture" logo mark:
 * 3 interlocking crystalline prism blades forming a twisted optical iris
 * around a negative-space diamond lens, crossed by a diagonal refraction beam.
 */
@Composable
fun FolioLogoMark(
    modifier: Modifier = Modifier,
    strokeProgress: Float = 1f,
    fillAlpha: Float = 1f,
    beamProgress: Float = 1f,
    orbitAngleDeg: Float = 0f
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val s = minOf(w, h)

        // 1. Asymmetric broken orbital ring
        rotate(orbitAngleDeg, pivot = Offset(cx, cy)) {
            drawArc(
                brush = FolioBrushes.AuroraSpectrum,
                startAngle = -35f,
                sweepAngle = 225f * strokeProgress.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = Offset(cx - s * 0.44f, cy - s * 0.44f),
                size = androidx.compose.ui.geometry.Size(s * 0.88f, s * 0.88f),
                style = Stroke(width = s * 0.032f, cap = StrokeCap.Round)
            )
            drawArc(
                color = FolioColors.CyberMint.copy(alpha = 0.45f * fillAlpha),
                startAngle = 210f,
                sweepAngle = 88f * strokeProgress.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = Offset(cx - s * 0.44f, cy - s * 0.44f),
                size = androidx.compose.ui.geometry.Size(s * 0.88f, s * 0.88f),
                style = Stroke(width = s * 0.018f, cap = StrokeCap.Round)
            )
        }

        // 2. Three interlocking origami prism blades around central optical eye
        // Blade A: Top-left sweeping crown (Cyber Mint -> Azure)
        val bladeA = Path().apply {
            moveTo(cx - s * 0.30f, cy - s * 0.06f)
            lineTo(cx - s * 0.10f, cy - s * 0.34f)
            lineTo(cx + s * 0.26f, cy - s * 0.28f)
            lineTo(cx + s * 0.06f, cy - s * 0.11f)
            lineTo(cx - s * 0.11f, cy - s * 0.12f)
            close()
        }
        // Blade B: Right vertical refraction wing (Electric Azure -> Violet)
        val bladeB = Path().apply {
            moveTo(cx + s * 0.12f, cy - s * 0.22f)
            lineTo(cx + s * 0.34f, cy - s * 0.06f)
            lineTo(cx + s * 0.18f, cy + s * 0.32f)
            lineTo(cx + s * 0.02f, cy + s * 0.15f)
            lineTo(cx + s * 0.13f, cy - s * 0.01f)
            close()
        }
        // Blade C: Bottom-left keel (Aurora Violet -> Mint)
        val bladeC = Path().apply {
            moveTo(cx - s * 0.31f, cy + s * 0.04f)
            lineTo(cx - s * 0.12f, cy + s * 0.02f)
            lineTo(cx + s * 0.08f, cy + s * 0.24f)
            lineTo(cx - s * 0.08f, cy + s * 0.35f)
            lineTo(cx - s * 0.31f, cy + s * 0.20f)
            close()
        }

        val blades = listOf(
            Triple(
                bladeA,
                Brush.linearGradient(
                    listOf(
                        FolioColors.CyberMint.copy(alpha = 0.85f * fillAlpha),
                        FolioColors.ElectricAzure.copy(alpha = 0.55f * fillAlpha)
                    ),
                    start = Offset(cx - s * 0.3f, cy - s * 0.3f),
                    end = Offset(cx + s * 0.25f, cy)
                ),
                FolioColors.CyberMint
            ),
            Triple(
                bladeB,
                Brush.linearGradient(
                    listOf(
                        FolioColors.ElectricAzure.copy(alpha = 0.82f * fillAlpha),
                        FolioColors.AuroraViolet.copy(alpha = 0.62f * fillAlpha)
                    ),
                    start = Offset(cx + s * 0.1f, cy - s * 0.25f),
                    end = Offset(cx + s * 0.2f, cy + s * 0.35f)
                ),
                FolioColors.ElectricAzure
            ),
            Triple(
                bladeC,
                Brush.linearGradient(
                    listOf(
                        FolioColors.AuroraViolet.copy(alpha = 0.78f * fillAlpha),
                        FolioColors.CyberMint.copy(alpha = 0.55f * fillAlpha)
                    ),
                    start = Offset(cx - s * 0.3f, cy),
                    end = Offset(cx + s * 0.1f, cy + s * 0.35f)
                ),
                FolioColors.AuroraViolet
            )
        )

        val measurer = PathMeasure()
        val segment = Path()
        blades.forEach { (path, fillBrush, strokeColor) ->
            if (fillAlpha > 0.01f) {
                drawPath(path = path, brush = fillBrush)
            }
            measurer.setPath(path, false)
            segment.reset()
            measurer.getSegment(0f, measurer.length * strokeProgress.coerceIn(0f, 1f), segment, true)
            drawPath(
                path = segment,
                color = strokeColor.copy(alpha = 0.95f),
                style = Stroke(
                    width = s * 0.026f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }

        // 3. Central negative-space optical iris diamond + glint
        if (fillAlpha > 0.05f) {
            val iris = Path().apply {
                moveTo(cx, cy - s * 0.085f * fillAlpha)
                lineTo(cx + s * 0.085f * fillAlpha, cy)
                lineTo(cx, cy + s * 0.085f * fillAlpha)
                lineTo(cx - s * 0.085f * fillAlpha, cy)
                close()
            }
            drawPath(iris, color = Color.White.copy(alpha = 0.92f * fillAlpha))
        }

        // 4. Diagonal glass light-refraction filament
        if (beamProgress > 0.01f) {
            val start = Offset(cx - s * 0.36f, cy + s * 0.19f)
            val end = Offset(cx + s * 0.36f, cy - s * 0.19f)
            val currEnd = Offset(
                start.x + (end.x - start.x) * beamProgress.coerceIn(0f, 1f),
                start.y + (end.y - start.y) * beamProgress.coerceIn(0f, 1f)
            )
            drawLine(
                brush = Brush.linearGradient(
                    listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = 0.92f),
                        FolioColors.CyberMint,
                        Color.Transparent
                    ),
                    start = start,
                    end = end
                ),
                start = start,
                end = currEnd,
                strokeWidth = s * 0.024f,
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * Pure Jetpack Compose Canvas + Vector Path Logo Intro Animation overlay.
 * Choreographs stroke-trim drawing, prism bloom, refraction sweep, wordmark reveal,
 * and glass dissolve in ~1.25s.
 */
@Composable
fun FolioLogoIntroOverlay(
    visible: Boolean,
    onFinished: () -> Unit
) {
    val strokeAnim = remember { Animatable(0f) }
    val fillAnim = remember { Animatable(0f) }
    val beamAnim = remember { Animatable(0f) }
    val scaleAnim = remember { Animatable(0.76f) }
    val textAlpha = remember { Animatable(0f) }
    val orbitAnim = remember { Animatable(-45f) }

    LaunchedEffect(visible) {
        if (!visible) return@LaunchedEffect
        val strokeJob = launch {
            strokeAnim.animateTo(1f, tween(480, easing = FastOutSlowInEasing))
        }
        val orbitJob = launch {
            orbitAnim.animateTo(0f, tween(780, easing = FastOutSlowInEasing))
        }
        val scaleJob = launch {
            scaleAnim.animateTo(
                1f,
                spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)
            )
        }
        delay(240)
        val fillJob = launch {
            fillAnim.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
        }
        delay(180)
        val beamJob = launch {
            beamAnim.animateTo(1f, tween(340, easing = LinearEasing))
        }
        val textJob = launch {
            textAlpha.animateTo(1f, tween(340, easing = FastOutSlowInEasing))
        }
        strokeJob.join()
        orbitJob.join()
        scaleJob.join()
        fillJob.join()
        beamJob.join()
        textJob.join()
        delay(220)
        onFinished()
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(120)),
        exit = fadeOut(tween(260)) + scaleOut(targetScale = 1.08f, animationSpec = tween(260))
    ) {
        AmbientAuroraBackdrop(animateOrbs = false) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    GlassSurface(
                        shape = RoundedCornerShape(34.dp),
                        borderBrush = FolioBrushes.AuroraSpectrum,
                        borderWidth = 1.2.dp,
                        modifier = Modifier
                            .size(136.dp)
                            .graphicsLayer {
                                scaleX = scaleAnim.value
                                scaleY = scaleAnim.value
                            }
                    ) {
                        FolioLogoMark(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(18.dp),
                            strokeProgress = strokeAnim.value,
                            fillAlpha = fillAnim.value,
                            beamProgress = beamAnim.value,
                            orbitAngleDeg = orbitAnim.value
                        )
                    }

                    Spacer(Modifier.height(22.dp))

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .alpha(textAlpha.value)
                            .graphicsLayer {
                                translationY = (1f - textAlpha.value) * 18f
                            }
                    ) {
                        Text(
                            text = "FolioLens",
                            style = MaterialTheme.typography.headlineSmall,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            color = FolioColors.TextPrimary,
                            letterSpacing = (-0.5).sp
                        )
                        Spacer(Modifier.height(6.dp))
                        Surface(
                            shape = CircleShape,
                            color = FolioColors.CyberMint.copy(alpha = 0.12f),
                            border = BorderStroke(0.8.dp, FolioColors.CyberMint.copy(alpha = 0.42f))
                        ) {
                            Text(
                                text = "OPTICAL DOCUMENT INTELLIGENCE",
                                style = MaterialTheme.typography.labelSmall,
                                color = FolioColors.CyberMint,
                                letterSpacing = 1.4.sp,
                                fontSize = 10.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
