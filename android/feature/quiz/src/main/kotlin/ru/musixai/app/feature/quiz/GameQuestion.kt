package ru.musixai.app.feature.quiz

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import ru.musixai.app.core.data.DayOption
import ru.musixai.app.core.data.DayQuestion
import ru.musixai.app.core.data.DayReveal
import ru.musixai.app.core.designsystem.MusixIcons
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.content.Cover
import ru.musixai.app.core.designsystem.content.ProgressiveImage
import ru.musixai.app.core.designsystem.gesture.HapticCue
import ru.musixai.app.core.designsystem.gesture.Press
import ru.musixai.app.core.designsystem.gesture.Ruler
import ru.musixai.app.core.designsystem.gesture.pressable
import ru.musixai.app.core.designsystem.motion.Arrive
import ru.musixai.app.core.designsystem.motion.DotArc
import ru.musixai.app.core.designsystem.motion.DotOrb
import ru.musixai.app.core.designsystem.motion.DotOrbState
import ru.musixai.app.core.designsystem.motion.DotRing
import ru.musixai.app.core.designsystem.motion.MusixSprings
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.surface.MattePlate
import ru.musixai.app.core.designsystem.text
import ru.musixai.app.core.model.Image
import ru.musixai.app.core.player.ClipPlayer

/* One question of the day: what it is about above, the words, what can be said, and what it turned out to be. */

internal fun plural(n: Int, one: String, few: String, many: String): String {
    val a = n % 100
    val b = n % 10
    return if (a in 11..14) many else if (b == 1) one else if (b in 2..4) few else many
}
internal fun years(n: Int) = plural(n, "год", "года", "лет")

/** What the answer turned out to be, in a word or two; the server's note goes after it. */
internal fun verdict(q: DayQuestion, r: DayReveal): String {
    val value = r.rightValue
    if (q.kind == "years" && value != null) return when {
        r.value == value -> "Точно."
        r.correct -> "Почти, ему $value ${years(value)}."
        else -> "На самом деле $value ${years(value)}."
    }
    if (r.correct) return "Точно."
    val name = q.options.getOrNull(r.right ?: -1)?.title ?: return "Мимо."
    return if (name.last() in ".!?…") "Это $name" else "Это $name."
}

@Composable
internal fun Question(
    q: DayQuestion, r: DayReveal?, picked: Int?, years: Int, sending: Boolean, lastOne: Boolean, clip: ClipPlayer.State, left: () -> Float,
    onReplay: () -> Unit, onAnswer: (Int?) -> Unit, onYears: (Int) -> Unit, onNext: () -> Unit,
) {
    val faces = q.kind == "choice" && q.options.size == 4 && q.options.all { it.image != null }
    fun mark(i: Int): Said = when {
        r == null -> if (i == picked) Said.Picked else Said.Open
        i == r.right -> Said.Right
        i == r.option -> Said.Wrong
        else -> Said.Other
    }
    val press: (Int) -> (() -> Unit)? = { i -> if (r == null && !sending) ({ onAnswer(i) }) else null }
    val words: @Composable () -> Unit = {
        Text(q.ask, Modifier.fillMaxWidth().semantics { heading() }, textAlign = TextAlign.Center,
            style = MusixTheme.text.title.copy(fontSize = 25.sp, lineHeight = 1.14.em, letterSpacing = (-.032).em, lineBreak = LineBreak.Heading, color = MusixTheme.colors.text))
        Under(q, r, clip)
    }
    val next: @Composable () -> Unit = { MainButton(if (r == null && q.kind == "years") "Ответить" else if (lastOne) "Итог" else "Дальше", shown = r != null || q.kind == "years", enabled = !sending, Modifier.padding(top = 14.dp)) { if (r == null) onAnswer(null) else onNext() } }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val viewport = maxHeight
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            if (faces) Fitted(viewport, 280.dp, head = { Column(Modifier.padding(top = 14.dp)) { words() } }, foot = { next() }) {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (row in 0..1) Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        for (i in row * 2..row * 2 + 1) Face(q.options[i], mark(i), press(i), Modifier.weight(1f).fillMaxSize())
                    }
                }
            } else Fitted(viewport, 150.dp, head = {}, foot = {
                Column {
                    words()
                    when (q.kind) {
                        "years" -> Years(q, r, years, sending, onYears)
                        "pair" -> Unit
                        else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { q.options.forEachIndexed { i, o -> OptionPlate(o, mark(i), press(i), pictured = q.kind == "inside") } }
                    }
                    next()
                }
            }) {
                BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val room = minOf(maxWidth, maxHeight - 12.dp)
                    when (q.kind) {
                        "sound" -> SoundRound(r, clip, left, minOf(232.dp, room), onReplay)
                        "pair" -> Pair(q, r, ::mark, press, minOf((maxWidth - 14.dp) / 2, maxHeight - 122.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)))
                        "years" -> Cover(q.cover, r?.title.orEmpty(), "", size = minOf(212.dp, room), radius = 14.dp)
                        "inside" -> Inside(q, r, minOf(124.dp, (maxWidth - 48.dp) / 2, room))
                        else -> Words(r, minOf(212.dp, room))
                    }
                }
            }
        }
    }
}

