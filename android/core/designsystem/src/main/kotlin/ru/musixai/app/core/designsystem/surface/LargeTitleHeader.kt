package ru.musixai.app.core.designsystem.surface

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import ru.musixai.app.core.designsystem.MusixIcons
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.gesture.Press
import ru.musixai.app.core.designsystem.gesture.pressable
import ru.musixai.app.core.designsystem.motion.RollingNumber
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.text
import kotlin.math.abs
import kotlin.math.floor

@Immutable
data class LargeTitleTab(
    val label: String,
    val count: Int? = null,
)

private fun smoothstep(x: Float): Float {
    val t = x.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * Adaptive folding large-title header (library-review):
 * - At rest (`collapse == 0`): large title on row 1, full tab strip on row 2 with sliding underline
 *   and soft horizontal edge fades (never hard-clipping labels).
 * - On scroll (`collapse -> 1`): critically-damped smooth fold; the large title gently dissolves
 *   upward and the multi-tab strip adapts cleanly into a single focused active-tab trigger with
 *   a 4-dot capsule indicator — preventing clipped neighbor labels beside the right-hand glass tools.
 * - Tapping the collapsed active-tab trigger unfolds the full tab strip in place (auto-closing on
 *   tab selection or resumed scroll).
 * - Horizontal 3D tab swipes continuously cross-glide the collapsed title and morph the dot indicator.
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
    isScrolling: Boolean = false,
    tools: @Composable RowScope.() -> Unit = {},
    chips: (@Composable () -> Unit)? = null,
) {
    val c = MusixTheme.colors
    val dark = MusixTheme.isDark
    val reduced = rememberReducedMotion()
    val density = LocalDensity.current
    val scroll = rememberScrollState()
    val lefts = remember(tabs.size) { mutableStateListOf<Float>().apply { repeat(tabs.size) { add(Float.NaN) } } }
    val rights = remember(tabs.size) { mutableStateListOf<Float>().apply { repeat(tabs.size) { add(Float.NaN) } } }

    // Peek mode: tapping the collapsed active-tab title temporarily unfolds the full tab strip
    var tabsPeek by remember { mutableStateOf(false) }
    val rawCollapse = collapse().coerceIn(0f, 1f)

    // Auto-close peek when scrolling resumes or returning to top
    LaunchedEffect(isScrolling, rawCollapse < 0.15f) {
        if (isScrolling || rawCollapse < 0.15f) tabsPeek = false
    }

    // Critically-damped smooth follow: responsive during slow drag, luxuriously graceful on flicks & tab jumps
    val smoothCollapse by animateFloatAsState(
        targetValue = rawCollapse,
        animationSpec = if (reduced) tween(0) else spring(dampingRatio = 1f, stiffness = 320f),
        label = "header_collapse",
    )
    val peekProgress by animateFloatAsState(
        targetValue = if (tabsPeek) 1f else 0f,
        animationSpec = if (reduced) tween(0) else spring(dampingRatio = 0.92f, stiffness = 380f),
        label = "header_peek",
    )

    // Keep selected tab centered in the horizontal strip when expanded
    LaunchedEffect(selectedTab, tabs.size, tabsPeek) {
        val l = lefts.getOrNull(selectedTab) ?: Float.NaN
        val r = rights.getOrNull(selectedTab) ?: Float.NaN
        if (!l.isNaN() && !r.isNaN() && scroll.viewportSize > 0) {
            val pad = with(density) { 24.dp.toPx() }
            val wantL = (l - pad).coerceAtLeast(0f)
            val wantR = r + pad
            if (wantL < scroll.value) scroll.animateScrollTo(wantL.toInt())
            else if (wantR > scroll.value + scroll.viewportSize) {
                scroll.animateScrollTo((wantR - scroll.viewportSize).toInt().coerceAtLeast(0))
            }
        }
    }

    // Effective vertical fold for chips & veil: when peek is open, make room for the unfolded tab row
    val effectiveFold = (smoothCollapse * (1f - peekProgress)).coerceIn(0f, 1f)
    val hasChips = chips != null && chipsHeight > 0.dp

    Box(modifier.fillMaxWidth()) {
        // Stronger, extended gradient veil so tabs & group chips remain crisp over scrolling covers (especially light theme)
        val veilExtra = 46.dp * peekProgress
        Column(
            Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val baseVeil = if (hasChips) 0.55f + 0.45f * smoothstep(smoothCollapse) else smoothstep(smoothCollapse)
                    alpha = maxOf(baseVeil, peekProgress)
                }
                .drawBehind {
                    val midStop = if (dark) 0.74f else 0.78f
                    val midAlpha = if (dark) 0.96f else 0.985f
                    val tailAlpha = if (dark) 0.78f else 0.86f
                    drawRect(
                        Brush.verticalGradient(
                            0f to veilColor,
                            midStop to veilColor.copy(alpha = midAlpha),
                            0.90f to veilColor.copy(alpha = tailAlpha),
                            1f to Color.Transparent,
                        )
                    )
                }
        ) {
            Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
            Spacer(Modifier.height(64.dp + chipsHeight + 28.dp + veilExtra))
        }

        // Main header content below status bar
        Box(Modifier.fillMaxWidth().statusBarsPadding()) {
            // Row 1 left (expanded): Large title "Библиотека" — gracefully lifts, shrinks, and dissolves
            Box(
                Modifier
                    .padding(start = horizontalPadding, top = 4.dp)
                    .height(44.dp)
                    .graphicsLayer {
                        val f = smoothCollapse
                        val eased = smoothstep(f)
                        transformOrigin = TransformOrigin(0f, 0.5f)
                        translationY = -18.dp.toPx() * eased
                        val s = 1f - 0.12f * eased
                        scaleX = s
                        scaleY = s
                        alpha = 1f - smoothstep((f / 0.78f).coerceIn(0f, 1f))
                    },
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(title, style = MusixTheme.text.title.copy(color = c.text), maxLines = 1)
            }

            // Row 1 left (collapsed): Single focused active-tab switcher (never clips neighbor tabs!)
            val collapsedVisible = smoothCollapse > 0.25f
            if (collapsedVisible && tabs.isNotEmpty()) {
                val collapsedAlpha = smoothstep(((smoothCollapse - 0.35f) / 0.52f).coerceIn(0f, 1f))
                Column(
                    Modifier
                        .padding(start = horizontalPadding, end = toolsWidth + 8.dp, top = 4.dp)
                        .height(44.dp)
                        .graphicsLayer {
                            alpha = collapsedAlpha
                            translationY = (1f - collapsedAlpha) * 10.dp.toPx()
                        }
                        .pressable(role = Press.Tab) {
                            tabsPeek = !tabsPeek
                        },
                    verticalArrangement = Arrangement.Center,
                ) {
                    // Cross-gliding active tab label synchronized 1:1 with horizontal 3D swipe progress
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                        val p = tabProgress().coerceIn(0f, (tabs.size - 1).toFloat())
                        val i0 = floor(p).toInt().coerceIn(0, tabs.lastIndex)
                        val i1 = (i0 + 1).coerceAtMost(tabs.lastIndex)
                        val frac = p - i0

                        @Composable
                        fun CollapsedLabel(idx: Int, labelAlpha: Float, shiftDp: Dp) {
                            val t = tabs[idx]
                            Row(
                                Modifier.graphicsLayer {
                                    alpha = labelAlpha
                                    translationX = shiftDp.toPx()
                                },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    t.label,
                                    style = MusixTheme.text.body.copy(
                                        fontSize = 19.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = (-0.02).em,
                                        color = c.text,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (t.count != null && t.count > 0) {
                                    RollingNumber(
                                        value = t.count,
                                        style = MusixTheme.text.number.copy(
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = c.textSubtle,
                                        ),
                                    )
                                }
                                Icon(
                                    MusixIcons.ChevronDown,
                                    contentDescription = if (tabsPeek) "Свернуть вкладки" else "Показать вкладки",
                                    modifier = Modifier
                                        .size(14.dp)
                                        .graphicsLayer { rotationZ = 180f * peekProgress },
                                    tint = c.textSubtle,
                                )
                            }
                        }

                        if (frac < 0.001f || i0 == i1) {
                            CollapsedLabel(i0, 1f, 0.dp)
                        } else {
                            CollapsedLabel(i0, (1f - frac * 1.4f).coerceIn(0f, 1f), (-18f * frac).dp)
                            CollapsedLabel(i1, ((frac - 0.15f) / 0.85f).coerceIn(0f, 1f), (18f * (1f - frac)).dp)
                        }
                    }

                    // Minimal 4-dot capsule page indicator tracking tabProgress smoothly
                    if (tabs.size > 1) {
                        Spacer(Modifier.height(3.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val p = tabProgress().coerceIn(0f, (tabs.size - 1).toFloat())
                            tabs.indices.forEach { idx ->
                                val prox = (1f - abs(p - idx)).coerceIn(0f, 1f)
                                val dotW = 4.dp + 10.dp * prox
                                val dotAlpha = 0.22f + 0.78f * prox
                                Box(
                                    Modifier
                                        .height(3.dp)
                                        .width(dotW)
                                        .clip(CircleShape)
                                        .background(c.text.copy(alpha = dotAlpha))
                                )
                            }
                        }
                    }
                }
            }

            // Row 1 right: Glass action buttons (always anchored)
            Row(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = (horizontalPadding - 8.dp).coerceAtLeast(4.dp), top = 4.dp)
                    .height(44.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                content = tools,
            )

            // Row 2: Full horizontal tab strip (visible when expanded OR when peek-toggled open)
            val stripAlpha = maxOf(
                1f - smoothstep((smoothCollapse / 0.65f).coerceIn(0f, 1f)),
                peekProgress,
            )
            val stripInteractive = stripAlpha > 0.25f
            if (stripAlpha > 0.01f) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 52.dp)
                        .height(44.dp)
                        .graphicsLayer {
                            alpha = stripAlpha
                            val lift = if (peekProgress > 0.01f) {
                                (1f - peekProgress) * -10.dp.toPx()
                            } else {
                                -22.dp.toPx() * smoothstep(smoothCollapse)
                            }
                            translationY = lift
                            compositingStrategy = CompositingStrategy.Offscreen
                        }
                        .drawWithContent {
                            drawContent()
                            // Soft alpha edge masks when overflowing so tab names never hard-clip
                            val fadeW = 24.dp.toPx()
                            if (scroll.canScrollBackward) {
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        0f to Color.Transparent,
                                        1f to Color.Black,
                                        startX = 0f,
                                        endX = fadeW,
                                    ),
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                            if (scroll.canScrollForward) {
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        0f to Color.Black,
                                        1f to Color.Transparent,
                                        startX = size.width - fadeW,
                                        endX = size.width,
                                    ),
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                        }
                        .horizontalScroll(scroll)
                        .padding(start = horizontalPadding, end = horizontalPadding)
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
                    horizontalArrangement = Arrangement.spacedBy(17.dp),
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
                                .then(
                                    if (stripInteractive) {
                                        Modifier.pressable(role = Press.Tab) {
                                            tabsPeek = false
                                            onSelectTab(idx)
                                        }
                                    } else Modifier
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                tab.label,
                                style = MusixTheme.text.body.copy(
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = (-0.012).em,
                                    color = color,
                                ),
                                maxLines = 1,
                            )
                            if (tab.count != null && tab.count > 0) {
                                RollingNumber(
                                    value = tab.count,
                                    style = MusixTheme.text.number.copy(
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = c.textSubtle,
                                    ),
                                )
                            }
                        }
                    }
                }
            }

            // Optional quick-jump chips strip riding smoothly in GPU draw phase (zero relayout per frame)
            if (chips != null) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 96.dp)
                        .graphicsLayer {
                            translationY = -44.dp.toPx() * smoothstep(effectiveFold)
                        }
                ) {
                    chips()
                }
            }
        }
    }
}
