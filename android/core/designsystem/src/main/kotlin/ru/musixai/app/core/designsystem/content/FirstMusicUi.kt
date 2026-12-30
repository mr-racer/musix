package ru.musixai.app.core.designsystem.content

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.musixai.app.core.designsystem.MusixIcons
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.control.RoundButton
import ru.musixai.app.core.designsystem.gesture.HapticCue
import ru.musixai.app.core.designsystem.gesture.Press
import ru.musixai.app.core.designsystem.gesture.pressable
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.motion.rise
import ru.musixai.app.core.designsystem.surface.GlassScene
import ru.musixai.app.core.designsystem.surface.glassInk
import ru.musixai.app.core.designsystem.surface.liquidGlass
import ru.musixai.app.core.designsystem.text

/** A stationary record in the corner. Glass samples only this picture, never fields or list items. */
@Composable
fun MusicPage(content: @Composable BoxScope.() -> Unit) {
    val c = MusixTheme.colors
    val reduced = rememberReducedMotion()
    GlassScene(Modifier.fillMaxSize(), background = {
        Box(Modifier.matchParentSize().background(c.bg).drawWithCache {
            val r = minOf(size.width * .57f, 245.dp.toPx(), size.height * .32f)
            val center = Offset(size.width + r * .08f, -r * .02f)
            val gloss = Brush.sweepGradient(listOf(.025f, .05f, .015f, .10f, .02f, .055f, .025f)
                .map { c.text.copy(alpha = it) }, center)
            val groove = Stroke(.55.dp.toPx())
            onDrawBehind {
                drawCircle(gloss, r, center)
                for (i in 12..38) drawCircle(c.text.copy(alpha = if (i % 7 == 0) .07f else .035f),
                    r * i / 39f, center, style = groove)
                drawCircle(c.bg, r * .30f, center)
                drawCircle(c.text.copy(alpha = .05f), r * .30f, center)
            }
        })
    }) {
        Box(Modifier.align(Alignment.TopCenter).widthIn(max = 520.dp).fillMaxSize()
            .safeDrawingPadding().imePadding()
            .then(if (reduced) Modifier else Modifier.rise(distance = 8.dp, durationMs = 240)), content = content)
    }
}

@Composable
fun MusicBar(onBack: (() -> Unit)? = null, trailing: @Composable () -> Unit = {}) {
    val c = MusixTheme.colors
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack == null) {
            Icon(MusixIcons.MusixLogo, null, Modifier.size(28.dp), tint = c.text)
            Spacer(Modifier.width(6.dp))
            Text("MusiX", style = MusixTheme.text.lead, color = c.text)
        } else RoundButton(MusixIcons.ChevronLeft, "Назад", onBack)
        Spacer(Modifier.weight(1f))
        trailing()
    }
}

@Composable
fun MusicAction(label: String, onClick: () -> Unit, enabled: Boolean = true, busy: Boolean = false,
                haptic: HapticCue? = null) {
    val ink = glassInk()
    val reduced = rememberReducedMotion()
    Row(Modifier.fillMaxWidth().alpha(if (enabled || busy) 1f else .52f)
        .semantics { role = Role.Button }.pressable(enabled && !busy, Press.Chip, haptic, onClick)
        .liquidGlass(CircleShape).heightIn(min = 56.dp).padding(start = 22.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MusixTheme.text.lead, color = ink)
        Box(Modifier.size(40.dp).background(ink, CircleShape), contentAlignment = Alignment.Center) {
            val contrast = MusixTheme.colors.bg
            if (busy && !reduced) Spinner(18.dp, contrast)
            else Icon(MusixIcons.ArrowUp, null, Modifier.size(22.dp).rotate(90f), tint = contrast)
        }
    }
}

@Composable
fun MusicError(message: String) {
    Text(message, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        style = MusixTheme.text.body, color = MusixTheme.colors.red)
}

/** The fill only redraws between measured counts. A missing total has no percentage. */
@Composable
fun MusicProgress(title: String, hint: String, done: Int = 0, total: Int = 0) {
    val c = MusixTheme.colors
    val reduced = rememberReducedMotion()
    val value = done.coerceIn(0, total.coerceAtLeast(0))
    val target = value.toFloat() / total.coerceAtLeast(1)
    val fill by animateFloatAsState(target, tween(if (reduced) 0 else 240), label = "library progress")
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (total <= 0 && !reduced) Spinner(18.dp, c.text)
            Text(title, style = if (total > 0) MusixTheme.text.lead else MusixTheme.text.heading, color = c.text)
        }
        if (total > 0) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("$value", style = MusixTheme.text.title.copy(fontSize = 42.sp), color = c.text)
                Text("из $total", Modifier.padding(bottom = 4.dp), style = MusixTheme.text.lead, color = c.textMuted)
            }
            Canvas(Modifier.fillMaxWidth().height(5.dp).semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(target, 0f..1f)
                stateDescription = "$value из $total"
            }) {
                val radius = CornerRadius(size.height / 2)
                drawRoundRect(c.text.copy(alpha = .12f), cornerRadius = radius)
                drawRoundRect(c.text, size = size.copy(width = size.width * fill), cornerRadius = radius)
            }
        }
        Text(hint, style = MusixTheme.text.body, color = c.textMuted)
    }
}