/** [head] and [foot] take what they need, [room] gets the rest of the screen, but never less than [least]. */
@Composable
private fun Fitted(viewport: Dp, least: Dp, head: @Composable () -> Unit, foot: @Composable () -> Unit, room: @Composable () -> Unit) =
    Layout(contents = listOf(head, room, foot)) { (h, m, f), c ->
        val loose = Constraints(maxWidth = c.maxWidth)
        val hp = h.map { it.measure(loose) }
        val fp = f.map { it.measure(loose) }
        val top = hp.sumOf { it.height }
        val rest = maxOf(least.roundToPx(), viewport.roundToPx() - top - fp.sumOf { it.height })
        val mp = m.map { it.measure(Constraints.fixed(c.maxWidth, rest)) }
        layout(c.maxWidth, top + rest + fp.sumOf { it.height }) {
            var y = 0
            hp.forEach { it.place(0, y); y += it.height }
            mp.forEach { it.place(0, y) }
            y += rest
            fp.forEach { it.place(0, y); y += it.height }
        }
    }

/** The line under the question; answered, it says what is right and why. */
@Composable
private fun Under(q: DayQuestion, r: DayReveal?, clip: ClipPlayer.State) {
    val c = MusixTheme.colors
    val reduced = rememberReducedMotion()
    val hint = q.sub ?: if (q.kind != "sound") "" else if (clip == ClipPlayer.State.Failed) "Отрывок не загрузился. Коснись шара, чтобы попробовать ещё раз." else "Коснись шара, чтобы послушать ещё раз."
    AnimatedContent(
        r?.let { verdict(q, it) to it.note.orEmpty() } ?: ("" to hint), Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 14.dp).semantics { liveRegion = LiveRegionMode.Polite },
        transitionSpec = { if (reduced) fadeIn(tween(0)) togetherWith fadeOut(tween(0)) else (fadeIn(tween(300)) + slideInVertically(tween(300, easing = Arrive)) { it / 5 }) togetherWith fadeOut(tween(120)) },
        contentAlignment = Alignment.TopCenter, label = "under",
    ) { (strong, rest) ->
        Box(Modifier.fillMaxWidth().heightIn(min = 44.dp), contentAlignment = Alignment.TopCenter) {
            Text(buildAnnotatedString {
                if (strong.isNotEmpty()) { withStyle(SpanStyle(color = c.text, fontWeight = FontWeight.SemiBold)) { append(strong) }; append(" ") }
                append(rest)
            }, Modifier.widthIn(max = 340.dp), textAlign = TextAlign.Center, style = MusixTheme.text.reading.copy(fontSize = 15.sp, lineHeight = 1.42.em, lineBreak = LineBreak.Heading, color = c.textMuted))
        }
    }
}

// ── what can be said ────────────────────────────────────────────────────────

private enum class Said { Open, Picked, Right, Wrong, Other }

/** A matte plate that knows what became of it: the right one is outlined, a wrong one shakes its head. */
@Composable
private fun AnswerPlate(said: Said, onClick: (() -> Unit)?, radius: Dp, name: String, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val c = MusixTheme.colors
    val reduced = rememberReducedMotion()
    val shake = remember { Animatable(0f) }
    LaunchedEffect(said == Said.Wrong) { if (said == Said.Wrong && !reduced) shake.animateTo(0f, keyframes { durationMillis = 340; -7f at 68; 6f at 153; -3f at 238 }) }
    val fade = animateFloatAsState(when (said) { Said.Other -> .42f; Said.Wrong -> .74f; else -> 1f }, tween(300), label = "fade")
    val edge by animateColorAsState(when (said) { Said.Right -> c.green; Said.Picked -> c.text.copy(alpha = .55f); else -> Color.Transparent }, tween(180), label = "edge")
    MattePlate(
        onClick, modifier.semantics { contentDescription = name; stateDescription = when (said) { Said.Right -> "верно"; Said.Wrong -> "неверно"; else -> "" } }
            .graphicsLayer { alpha = fade.value; translationX = shake.value.dp.toPx() },
        radius = radius, haptic = HapticCue.Press,
    ) {
        content()
        Box(Modifier.matchParentSize().border(2.dp, edge, RoundedCornerShape(radius)))
    }
}

