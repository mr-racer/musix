package ru.musixai.app.feature.catalog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.content.Cover
import ru.musixai.app.core.designsystem.content.StreamText
import ru.musixai.app.core.designsystem.control.Pill
import ru.musixai.app.core.designsystem.control.PillStyle
import ru.musixai.app.core.designsystem.text
import kotlin.random.Random

private const val STREAM_SAMPLE = "После такой медленной песни хочется остаться в том же полумраке.\n\n" +
    "**Тёплый шум** держит то же дыхание: плёночные гитары и голос почти шёпотом, *без единого резкого удара*.\n[[1]]\n\n" +
    "А дальше можно чуть прибавить света:\n\n> и город гаснет, как экран\n\n" +
    "**Озеро** спродюсировал тот же человек, и это слышно по барабанам. [[2]]"

/** «Проявка»: the answer arrives as the model sends it (a chunk every 150 ms) and comes into focus. */
@Composable
internal fun StreamTextDemo() {
    val c = MusixTheme.colors
    var run by remember { mutableIntStateOf(0) }
    var shown by remember(run) { mutableStateOf("") }
    var done by remember(run) { mutableStateOf(false) }
    LaunchedEffect(run) {
        var i = 0
        delay(400)
        while (i < STREAM_SAMPLE.length) {
            delay(150)
            i = minOf(STREAM_SAMPLE.length, i + Random.nextInt(8, 34))
            shown = STREAM_SAMPLE.take(i)
        }
        done = true
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        key(run) {
            StreamText(shown, MusixTheme.text.reading.copy(fontSize = 15.sp, lineHeight = 1.6.em, color = c.text),
                live = true, streaming = !done, slots = 2) { n, fresh ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val (t, a) = if (n == 1) "Тёплый шум" to "Озеро" else "Озеро" to "Тёплый шум"
                    Cover(null, t, a, size = 48.dp, radius = 10.dp, develop = fresh)
                    Column { Text(t, style = MusixTheme.text.body.copy(fontWeight = FontWeight.SemiBold, color = c.text)); Text(a, style = MusixTheme.text.caption.copy(color = c.textMuted)) }
                }
            }
        }
        Pill("Ещё раз", { run++ }, style = PillStyle.Soft, modifier = Modifier.padding(top = 4.dp))
    }
}
