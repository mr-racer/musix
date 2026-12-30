package ru.musixai.app.core.designsystem.control

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.LayerBackdrop
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.gesture.HapticCue
import ru.musixai.app.core.designsystem.gesture.Press
import ru.musixai.app.core.designsystem.gesture.pressable
import ru.musixai.app.core.designsystem.motion.Arrive
import ru.musixai.app.core.designsystem.motion.popIn
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.surface.GlassTone
import ru.musixai.app.core.designsystem.surface.glassInk
import ru.musixai.app.core.designsystem.surface.liquidGlass
import ru.musixai.app.core.designsystem.text

/**
 * «Стеклянное действие»: the small companion of [GlassPlayButton] on the same row — a capsule with an icon
 * and a word («Другие»), or a circle with the icon alone (a plus) when [label] is null; [description] then
 * says it aloud. [turns] turns the icon once more each time it grows (a refresh); a change of [icon] pops.
 */
@Composable
fun GlassAction(
    icon: ImageVector,
    onClick: () -> Unit,
    source: LayerBackdrop?,
    modifier: Modifier = Modifier,
    label: String? = null,
    description: String? = label,
    size: Dp = 44.dp,
    turns: Int = 0,
    enabled: Boolean = true,
) {
    val reduced = rememberReducedMotion()
    val turn by animateFloatAsState(turns * 360f, if (reduced) tween(0) else tween(620, easing = Arrive), label = "turn")
    val ink = glassInk()
    Row(
        modifier.height(size).widthIn(min = size)
            .semantics { role = Role.Button; if (description != null) contentDescription = description }
            .pressable(enabled = enabled, role = if (label == null) Press.Icon else Press.Chip, haptic = HapticCue.Press, onClick = onClick)
            .liquidGlass(RoundedCornerShape(size / 2), GlassTone.Chip, shadow = false, source = source)
            .padding(horizontal = if (label == null) 0.dp else 16.dp)
            .graphicsLayer { alpha = if (enabled) 1f else .5f },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.popIn(icon).size(18.dp).graphicsLayer { rotationZ = turn }, tint = ink)
        if (label != null) Text(label, Modifier.padding(start = 8.dp), maxLines = 1, softWrap = false,
            style = MusixTheme.text.label.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = ink))
    }
}