/** «Верно» and «мимо» as one round sign. */
@Composable
internal fun Sign(ok: Boolean, modifier: Modifier = Modifier, shown: Boolean = true, size: Dp = 26.dp) {
    val c = MusixTheme.colors
    val reduced = rememberReducedMotion()
    val k = animateFloatAsState(if (shown) 1f else 0f, if (reduced) tween(0) else MusixSprings.of(.34f, .62f), label = "sign")
    Box(modifier.size(size).graphicsLayer { scaleX = k.value; scaleY = k.value; alpha = if (k.value < .02f) 0f else 1f }.background(if (ok) c.green else c.text.copy(alpha = .14f), CircleShape), contentAlignment = Alignment.Center) {
        Icon(if (ok) MusixIcons.Check else MusixIcons.Close, null, Modifier.size(size * .58f), tint = if (ok) c.bg else c.textMuted)
    }
}

@Composable
private fun OptionPlate(o: DayOption, said: Said, onClick: (() -> Unit)?, pictured: Boolean) {
    val c = MusixTheme.colors
    AnswerPlate(said, onClick, 19.dp, listOfNotNull(o.title, o.subtitle).joinToString(", "), Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(start = if (pictured) 10.dp else 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (pictured) Cover(o.image, o.title, "", size = 42.dp, radius = 7.dp, shadow = false)
            Column(Modifier.weight(1f)) {
                Text(o.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = optionName())
                o.subtitle?.let { Text(it, Modifier.padding(top = 2.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.caption.copy(fontSize = 13.sp, lineHeight = 1.2.em, color = c.textSubtle)) }
            }
            Sign(true, shown = said == Said.Right)
        }
    }
}

@Composable
private fun optionName() = MusixTheme.text.body.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 1.2.em, letterSpacing = (-.014).em, color = MusixTheme.colors.text)

@Composable
private fun Face(o: DayOption, said: Said, onClick: (() -> Unit)?, modifier: Modifier) =
    AnswerPlate(said, onClick, 22.dp, o.title, modifier) {
        Column(Modifier.fillMaxSize().padding(6.dp)) {
            Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(16.dp))) {
                ProgressiveImage(null, o.image?.url(512), Modifier.fillMaxSize(), alignment = BiasAlignment(0f, -.5f), hash = o.image?.blurhash)
                Sign(true, Modifier.align(Alignment.TopEnd).padding(8.dp), shown = said == Said.Right)
            }
            Text(o.title, Modifier.padding(start = 6.dp, end = 6.dp, top = 9.dp, bottom = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = optionName().copy(fontSize = 15.sp))
        }
    }

/** Two albums side by side; the years come up from under them once it is said. */
@Composable
private fun Pair(q: DayQuestion, r: DayReveal?, mark: (Int) -> Said, press: (Int) -> (() -> Unit)?, side: Dp) {
    val c = MusixTheme.colors
    val reduced = rememberReducedMotion()
    val up = animateFloatAsState(if (r != null) 1f else 0f, if (reduced) tween(0) else tween(500, easing = Arrive), label = "years")
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        q.options.take(2).forEachIndexed { i, o ->
            AnswerPlate(mark(i), press(i), 22.dp, listOfNotNull(o.title, o.subtitle).joinToString(", "), Modifier.weight(1f, fill = false).widthIn(max = side.coerceAtLeast(120.dp))) {
                Column(Modifier.padding(8.dp)) {
                    Box {
                        Cover(o.image, o.title, "", Modifier.fillMaxWidth().aspectRatio(1f), size = null, radius = 15.dp, shadow = false)
                        Sign(true, Modifier.align(Alignment.TopEnd).padding(8.dp), shown = mark(i) == Said.Right)
                    }
                    Text(o.title, Modifier.padding(start = 5.dp, end = 5.dp, top = 10.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = optionName().copy(fontSize = 15.5.sp))
                    Text(o.subtitle.orEmpty(), Modifier.padding(start = 5.dp, end = 5.dp, top = 2.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.caption.copy(fontSize = 13.sp, color = c.textSubtle))
                    Box(Modifier.padding(horizontal = 5.dp).height(42.dp).clipToBounds(), contentAlignment = Alignment.CenterStart) {
                        Text(r?.years?.getOrNull(i)?.toString().orEmpty(), Modifier.graphicsLayer { translationY = size.height * 1.1f * (1f - up.value) }, maxLines = 1,
                            style = MusixTheme.text.title.copy(fontSize = 32.sp, lineHeight = 1.1.em, letterSpacing = (-.05).em, fontFeatureSettings = "tnum", color = c.text))
                    }
                }
            }
        }
    }
}

@Composable
private fun Years(q: DayQuestion, r: DayReveal?, years: Int, sending: Boolean, onYears: (Int) -> Unit) {
    val c = MusixTheme.colors
    val shown = r?.rightValue ?: years
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$shown", style = MusixTheme.text.title.copy(fontSize = 74.sp, lineHeight = .95.em, letterSpacing = (-.06).em, fontFeatureSettings = "tnum", color = c.text))
        Text(years(shown), Modifier.padding(top = 2.dp), style = MusixTheme.text.body.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium, color = c.textMuted))
        Ruler(shown, onYears, q.lo..q.hi, Modifier.padding(top = 10.dp), enabled = r == null && !sending)
    }
}

