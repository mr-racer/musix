package ru.musixai.app.core.designsystem.surface

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.gesture.Press
import ru.musixai.app.core.designsystem.gesture.pressable
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.text
import kotlin.math.abs

private fun smoothstep(x: Float): Float { val t = x.coerceIn(0f, 1f); return t * t * (3f - 2f * t) }
private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

/** The header's row under the status bar: the first content line starts below it. */
val LargeTitleHeight = 50.dp

private const val FOLDED = 0.74f
private const val ASIDE = 0.56f
private const val ASIDE_ALPHA = 0.46f

/** Where the names stand at one moment: each name's x and scale, and how far the strip has run. */
internal class TitleSpread(val x: FloatArray, val scale: FloatArray, val near: FloatArray, val scroll: Float, val over: Float)

/**
 * The strip's geometry from the names' own widths (at scale 1): the name [progress] stands on is the
 * large title, the others wait beside it, small; between two names both sizes follow the finger. The
 * strip runs with the section, so the last name is never cut off by the tools.
 */
internal fun titleSpread(widths: IntArray, progress: Float, collapse: Float, viewport: Float, pad: Float, gap: Float): TitleSpread {
    val n = widths.size
    val p = progress.coerceIn(0f, (n - 1).coerceAtLeast(0).toFloat())
    val big = mix(1f, FOLDED, collapse.coerceIn(0f, 1f))
    val near = FloatArray(n) { (1f - abs(p - it)).coerceIn(0f, 1f) }
    val scale = FloatArray(n) { mix(ASIDE, big, near[it]) }
    val x = FloatArray(n)
    var at = pad
    for (i in 0 until n) { x[i] = at; at += widths[i] * scale[i] + gap }
    val over = (at - gap + pad - viewport).coerceAtLeast(0f)
    return TitleSpread(x, scale, near, if (n > 1) over * p / (n - 1) else 0f, over)
}

/**
 * «Имена разделов» (the library, 2026-12-26; it replaces the title «Библиотека» over a row of tabs — two
 * rows one under another were too dense, the owner): the sections' names are the large title. The one that
 * is open is large, the others small beside it; a swipe between sections moves size and place with the
 * finger ([progress]), a tap goes there. Scrolled ([collapse] → 1), the title gets smaller in its place
 * and a veil of the page's colour comes under it. Everything moves in the placement and the draw phase.
 */
@Composable
fun LargeTitleHeader(
    titles: List<String>,
    selected: Int,
    progress: () -> Float,
    collapse: () -> Float,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 20.dp,
    toolsWidth: Dp = 108.dp,
    veilColor: Color = MusixTheme.colors.bg,
    tools: @Composable RowScope.() -> Unit = {},
) {
    val c = MusixTheme.colors
    val reduced = rememberReducedMotion()
    val fold by animateFloatAsState(
        collapse().coerceIn(0f, 1f),
        if (reduced) tween(0) else spring(dampingRatio = 1f, stiffness = 320f), label = "header_collapse",
    )
    var widths by remember(titles) { mutableStateOf(IntArray(0)) }

    Box(modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().graphicsLayer { alpha = smoothstep(fold) }.drawBehind {
                // A fixed header can opt out of the scroll veil, including the middle stops.
                if (veilColor.alpha == 0f) return@drawBehind
                drawRect(Brush.verticalGradient(0f to veilColor, 0.62f to veilColor.copy(alpha = 0.95f), 0.82f to veilColor.copy(alpha = 0.7f), 1f to Color.Transparent))
            },
        ) {
            Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
            Spacer(Modifier.height(LargeTitleHeight + 24.dp))
        }
        Box(Modifier.fillMaxWidth().statusBarsPadding()) {
            Layout(
                modifier = Modifier.padding(end = toolsWidth).fillMaxWidth().height(LargeTitleHeight)
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        if (widths.isEmpty()) return@drawWithContent
                        val s = titleSpread(widths, progress(), fold, size.width, horizontalPadding.toPx(), 17.dp.toPx())
                        val left = minOf(24.dp.toPx(), s.scroll)
                        val right = minOf(30.dp.toPx(), s.over - s.scroll)
                        if (left > 0.5f) drawRect(Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black, startX = 0f, endX = left), blendMode = BlendMode.DstIn)
                        if (right > 0.5f) drawRect(Brush.horizontalGradient(0f to Color.Black, 1f to Color.Transparent, startX = size.width - right, endX = size.width), blendMode = BlendMode.DstIn)
                    }
                    .clipToBounds(),
                content = {
                    titles.forEachIndexed { i, t ->
                        Text(
                            t,
                            Modifier.semantics { role = Role.Tab; this.selected = i == selected }
                                .pressable(role = Press.Tab) { onSelect(i) }
                                .height(44.dp).wrapContentHeight(Alignment.CenterVertically),
                            maxLines = 1, softWrap = false,
                            style = MusixTheme.text.title.copy(fontSize = 31.sp, color = c.text),
                        )
                    }
                },
            ) { measurables, constraints ->
                val names = measurables.map { it.measure(Constraints()) }
                val baselines = FloatArray(names.size) { i -> names[i][FirstBaseline].let { if (it == AlignmentLine.Unspecified) 0.7f else it / names[i].height.toFloat() } }
                val w = IntArray(names.size) { names[it].width }
                if (!w.contentEquals(widths)) widths = w
                layout(constraints.maxWidth, constraints.maxHeight) {
                    val s = titleSpread(w, progress(), fold, constraints.maxWidth.toFloat(), horizontalPadding.toPx(), 17.dp.toPx())
                    names.forEachIndexed { i, p ->
                        p.placeWithLayer(0, 4.dp.roundToPx()) {
                            // the names share a baseline whatever their size
                            transformOrigin = TransformOrigin(0f, baselines[i])
                            translationX = s.x[i] - s.scroll
                            scaleX = s.scale[i]; scaleY = s.scale[i]
                            alpha = mix(ASIDE_ALPHA, 1f, s.near[i])
                        }
                    }
                }
            }
            Row(
                Modifier.align(Alignment.TopEnd).padding(end = (horizontalPadding - 8.dp).coerceAtLeast(4.dp), top = 4.dp).height(44.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                content = tools,
            )
        }
    }
}
