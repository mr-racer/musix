package ru.musixai.app.core.designsystem.surface

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion

/** The hour as a page sees it. */
enum class DayPart { Morning, Day, Evening, Night }

/** The sky over it: the server's weather kinds, with [Clear] for an unknown one. */
enum class Sky { Clear, Cloudy, Rain, Snow }

private class Spot(val color: Long, val alpha: Float)

/** Four soft spots for every hour and weather (the assistant's mock, 2026-12-30). */
private fun spots(part: DayPart, sky: Sky): List<Spot> {
    fun of(vararg x: Pair<Long, Float>) = x.map { Spot(0xFF000000 or it.first, it.second) }
    val wet = sky == Sky.Rain || sky == Sky.Cloudy
    return when (part) {
        DayPart.Evening -> when {
            sky == Sky.Snow -> of(0x7D8CFFL to .34f, 0xFFA765L to .20f, 0xA07BFFL to .28f, 0x5FC4FFL to .13f)
            wet -> of(0x4F86C6L to .36f, 0xFF9D5CL to .13f, 0x5A6AD8L to .30f, 0x2FB5B0L to .15f)
            else -> of(0xFF7A59L to .34f, 0xFFB35CL to .22f, 0xC05CFFL to .28f, 0xFF5C8AL to .20f)
        }
        DayPart.Night -> when {
            sky == Sky.Snow -> of(0x5F6DFFL to .28f, 0x8FA2FFL to .12f, 0x7B4DFFL to .24f, 0x2A6BD8L to .16f)
            wet -> of(0x3F6FB8L to .28f, 0x4B5BFFL to .14f, 0x4A4FD0L to .24f, 0x1F8F98L to .14f)
            else -> of(0x4B5BFFL to .28f, 0x7B4DFFL to .14f, 0x6A3DF0L to .24f, 0x2A6BD8L to .16f)
        }
        DayPart.Morning -> when {
            sky == Sky.Snow -> of(0xA9C4FFL to .30f, 0xFFC7A8L to .24f, 0xC9B6FFL to .24f, 0x8FD8FFL to .16f)
            wet -> of(0x7FA6CFL to .32f, 0xFFC7A8L to .13f, 0x8B93D8L to .26f, 0x6CC3BDL to .14f)
            else -> of(0xFFB87AL to .36f, 0xFFD9A0L to .24f, 0xFF9FB0L to .28f, 0xA9B8FFL to .16f)
        }
        DayPart.Day -> when {
            sky == Sky.Snow -> of(0xB4CDFFL to .28f, 0xE6E9FFL to .16f, 0xA9B8FFL to .24f, 0x8FD8FFL to .16f)
            wet -> of(0x7F9FC4L to .30f, 0xB9C4D8L to .14f, 0x7C88C8L to .24f, 0x6CB3BDL to .14f)
            else -> of(0x63B3FFL to .34f, 0xFFD37AL to .26f, 0x8FA2FFL to .24f, 0x7FE0D8L to .14f)
        }
    }
}

/**
 * «Свет часа и погоды»: four soft spots of light behind a page, by the hour and the sky over the listener.
 * One light stands behind the page and what opens over it, so a change of page never changes the room. The
 * colours turn into each other over 1.2 s when the hour does. 640 dp tall, gone to nothing at its foot.
 */
@Composable
fun SkyLight(part: DayPart, sky: Sky, modifier: Modifier = Modifier) {
    val dark = MusixTheme.isDark
    val reduced = rememberReducedMotion()
    val set = spots(part, sky)
    val colors = set.mapIndexed { i, s ->
        val a = (s.alpha * if (dark) 1f else 1.25f).coerceAtMost(.62f)
        val c by animateColorAsState(Color(s.color).copy(alpha = a), if (reduced) tween(0) else tween(1200), label = "spot$i")
        c
    }
    Canvas(modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        val w = size.width
        val u = 1.dp.toPx()
        spot(colors[0], Offset(40 * u, 90 * u), 280 * u)
        spot(colors[1], Offset(w - 20 * u, 290 * u), 230 * u)
        spot(colors[2], Offset(w - 140 * u, -30 * u), 300 * u, flat = .8f)
        spot(colors[3], Offset(30 * u, 450 * u), 220 * u)
        drawRect(Brush.verticalGradient(.3f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
    }
}

private fun DrawScope.spot(color: Color, at: Offset, r: Float, flat: Float = 1f) =
    scale(1f, flat, at) {
        drawRect(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), at, r), Offset(at.x - r, at.y - r), Size(r * 2, r * 2))
    }