// ── what it is about ────────────────────────────────────────────────────────

/** The orb is the player, the ring round it the time that is left; answered, the cover comes out of it. */
@Composable
private fun SoundRound(r: DayReveal?, clip: ClipPlayer.State, left: () -> Float, side: Dp, onReplay: () -> Unit) {
    var shown by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(clip, r != null) {
        if (r != null) return@LaunchedEffect
        when (clip) {
            ClipPlayer.State.Playing -> while (true) withFrameNanos { shown = left() }
            ClipPlayer.State.Ended -> shown = 0f
            ClipPlayer.State.Loading, ClipPlayer.State.Failed -> shown = 1f
            ClipPlayer.State.Idle -> Unit
        }
    }
    Box(
        Modifier.size(side).semantics { contentDescription = "Послушать ещё раз" }.pressable(enabled = r == null, role = Press.Card, haptic = HapticCue.Press, onClick = onReplay),
        contentAlignment = Alignment.Center,
    ) {
        DotRing({ shown }, Modifier.fillMaxSize())
        Unveiled(r, r?.image, side * .65f) { DotOrb(if (clip == ClipPlayer.State.Loading) DotOrbState.Working else DotOrbState.Listening, MusixTheme.colors.accent, size = side * .7f, hero = true, paused = r != null) }
    }
}

@Composable
private fun Words(r: DayReveal?, side: Dp) =
    Box(Modifier.size(side), contentAlignment = Alignment.Center) { Unveiled(r, r?.image, side) { DotOrb(DotOrbState.Shaping, MusixTheme.colors.accent, size = side * .8f, hero = true, paused = r != null) } }

/** What was unknown and what it turned out to be, in one place. */
@Composable
private fun BoxScope.Unveiled(r: DayReveal?, image: Image?, side: Dp, radius: Dp = 14.dp, unknown: @Composable () -> Unit) {
    val reduced = rememberReducedMotion()
    val k = animateFloatAsState(if (r != null) 1f else 0f, if (reduced) tween(0) else MusixSprings.of(.5f), label = "unveil")
    Box(Modifier.align(Alignment.Center).graphicsLayer { alpha = 1f - (k.value * 1.6f).coerceIn(0f, 1f); val s = 1f - .3f * k.value; scaleX = s; scaleY = s }) { unknown() }
    if (r != null) Box(Modifier.align(Alignment.Center).graphicsLayer { alpha = ((k.value - .2f) / .5f).coerceIn(0f, 1f); val s = .7f + .3f * k.value; scaleX = s; scaleY = s }) { Cover(image, r.title.orEmpty(), "", size = side, radius = radius) }
}

/** A song, and inside it another one nobody has named yet. */
@Composable
private fun Inside(q: DayQuestion, r: DayReveal?, side: Dp) {
    Row(Modifier.widthIn(max = 340.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Cover(q.cover, q.sub.orEmpty(), "", size = side, radius = 13.dp)
        DotArc(Modifier.weight(1f).height(60.dp).padding(horizontal = 2.dp))
        Box(Modifier.size(side).background(MusixTheme.colors.text.copy(alpha = .07f), RoundedCornerShape(13.dp))) {
            Unveiled(r, q.options.getOrNull(r?.right ?: -1)?.image, side, 13.dp) { DotOrb(DotOrbState.Connecting, MusixTheme.colors.accent, size = side * .84f, hero = true, paused = r != null) }
        }
    }
}

/** The one button that goes on. Its place is kept while there is nothing to go on to. */
@Composable
internal fun MainButton(text: String, shown: Boolean, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = MusixTheme.colors
    val k = animateFloatAsState(if (shown) 1f else 0f, tween(250), label = "main")
    Box(
        modifier.fillMaxWidth().height(54.dp).graphicsLayer { alpha = k.value }
            .then(if (shown) Modifier.pressable(enabled = enabled, role = Press.Card, haptic = HapticCue.Press, onClick = onClick) else Modifier)
            .background(c.text, RoundedCornerShape(27.dp)),
        contentAlignment = Alignment.Center,
    ) { Text(text, maxLines = 1, style = MusixTheme.text.body.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.bg)) }
}
