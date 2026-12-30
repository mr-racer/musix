package ru.musixai.app.feature.quiz

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.musixai.app.core.data.DayReveal
import ru.musixai.app.core.designsystem.MusixIcons
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.control.Pill
import ru.musixai.app.core.designsystem.control.RoundButton
import ru.musixai.app.core.designsystem.gesture.HapticCue
import ru.musixai.app.core.designsystem.gesture.LocalMusixHaptics
import ru.musixai.app.core.designsystem.motion.Arrive
import ru.musixai.app.core.designsystem.motion.DotOrb
import ru.musixai.app.core.designsystem.motion.DotOrbState
import ru.musixai.app.core.designsystem.motion.MusixSprings
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.surface.LocalToasts
import ru.musixai.app.core.designsystem.text

/**
 * «Игра дня» (the approved mock of 2026-12-30): ten questions once a day, one on the screen at a time, and
 * the day's column at the end. The row of ten at the top is the same ten bars that fly into that column.
 */
@Composable
fun GameRoute(onBack: () -> Unit, vm: GameViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val clip by vm.clip.collectAsStateWithLifecycle()
    val toasts = LocalToasts.current
    val haptics = LocalMusixHaptics.current
    val reduced = rememberReducedMotion()
    val pad = 20.dp
    LaunchedEffect(vm) { vm.notes.collect { toasts?.show(it) } }
    LifecycleResumeEffect(vm) { vm.rest(asleep = false); onPauseOrDispose { vm.rest(asleep = true) } }
    // what the answer was is felt too — once, when it comes
    val said = ui.reveal
    LaunchedEffect(said?.n) { if (said != null) haptics.perform(if (said.correct) HapticCue.Confirm else HapticCue.Reject, fromUser = true) }

    val top = maxOf(WindowInsets.statusBars.asPaddingValues().calculateTopPadding(), 24.dp)
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var row by remember { mutableStateOf(Rect.Zero) }
    Box(Modifier.fillMaxSize().background(MusixTheme.colors.bg)) {
        val game = ui.game
        when {
            ui.failed -> Failed(vm::load)
            game == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { DotOrb(DotOrbState.Shaping, MusixTheme.colors.accent, size = 120.dp, hero = true) }
            ui.result -> GameResult(ui, row, pad, top + 54.dp, bottom, onPlay = vm::play, onBack = onBack)
            else -> AnimatedContent(
                ui.at, Modifier.fillMaxSize().padding(top = top + 54.dp, start = pad, end = pad, bottom = bottom + 16.dp),
                transitionSpec = {
                    if (reduced) fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                    else (fadeIn(tween(380, 90, Arrive)) + slideInHorizontally(tween(380, 90, Arrive)) { it / 11 }) togetherWith (fadeOut(tween(190)) + slideOutHorizontally(tween(190)) { -it / 12 })
                }, label = "question",
            ) { i ->
                val q = game.questions[i]
                Question(q, game.answers.getOrNull(i), ui.picked.takeIf { i == ui.at }, ui.years, ui.sending, i == game.questions.lastIndex, clip, vm::left,
                    onReplay = vm::replay, onAnswer = vm::answer, onYears = vm::setYears, onNext = vm::next)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = top, start = pad - 8.dp, end = pad).height(48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RoundButton(MusixIcons.Close, "Закрыть", onBack)
            if (ui.result && game != null) Text(praise(game.status.score, game.questions.size), Modifier.weight(1f).semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MusixTheme.text.lead.copy(fontSize = 19.sp, letterSpacing = (-.025).em, color = MusixTheme.colors.text))
            else if (game != null) {
                Segments(game.answers, ui.at, game.questions.size, Modifier.weight(1f).onGloballyPositioned { row = it.boundsInRoot() })
                Text("${ui.at + 1}/${game.questions.size}", Modifier.widthIn(min = 40.dp).clearAndSetSemantics { contentDescription = "Вопрос ${ui.at + 1} из ${game.questions.size}" }, textAlign = TextAlign.End, maxLines = 1,
                    style = MusixTheme.text.number.copy(fontSize = 13.sp, color = MusixTheme.colors.textMuted))
            } else Spacer(Modifier.weight(1f))
        }
    }
}

/** What the day was, in a few words, never a scolding. */
internal fun praise(score: Int, of: Int): String {
    val k = if (of == 0) 0f else score.toFloat() / of
    return if (k >= .9f) "Почти без промахов" else if (k >= .7f) "Хороший слух и память" else if (k >= .4f) "Крепкая середина" else "Завтра будет легче"
}

internal val SEG_GAP = 5.dp
internal val SEG_HEIGHT = 5.dp

/** Ten bars: right in the accent, missed thinner, the one being asked lit. */
@Composable
private fun Segments(answers: List<DayReveal>, at: Int, of: Int, modifier: Modifier) {
    val c = MusixTheme.colors
    val reduced = rememberReducedMotion()
    Row(modifier.height(SEG_HEIGHT).clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(SEG_GAP)) {
        for (i in 0 until of) {
            val ok = answers.getOrNull(i)?.correct
            val color by animateColorAsState(when { ok == true -> c.accent; ok == false -> c.text.copy(alpha = .34f); i == at -> c.text.copy(alpha = .62f); else -> c.text.copy(alpha = .14f) }, tween(300), label = "seg")
            val thick = animateFloatAsState(if (ok == false) .42f else 1f, if (reduced) tween(0) else MusixSprings.of(.36f, .7f), label = "thick")
            Box(Modifier.weight(1f).height(SEG_HEIGHT).graphicsLayer { scaleY = thick.value }.background(color, RoundedCornerShape(3.dp)))
        }
    }
}

@Composable
private fun Failed(onRetry: () -> Unit) {
    val c = MusixTheme.colors
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text("Игра не открылась", style = MusixTheme.text.heading.copy(color = c.text))
        Text("Нет связи с сервером. Серия и ответы сохранены.", Modifier.padding(top = 8.dp, bottom = 18.dp), textAlign = TextAlign.Center, style = MusixTheme.text.reading.copy(color = c.textMuted))
        Pill("Повторить", onRetry, leading = { Icon(MusixIcons.Refresh, null, Modifier.size(16.dp), tint = c.text) })
    }
}
