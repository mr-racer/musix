package ru.musixai.app.feature.library

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.gesture.HapticPattern
import ru.musixai.app.core.designsystem.gesture.LocalMusixHaptics
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.text

/**
 * Shrink-wrap film over unplayed albums (2026-11-26 library-review / web `film.ts`):
 * - At rest: zero animation frames; diagonal glossy sheen + subtle edge highlight + «не слушал» sticker
 *   (omitted in 4-column mosaic mode).
 * - When [peeling] becomes true: diagonal fold peels across over 760 ms with glossy flap highlight &
 *   drop shadow, fires [HapticPattern.Crinkle], and invokes [onOpenReady] at 620 ms.
 */
@Composable
internal fun ShrinkFilmOverlay(
    peeling: Boolean,
    showSticker: Boolean,
    modifier: Modifier = Modifier,
    onOpenReady: () -> Unit,
) {
    val reduced = rememberReducedMotion()
    val haptics = LocalMusixHaptics.current
    val progress = remember { Animatable(0f) }

    LaunchedEffect(peeling) {
        if (!peeling) {
            progress.snapTo(0f)
            return@LaunchedEffect
        }
        haptics.perform(HapticPattern.Crinkle, fromUser = true)
        if (reduced) {
            progress.snapTo(1f)
            onOpenReady()
            return@LaunchedEffect
        }
        val opener = launch {
            delay(620)
            onOpenReady()
        }
        progress.animateTo(1f, tween(760, easing = FastOutSlowInEasing))
        opener.join()
    }

    Box(modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val t = progress.value
            if (t >= 0.999f) return@Canvas
            val w = size.width
            val h = size.height
            // Diagonal peel line moves from top-right (w, 0) to bottom-left (0, h)
            val sweep = t * 1.45f
            val remainAlpha = (1f - (t * 1.25f - 0.15f).coerceIn(0f, 1f))

            val remainPath = Path().apply {
                if (t <= 0.001f) {
                    moveTo(0f, 0f); lineTo(w, 0f); lineTo(w, h); lineTo(0f, h); close()
                } else {
                    val d = (1f - sweep) * (w + h)
                    moveTo(0f, 0f)
                    lineTo(d.coerceIn(0f, w), 0f)
                    if (d > w) lineTo(w, (d - w).coerceIn(0f, h))
                    lineTo(w, h)
                    lineTo(0f, h)
                    if (d < h) lineTo(0f, d.coerceIn(0f, h))
                    close()
                }
            }

            // Remaining shrink-wrap sheen
            clipPath(remainPath) {
                drawRect(
                    Brush.linearGradient(
                        0f to Color.White.copy(alpha = 0.08f * remainAlpha),
                        0.32f to Color.White.copy(alpha = 0.24f * remainAlpha),
                        0.48f to Color.White.copy(alpha = 0.04f * remainAlpha),
                        0.74f to Color.White.copy(alpha = 0.16f * remainAlpha),
                        1f to Color.Black.copy(alpha = 0.08f * remainAlpha),
                        start = Offset(0f, 0f),
                        end = Offset(w, h),
                    )
                )
                // Crisp plastic highlight along edges
                drawRect(
                    Color.White.copy(alpha = 0.10f * remainAlpha),
                    size = size,
                )
            }

            // Peeling flap highlight & shadow during peel
            if (t > 0.01f && t < 0.95f) {
                val crease = (1f - sweep) * (w + h)
                val x1 = crease.coerceIn(0f, w)
                val y1 = (crease - w).coerceIn(0f, h)
                val x2 = (crease - h).coerceIn(0f, w)
                val y2 = crease.coerceIn(0f, h)
                val flapW = (w * 0.18f) * (1f - t * 0.4f)
                val flapPath = Path().apply {
                    moveTo(x1, y1)
                    lineTo(x2, y2)
                    lineTo((x2 + flapW).coerceAtMost(w), (y2 + flapW).coerceAtMost(h))
                    lineTo((x1 + flapW).coerceAtMost(w), (y1 + flapW).coerceAtMost(h))
                    close()
                }
                drawPath(
                    flapPath,
                    Brush.linearGradient(
                        0f to Color.Black.copy(alpha = 0.30f * (1f - t)),
                        0.35f to Color.White.copy(alpha = 0.48f * (1f - t * 0.5f)),
                        1f to Color.White.copy(alpha = 0.06f * (1f - t)),
                        start = Offset(x1, y1),
                        end = Offset(x1 + flapW, y1 + flapW),
                    )
                )
            }
        }

        if (showSticker) {
            val stickerAlpha = (1f - progress.value * 2.4f).coerceIn(0f, 1f)
            if (stickerAlpha > 0.01f) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                        .graphicsLayer {
                            alpha = stickerAlpha
                            rotationZ = -2.5f - progress.value * 14f
                            translationX = progress.value * 18.dp.toPx()
                            translationY = -progress.value * 10.dp.toPx()
                        }
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xE8F3EFE6))
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    Text(
                        "не слушал",
                        style = MusixTheme.text.cap.copy(
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.04.sp,
                            color = Color(0xFF1D1B18),
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
