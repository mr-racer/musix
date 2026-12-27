package ru.musixai.app.core.designsystem.motion

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle

/**
 * «Катящиеся цифры» (2026-11-14 spec §6): counters (tab totals, stats numbers) roll vertically
 * when the value changes, using tabular figures so widths stay steady. Zero frames at rest.
 */
@Composable
fun RollingNumber(
    value: Int,
    style: TextStyle,
    modifier: Modifier = Modifier,
    format: (Int) -> String = { it.toString() },
) {
    val reduced = rememberReducedMotion()
    val tabular = style.copy(fontFeatureSettings = "tnum")
    AnimatedContent(
        targetState = value,
        modifier = modifier,
        transitionSpec = {
            if (reduced) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                val up = targetState >= initialState
                val enter = slideInVertically(tween(260)) { if (up) it else -it } + fadeIn(tween(220))
                val exit = slideOutVertically(tween(220, easing = Leave)) { if (up) -it else it } + fadeOut(tween(180, easing = Leave))
                enter togetherWith exit
            }
        },
        label = "rollingNumber",
    ) { v ->
        Text(format(v), style = tabular, maxLines = 1)
    }
}
