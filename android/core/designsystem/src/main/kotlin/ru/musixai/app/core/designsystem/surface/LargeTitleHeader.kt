package ru.musixai.app.core.designsystem.surface

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.gesture.Press
import ru.musixai.app.core.designsystem.gesture.pressable
import ru.musixai.app.core.designsystem.motion.RollingNumber
import ru.musixai.app.core.designsystem.text
import kotlin.math.floor

@Immutable
data class LargeTitleTab(
    val label: String,
    val count: Int? = null,
)

/**
 * «Складывающаяся шапка» (2026-11-26 library-review): a large title that folds away as the page
 * scrolls (collapse 0..1), while the tabs rise smoothly into the title's row and make room for
 * the right-hand glass action buttons. Underneath lies a soft gradient veil with no hard divider.
 *
 * [tabProgress] is a continuous float in 0f..(tabs.lastIndex) so the indicator underline tracks
 * a horizontal 3D swipe finger-for-finger and settles with the tab spring.
 */
@Composable
fun LargeTitleHeader(
    title: String,
    collapse: () -> Float,
    tabs: List<LargeTitleTab>,
    selectedTab: Int,
    tabProgress: () -> Float,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 20.dp,
    toolsWidth: Dp = 104.dp,
    chipsHeight: Dp = 0.dp,
    veilColor: Color = MusixTheme.colors.bg,
    tools: @Composable RowScope.() -> Unit = {},
    chips: (@Composable () -> Unit)? = null,
) {
    val c = MusixTheme.colors
    val density = LocalDensity.current
    val scroll = rememberScrollState()
    val lefts = remember(tabs.size) { mutableStateListOf<Float>().apply { repeat(tabs.size) { add(Float.NaN) } } }
    val rights = remember(tabs.size) { mutableStateListOf<Float>().apply { repeat(tabs.size) { add(Float.NaN) } } }

    LaunchedEffect(selectedTab, tabs.size) {
        val l = lefts.getOrNull(selectedTab) ?: Float.NaN
        val r = rights.getOrNull(selectedTab) ?: Float.NaN
        if (!l.isNaN() && !r.isNaN()) {
            val pad = with(density) { 24.dp.toPx() }
            val wantL = (l - pad).coerceAtLeast(0f)
            val wantR = r + pad
            if (wantL < scroll.value) scroll.animateScrollTo(wantL.toInt())
            else if (wantR > scroll.value + scroll.viewportSize) scroll.animateScrollTo((wantR - scroll.viewportSize).toInt().coerceAtLeast(0))
        }
    }

    Box(modifier.fillMaxWidth()) {
        // Soft gradient veil: fades in with collapse, expands with optional chips strip
        Column(
            Modifier.fillMaxWidth().graphicsLayer { alpha = collapse().coerceIn(0f, 1f) }.drawBehind {
                drawRect(
                    Brush.verticalGradient(
                        0f to veilColor,
                        0.55f to veilColor.copy(alpha = 0.94f),
                        0.82f to veilColor.copy(alpha = 0.65f),
                        1f to Color.Transparent,
                    )
                )
            }
        ) {
            Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
            Spacer(Modifier.height(74.dp + chipsHeight))
        }

        // Main header content below status bar
        Box(Modifier.fillMaxWidth().statusBarsPadding()) {
            // Row 1: Large title (fades & shrinks on scroll)
            Box(
                Modifier.padding(start = horizontalPadding, top = 4.dp).height(44.dp).graphicsLayer {
                    val f = collapse().coerceIn(0f, 1f)
                    transformOrigin = TransformOrigin(0f, 0.5f)
                    translationY = -12.dp.toPx() * f
                    val s = 1f - 0.10f * f
                    scaleX = s; scaleY = s
                    alpha = (1f - f * 1.7f).coerceIn(0f, 1f)
                },
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(title, style = MusixTheme.text.title.copy(color = c.text), maxLines = 1)
            }

            // Row 1 right: Glass action buttons (stay anchored)
            Row(
                Modifier.align(Alignment.TopEnd).padding(end = (horizontalPadding - 8.dp).coerceAtLeast(4.dp), top = 4.dp).height(44.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                content = tools,
            )

            // Row 2: Tabs — rise 48 dp into the title's row as collapse goes 0 -> 1
            val toolsPx = with(density) { toolsWidth.toPx() }
            val cVal = collapse().coerceIn(0f, 1f)
            val rightReserve = with(density) { (toolsPx * cVal).toDp() }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 52.dp - 48.dp * cVal, end = rightReserve)
                    .height(44.dp)
                    .horizontalScroll(scroll)
                    .padding(start = horizontalPadding, end = 24.dp)
                    .drawBehind {
                        if (tabs.isEmpty()) return@drawBehind
                        val p = tabProgress().coerceIn(0f, (tabs.size - 1).toFloat())
                        val i0 = floor(p).toInt().coerceIn(0, tabs.lastIndex)
                        val i1 = (i0 + 1).coerceAtMost(tabs.lastIndex)
                        val frac = p - i0
                        val l0 = lefts.getOrNull(i0) ?: Float.NaN
                        val r0 = rights.getOrNull(i0) ?: Float.NaN
                        val l1 = lefts.getOrNull(i1) ?: l0
                        val r1 = rights.getOrNull(i1) ?: r0
                        if (l0.isNaN() || r0.isNaN()) return@drawBehind
                        val l = l0 + (if (l1.isNaN()) 0f else l1 - l0) * frac
                        val r = r0 + (if (r1.isNaN()) 0f else r1 - r0) * frac
                        val h = 2.5.dp.toPx()
                        val y = size.height - 5.dp.toPx() - h
                        drawRoundRect(c.text, Offset(l, y), Size((r - l).coerceAtLeast(8f), h), CornerRadius(h / 2))
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                tabs.forEachIndexed { idx, tab ->
                    val on = idx == selectedTab
                    val color by animateColorAsState(if (on) c.text else c.textSubtle, tween(200), label = "ltab")
                    Row(
                        Modifier
                            .height(44.dp)
                            .onPlaced { coords ->
                                val x = coords.positionInParent().x
                                lefts[idx] = x
                                rights[idx] = x + coords.size.width
                            }
                            .semantics { role = Role.Tab; selected = on }
                            .pressable(role = Press.Tab) { onSelectTab(idx) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            tab.label,
                            style = MusixTheme.text.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.01).em, color = color),
                            maxLines = 1,
                        )
                        if (tab.count != null && tab.count > 0) {
                            RollingNumber(
                                value = tab.count,
                                style = MusixTheme.text.number.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = c.textSubtle),
                            )
                        }
                    }
                }
            }

            // Optional quick-jump chips strip riding directly under the tabs
            if (chips != null) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 96.dp - 48.dp * cVal)
                ) {
                    chips()
                }
            }
        }
    }
}
