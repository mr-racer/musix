package ru.musixai.app.core.designsystem.surface

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion

/** Colour palettes of [borderBeam] (inspired by `border-beam` 1.4.1, MIT © Jakub Antalik). */
enum class BorderBeamPalette {
    Colorful, Ocean, Candy, Sunset, Ice, Forest, Mono,
}

private fun beamColors(palette: BorderBeamPalette, dark: Boolean): List<Color> = when (palette) {
    BorderBeamPalette.Colorful -> if (dark) listOf(
        Color.Transparent, Color(0xFF7C5BFF), Color(0xFFFF78C8), Color(0xFF3EC9D6), Color(0xFFFFB35C), Color.Transparent, Color.Transparent,
    ) else listOf(
        Color.Transparent, Color(0xFF5D3FE0), Color(0xFFD94DA0), Color(0xFF1F9DAD), Color(0xFFD9872B), Color.Transparent, Color.Transparent,
    )
    BorderBeamPalette.Ocean -> if (dark) listOf(
        Color.Transparent, Color(0xFF4D7DFF), Color(0xFF6AC8FF), Color(0xFF8A5CFF), Color.Transparent, Color.Transparent,
    ) else listOf(
        Color.Transparent, Color(0xFF335ED6), Color(0xFF2B8FC4), Color(0xFF643AD6), Color.Transparent, Color.Transparent,
    )
    BorderBeamPalette.Candy -> if (dark) listOf(
        Color.Transparent, Color(0xFFB48CFF), Color(0xFFFF78C8), Color(0xFF8A5CFF), Color.Transparent, Color.Transparent,
    ) else listOf(
        Color.Transparent, Color(0xFF7A4FE0), Color(0xFFD14B9B), Color(0xFF643AD6), Color.Transparent, Color.Transparent,
    )
    BorderBeamPalette.Sunset -> if (dark) listOf(
        Color.Transparent, Color(0xFFFFB35C), Color(0xFFFF6FAE), Color(0xFFFFD76A), Color.Transparent, Color.Transparent,
    ) else listOf(
        Color.Transparent, Color(0xFFD47B1E), Color(0xFFC94480), Color(0xFFC99B24), Color.Transparent, Color.Transparent,
    )
    BorderBeamPalette.Ice -> if (dark) listOf(
        Color.Transparent, Color(0xFF3EC9D6), Color(0xFF5EE6C8), Color(0xFF6AC8FF), Color.Transparent, Color.Transparent,
    ) else listOf(
        Color.Transparent, Color(0xFF1D94A1), Color(0xFF22A184), Color(0xFF2D8AC4), Color.Transparent, Color.Transparent,
    )
    BorderBeamPalette.Forest -> if (dark) listOf(
        Color.Transparent, Color(0xFF5EE6C8), Color(0xFF3EC9D6), Color(0xFF82E6A0), Color.Transparent, Color.Transparent,
    ) else listOf(
        Color.Transparent, Color(0xFF1E9B80), Color(0xFF1D94A1), Color(0xFF3B9958), Color.Transparent, Color.Transparent,
    )
    BorderBeamPalette.Mono -> if (dark) listOf(
        Color.Transparent, Color(0xCCFFFFFF), Color(0x88EEEEF3), Color.Transparent, Color.Transparent,
    ) else listOf(
        Color.Transparent, Color(0x99161620), Color(0x55161620), Color.Transparent, Color.Transparent,
    )
}

/**
 * Animated light beam riding the perimeter of a rounded pill/card (Compose equivalent of
 * `border-beam`). Runs its angle clock purely in the draw phase and stops completely (0 frames)
 * when [active] is false or under reduced motion.
 */
fun Modifier.borderBeam(
    active: Boolean,
    cornerRadius: Dp = 26.dp,
    palette: BorderBeamPalette = BorderBeamPalette.Colorful,
    strength: Float = 0.85f,
    strokeWidth: Dp = 1.6.dp,
    durationMs: Int = 2400,
): Modifier = composed {
    val dark = MusixTheme.isDark
    val reduced = rememberReducedMotion()
    val alpha by animateFloatAsState(if (active) strength.coerceIn(0f, 1f) else 0f, tween(340), label = "beamAlpha")
    var angle by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(active, reduced, durationMs) {
        if (!active || reduced || durationMs <= 0) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val dtMs = ((now - last).coerceIn(0L, 48_000_000L)) / 1_000_000f
                last = now
                angle = (angle + 360f * dtMs / durationMs) % 360f
            }
        }
    }

    val colors = remember(palette, dark) { beamColors(palette, dark) }

    this.drawWithContent {
        drawContent()
        val a = alpha
        if (a <= 0.005f) return@drawWithContent
        val sw = strokeWidth.toPx()
        val r = cornerRadius.toPx().coerceAtMost(minOf(size.width, size.height) / 2f)
        val cr = CornerRadius(r, r)
        val cx = size.width / 2f
        val cy = size.height / 2f
        val shift = (angle / 360f) % 1f
        val stops = shiftedStops(colors, a, shift)
        val outerStops = shiftedStops(colors, a * 0.34f, shift)
        val inset = sw / 2f
        drawRoundRect(
            brush = Brush.sweepGradient(colorStops = outerStops, center = Offset(cx, cy)),
            topLeft = Offset(inset, inset),
            size = Size(size.width - sw, size.height - sw),
            cornerRadius = cr,
            style = Stroke(width = sw * 3.2f),
        )
        drawRoundRect(
            brush = Brush.sweepGradient(colorStops = stops, center = Offset(cx, cy)),
            topLeft = Offset(inset, inset),
            size = Size(size.width - sw, size.height - sw),
            cornerRadius = cr,
            style = Stroke(width = sw),
        )
    }
}

private fun shiftedStops(colors: List<Color>, alpha: Float, shift: Float): Array<Pair<Float, Color>> {
    val n = colors.size
    val raw = ArrayList<Pair<Float, Color>>(n + 2)
    for (i in 0 until n) {
        val pos = ((i.toFloat() / n) + shift) % 1f
        val c = colors[i]
        raw += pos to c.copy(alpha = c.alpha * alpha)
    }
    raw.sortBy { it.first }
    // Close wrap-around cleanly at 0f and 1f by interpolating across the seam
    val first = raw.first()
    val last = raw.last()
    val span = (1f - last.first) + first.first
    val edge = if (span > 1e-4f) {
        val f = (1f - last.first) / span
        androidx.compose.ui.graphics.lerp(last.second, first.second, f)
    } else first.second
    val result = ArrayList<Pair<Float, Color>>(n + 2)
    result += 0f to edge
    result.addAll(raw)
    result += 1f to edge
    return result.toTypedArray()
}
