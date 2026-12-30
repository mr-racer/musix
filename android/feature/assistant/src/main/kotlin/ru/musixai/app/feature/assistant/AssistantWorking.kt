package ru.musixai.app.feature.assistant

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import ru.musixai.app.core.designsystem.MusixIcons
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.gesture.HapticCue
import ru.musixai.app.core.designsystem.gesture.Press
import ru.musixai.app.core.designsystem.motion.MusixSprings
import ru.musixai.app.core.designsystem.motion.TextShimmer
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.surface.MattePlate
import ru.musixai.app.core.designsystem.text

/* While the orb works: what it is doing, and — when that takes a while — something of one's own to read. */

/** The stage line under the orb: light passes through it, a new line comes from below. */
@Composable
internal fun StageLine(line: String, modifier: Modifier = Modifier) {
    val c = MusixTheme.colors
    val reduced = rememberReducedMotion()
    AnimatedContent(
        line, modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        transitionSpec = {
            if (reduced) fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            else (fadeIn(tween(260)) + slideInVertically(tween(260)) { it / 3 }) togetherWith fadeOut(tween(160))
        },
        contentAlignment = Alignment.TopCenter, label = "stage",
    ) { l ->
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            if (l.isNotBlank()) TextShimmer(l, style = MusixTheme.text.body.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium), base = c.textMuted, light = c.text)
        }
    }
}

/** It is worth reading only when there is time for it: a quick answer comes without the card. */
private const val TIP_AFTER_MS = 900L
private const val TIP_EVERY_MS = 5_600L

/** «Твоя статистика»: a comparison from one's own listening, another one at a touch or by itself. */
@Composable
internal fun WorkingTip(working: Boolean, tips: List<String>, seed: Int, tint: Color, modifier: Modifier = Modifier) {
    val c = MusixTheme.colors
    val reduced = rememberReducedMotion()
    var at by remember(seed) { mutableIntStateOf(0) }
    var turns by remember { mutableIntStateOf(0) }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(working, seed) { shown = false; if (working) { delay(TIP_AFTER_MS); shown = true } }
    LaunchedEffect(shown, at, tips.size) { if (shown && tips.size > 1) { delay(TIP_EVERY_MS); at++ } }
    val turn by animateFloatAsState(turns * 360f, if (reduced) tween(0) else MusixSprings.of(.5f, .8f), label = "tip")
    AnimatedVisibility(shown && tips.isNotEmpty(), modifier, enter = fadeIn(tween(320)) + slideInVertically(tween(320)) { it / 6 }, exit = fadeOut(tween(160))) {
        MattePlate({ at++; turns++ }, Modifier.fillMaxWidth(), radius = 22.dp, tint = tint, press = Press.Card, haptic = HapticCue.Press) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 15.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Box(Modifier.size(6.dp).background(tint, CircleShape))
                    Text("Твоя статистика", style = MusixTheme.text.caption.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.textMuted))
                    Spacer(Modifier.weight(1f))
                    if (tips.size > 1) Icon(MusixIcons.Refresh, "Другой факт", Modifier.size(14.dp).graphicsLayer { rotationZ = turn }, tint = c.textMuted)
                }
                AnimatedContent(tips[at % tips.size], transitionSpec = { (fadeIn(tween(340)) + slideInVertically(tween(340)) { it / 4 }) togetherWith fadeOut(tween(180)) }, label = "tip") { tip ->
                    Text(strong(tip, c.text), maxLines = 4, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.reading.copy(fontSize = 14.5.sp, lineHeight = 1.44.em, color = c.textMuted))
                }
            }
        }
    }
}

/** `**…**` in the phrases of the statistics marks what they are about. */
internal fun strong(raw: String, color: Color) = buildAnnotatedString {
    raw.split("**").forEachIndexed { i, part -> if (i % 2 == 1) withStyle(SpanStyle(color = color, fontWeight = FontWeight.SemiBold)) { append(part) } else append(part) }
}
