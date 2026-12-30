package ru.musixai.app.core.designsystem.control

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.LayerBackdrop
import ru.musixai.app.core.designsystem.MusixIcons
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.gesture.HapticCue
import ru.musixai.app.core.designsystem.gesture.Press
import ru.musixai.app.core.designsystem.gesture.pressable
import ru.musixai.app.core.designsystem.motion.MusixSprings
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.surface.GlassTone
import ru.musixai.app.core.designsystem.surface.glassInk
import ru.musixai.app.core.designsystem.surface.liquidGlass
import ru.musixai.app.core.designsystem.text

val AskFieldHeight = 56.dp

/**
 * «Стеклянное поле запроса»: one line on matte glass with one round button at its end. While the field is
 * empty the button is [idleIcon] (the clock of the past questions; none — the button rests), with the first
 * letter it turns into «send»: the same button, so nothing appears beside the text. [lead] (dp, read as it
 * lays out) makes room at the start for what sits in the field — a docked orb.
 */
@Composable
fun GlassAskField(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    placeholder: String,
    source: LayerBackdrop?,
    modifier: Modifier = Modifier,
    idleIcon: ImageVector? = null,
    idleDescription: String? = null,
    onIdle: () -> Unit = {},
    lead: () -> Float = { 0f },
    enabled: Boolean = true,
    focus: FocusRequester? = null,
    onFocus: (Boolean) -> Unit = {},
) {
    val ink = glassInk()
    val soft = glassInk(soft = true)
    val style = MusixTheme.text.body.copy(fontSize = 16.sp, color = ink)
    Row(
        modifier.fillMaxWidth().height(AskFieldHeight)
            .liquidGlass(RoundedCornerShape(28.dp), GlassTone.Deep, shadow = false, source = source)
            .padding(end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.weight(1f).fillMaxHeight().layout { m, c ->
                val x = (20.dp + lead().dp).roundToPx()
                val p = m.measure(c.offset(horizontal = -x))
                layout(p.width + x, p.height) { p.place(x, 0) }
            },
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty()) Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis, style = style.copy(color = soft))
            BasicTextField(
                value, onValueChange,
                Modifier.fillMaxWidth().then(if (focus != null) Modifier.focusRequester(focus) else Modifier).onFocusChanged { onFocus(it.isFocused) },
                enabled = enabled, singleLine = true, textStyle = style, cursorBrush = SolidColor(MusixTheme.colors.accent),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (value.isNotBlank()) onSend() }),
                decorationBox = { inner -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) { inner() } },
            )
        }
        val sends = value.isNotBlank()
        val reduced = rememberReducedMotion()
        val k by animateFloatAsState(if (sends) 1f else 0f, if (reduced) tween(0) else MusixSprings.of(.34f, .72f), label = "send")
        Box(
            Modifier.size(44.dp)
                .semantics { role = Role.Button; (if (sends) "Отправить" else idleDescription)?.let { contentDescription = it } }
                .pressable(enabled = enabled && (sends || idleIcon != null), role = Press.Icon, haptic = HapticCue.Press) { if (sends) onSend() else onIdle() },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = (k * 2f).coerceIn(0f, 1f); val s = .4f + .6f * k; scaleX = s; scaleY = s }.background(ink, CircleShape))
            if (idleIcon != null) Icon(idleIcon, null, Modifier.size(21.dp).graphicsLayer { alpha = (1f - k * 2f).coerceIn(0f, 1f); rotationZ = -70f * k; val s = 1f - .4f * k; scaleX = s; scaleY = s }, tint = ink)
            Icon(MusixIcons.ArrowUp, null, Modifier.size(20.dp).graphicsLayer { alpha = (k * 2f - 1f).coerceIn(0f, 1f); translationY = 12.dp.toPx() * (1f - k); val s = .6f + .4f * k; scaleX = s; scaleY = s }, tint = MusixTheme.colors.bg)
        }
    }
}
