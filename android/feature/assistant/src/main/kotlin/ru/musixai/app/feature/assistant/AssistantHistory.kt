package ru.musixai.app.feature.assistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import ru.musixai.app.core.data.PastAnswer
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.content.Cover
import ru.musixai.app.core.designsystem.control.TextLink
import ru.musixai.app.core.designsystem.gesture.HapticCue
import ru.musixai.app.core.designsystem.gesture.Press
import ru.musixai.app.core.designsystem.gesture.pressable
import ru.musixai.app.core.designsystem.motion.DotOrb
import ru.musixai.app.core.designsystem.text

/** What the clock of the field opens: the last answers with what is in them. */
@Composable
internal fun RecentAnswers(past: List<PastAnswer>, more: Boolean, onOpen: (PastAnswer) -> Unit, onAll: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp)) {
        HistoryHead(Modifier.padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), empty = past.isEmpty())
        past.take(RECENT).forEach { PastRow(it) { onOpen(it) } }
        if (past.size > RECENT || more) TextLink("Все ответы", onAll, Modifier.padding(start = 8.dp, top = 10.dp, bottom = 8.dp), primary = true)
    }
}

internal const val RECENT = 5

/** All of them, page by page. */
@Composable
internal fun AllAnswers(past: List<PastAnswer>, more: Boolean, onMore: () -> Unit, onOpen: (PastAnswer) -> Unit) {
    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 28.dp)) {
        item { HistoryHead(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 10.dp), empty = past.isEmpty()) }
        items(past, key = { it.turnId }) { PastRow(it) { onOpen(it) } }
        if (more) item(key = "more") { LaunchedEffect(past.size) { onMore() }; Box(Modifier.height(56.dp)) }
    }
}

@Composable
private fun HistoryHead(modifier: Modifier, empty: Boolean) {
    val c = MusixTheme.colors
    Column(modifier) {
        Text("Недавнее", style = MusixTheme.text.lead.copy(letterSpacing = (-.02).em, color = c.text))
        Text(if (empty) "Здесь появятся ответы: к любому можно будет вернуться." else "Ответы сохранены и открываются сразу.",
            Modifier.padding(top = 2.dp), style = MusixTheme.text.caption.copy(color = c.textMuted))
    }
}

@Composable
private fun PastRow(p: PastAnswer, onOpen: () -> Unit) {
    val c = MusixTheme.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).pressable(role = Press.Row, haptic = HapticCue.Press, onClick = onOpen).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(62.dp, 44.dp), contentAlignment = Alignment.CenterStart) {
            if (p.covers.isEmpty()) { val s = orbStateForIntent(p.intent); DotOrb(s, orbColorFor(s), size = 40.dp, modifier = Modifier.offset(6.dp), paused = true) }
            p.covers.take(3).withIndex().reversed().forEach { (i, img) ->
                val side = 40 - 6 * i
                Cover(img, p.title, "", Modifier.offset((17 * i).dp).alpha(if (i == 2) .8f else 1f), size = side.dp, radius = 7.dp, shadow = i < p.covers.size - 1)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(p.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MusixTheme.text.body.copy(fontWeight = FontWeight.Medium, lineHeight = 1.25.em, color = c.text))
            Text(p.whenSaid(), Modifier.padding(top = 2.dp), maxLines = 1, style = MusixTheme.text.caption.copy(color = c.textMuted))
        }
    }
}
