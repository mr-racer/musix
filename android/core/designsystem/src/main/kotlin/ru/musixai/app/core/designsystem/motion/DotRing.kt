package ru.musixai.app.core.designsystem.motion

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import ru.musixai.app.core.designsystem.MusixTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * «Кольцо времени»: sixty dots round something (the orb that plays a clip); they go out one by one as the
 * time runs out. [left] (1 → 0) is read as it draws: no recomposition while it runs.
 */
@Composable
fun DotRing(left: () -> Float, modifier: Modifier = Modifier) {
    val ink = MusixTheme.colors.text
    Canvas(modifier) {
        val k = left().coerceIn(0f, 1f) * 60
        val r = size.minDimension / 2 - 6.dp.toPx()
        for (i in 0 until 60) {
            val a = -PI.toFloat() / 2 + i / 60f * 2 * PI.toFloat()
            val f = (k - i).coerceIn(0f, 1f)
            drawCircle(ink.copy(alpha = .14f + .76f * f), (1.4f + f).dp.toPx(), Offset(center.x + cos(a) * r, center.y + sin(a) * r))
        }
    }
}

/** «Дуга из точек»: what goes from one cover into another (a sample and the song it is in). */
@Composable
fun DotArc(modifier: Modifier = Modifier) {
    val ink = MusixTheme.colors.text
    Canvas(modifier) {
        for (j in 0..12) {
            val t = j / 12f
            drawCircle(ink.copy(alpha = .75f), (1.6f + t * 1.6f).dp.toPx(), Offset(size.width * (.07f + t * .86f), size.height * (.78f - sin(t * PI.toFloat()) * .58f)))
        }
    }
}
