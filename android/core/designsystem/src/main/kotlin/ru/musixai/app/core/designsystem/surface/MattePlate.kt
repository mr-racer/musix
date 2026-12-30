package ru.musixai.app.core.designsystem.surface

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.gesture.HapticCue
import ru.musixai.app.core.designsystem.gesture.Press
import ru.musixai.app.core.designsystem.gesture.pressable

/** The soft lift of a glass plate: deep on the dark theme, a violet haze (never a black contour — the
 *  owner, 2026-12-30) on the light one. */
fun Modifier.plateLift(shape: RoundedCornerShape, dark: Boolean): Modifier = dropShadow(
    shape,
    if (dark) Shadow(radius = 24.dp, color = Color(0x33000000), offset = DpOffset(0.dp, 4.dp))
    else Shadow(radius = 22.dp, color = Color(0x24564A8C), offset = DpOffset(0.dp, 6.dp)),
)

/**
 * «Матовая плита»: the app's matte glass ([GlassTone.Plate]) over a picture of its own — an artist, a cover,
 * a large orb — which it blurs and bends at the rim. The plate carries its ground with it, so moving or
 * fading it never switches the glass off, and it reads the same over any page. [tint] is a glow in the
 * upper right corner, for a plate whose picture is only light. Whole and touchable: gives to 0.96.
 */
@Composable
fun MattePlate(
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    radius: Dp = 26.dp,
    tint: Color = Color.Transparent,
    haptic: HapticCue? = null,
    press: Press = Press.Chip,
    under: @Composable BoxScope.() -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    val c = MusixTheme.colors
    val shape = RoundedCornerShape(radius)
    val source = rememberGlassSource()
    Box(modifier.then(if (onClick != null) Modifier.pressable(role = press, haptic = haptic, onClick = onClick) else Modifier).plateLift(shape, MusixTheme.isDark)) {
        Box(
            Modifier.matchParentSize().clip(shape).glassSource(source).background(c.bg).drawBehind {
                if (tint.alpha > 0f) {
                    val r = 95.dp.toPx()
                    val at = Offset(size.width + 6.dp.toPx() - r, r - 20.dp.toPx())
                    drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = tint.alpha * .6f), tint.copy(alpha = 0f)), at, r), r, at)
                }
            },
            content = under,
        )
        Box(Modifier.matchParentSize().liquidGlass(shape, GlassTone.Plate, shadow = false, source = source))
        content()
    }
}
