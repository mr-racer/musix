package ru.musixai.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.gesture.HapticCue
import ru.musixai.app.core.designsystem.gesture.LocalMusixHaptics
import ru.musixai.app.core.designsystem.gesture.Press
import ru.musixai.app.core.designsystem.gesture.pressable
import ru.musixai.app.core.designsystem.motion.DotOrb
import ru.musixai.app.core.designsystem.motion.DotOrbState
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.surface.GlassTone
import ru.musixai.app.core.designsystem.surface.glassInk
import ru.musixai.app.core.designsystem.surface.liquidGlass
import ru.musixai.app.feature.player.MiniPlayerMonolithCore
import ru.musixai.app.feature.player.MonolithPlayerHeight
import ru.musixai.app.feature.player.monolithCoverDock
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private data class NavSlot(val dest: Any, val label: String)

/** Three icon-only modes: «Игра» (QuizDest) stays in NavHost for future refactoring, off the bar. */
private val NAV_SLOTS = listOf(
    NavSlot(HomeDest, "Главная"),
    NavSlot(AssistantDest, "Ассистент"),
    NavSlot(LibraryDest, "Библиотека"),
)

internal val MonolithSideMargin = 12.dp
internal val MonolithBottomMargin = 6.dp
internal val MonolithBezel = 5.dp
internal val MonolithNavGap = 4.dp
internal val MonolithNavDockedHeight = 47.dp
internal val MonolithNavStandaloneHeight = 52.dp
private val StandalonePillWidth = 286.dp
private val OuterRadius = 28.dp

/** Target height of the monolith body (excluding outer margins & system nav bar). */
internal fun monolithBodyHeight(hasTrack: Boolean, tucked: Boolean): Dp = when {
    hasTrack && tucked -> MonolithBezel * 2 + MonolithPlayerHeight
    hasTrack -> MonolithBezel * 2 + MonolithPlayerHeight + MonolithNavGap + MonolithNavDockedHeight
    tucked -> 0.dp
    else -> MonolithBezel * 2 + MonolithNavStandaloneHeight
}

/**
 * Floating Liquid Glass Monolith:
 * - Outer matte Kyant [GlassTone.Deep] surface refracting the live screen underneath (ensuring legible song text).
 * - Open mini-player row on top (no nested box-in-box, always active while a track exists).
 * - Ultra-thin icon-only selector rail below, where the active pill is a genuine transparent
 *   [GlassTone.Chip] `liquidGlass` window gliding on FluidHighlight dual springs, tucking away on downward scroll.
 */
@Composable
fun BottomMonolith(
    tab: kotlin.reflect.KClass<*>?,
    hasTrack: Boolean,
    tucked: Boolean,
    assistantBusy: Boolean,
    assistantReady: Boolean,
    orbSpeed: Float,
    orbPaused: Boolean,
    onOpenPlayer: () -> Unit,
    onNav: (Any) -> Unit,
    onDockChanged: (Rect) -> Unit,
    modifier: Modifier = Modifier,
    libraryNew: Boolean = false,
) {
    val reduced = rememberReducedMotion()
    val density = LocalDensity.current

    val expandFrac by animateFloatAsState(
        targetValue = if (hasTrack) 1f else 0f,
        animationSpec = if (reduced) tween(120) else spring(dampingRatio = 0.84f, stiffness = 380f),
        label = "monolithExpand",
    )
    val tuckFrac by animateFloatAsState(
        targetValue = if (tucked) 1f else 0f,
        animationSpec = if (reduced) tween(140) else spring(dampingRatio = 0.88f, stiffness = 460f),
        label = "monolithTuck",
    )

    val outerShape = RoundedCornerShape(OuterRadius)

    // Full-width anchor box: gives CoverFlight a stable cold-start dock rect even before expansion
    Box(
        modifier
            .fillMaxWidth()
            .padding(horizontal = MonolithSideMargin)
            .widthIn(max = 460.dp)
            .onGloballyPositioned { coords ->
                val bounds = coords.boundsInRoot()
                val bezelPx = with(density) { MonolithBezel.toPx() }
                val navReservePx = with(density) {
                    (MonolithNavGap + MonolithNavDockedHeight).toPx() * (1f - if (tucked) 1f else 0f)
                }
                onDockChanged(monolithCoverDock(bounds.left, bounds.bottom, bezelPx, navReservePx, density))
            },
        contentAlignment = Alignment.BottomCenter,
    ) {
        // Standalone pill (when no track plays) slides gently down on scroll-tuck; with a track, the outer
        // monolith stays anchored so the mini-player remains 100% active while only the lower rail folds in.
        val standaloneHide = (1f - expandFrac) * tuckFrac

        Column(
            Modifier
                .layout { measurable, constraints ->
                    val minW = StandalonePillWidth.roundToPx().coerceAtMost(constraints.maxWidth)
                    val targetW = (minW + (constraints.maxWidth - minW) * expandFrac).roundToInt()
                        .coerceIn(0, constraints.maxWidth)
                    val placeable = measurable.measure(
                        Constraints(
                            minWidth = targetW,
                            maxWidth = targetW,
                            minHeight = 0,
                            maxHeight = constraints.maxHeight,
                        ),
                    )
                    layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
                }
                .liquidGlass(
                    shape = { outerShape },
                    tone = GlassTone.Deep,
                    shadow = true,
                    layerBlock = {
                        if (standaloneHide > 0.001f) {
                            translationY = standaloneHide * 74.dp.toPx()
                            val s = 1f - 0.08f * standaloneHide
                            scaleX = s
                            scaleY = s
                            alpha = (1f - standaloneHide * 1.25f).coerceIn(0f, 1f)
                        } else {
                            translationY = 0f
                            scaleX = 1f
                            scaleY = 1f
                            alpha = 1f
                        }
                    },
                )
                .padding(MonolithBezel),
        ) {
            // 1 · Open Mini-Player Row directly on the matte GlassTone.Deep surface (no inner box)
            MiniPlayerMonolithCore(onOpen = onOpenPlayer)

            // 2 · Collapsible Ultra-Thin 3-Icon Selector Track inside the same Liquid Glass surface
            val railHeight = if (hasTrack) MonolithNavDockedHeight else MonolithNavStandaloneHeight
            val gapHeight = if (hasTrack) MonolithNavGap else 0.dp
            val collapseFrac = if (hasTrack) tuckFrac else 0f

            Box(
                Modifier
                    .fillMaxWidth()
                    .layout { measurable, constraints ->
                        val gapPx = gapHeight.roundToPx()
                        val railPx = railHeight.roundToPx()
                        val placeable = measurable.measure(constraints.copy(minHeight = railPx, maxHeight = railPx))
                        val fullH = gapPx + placeable.height
                        val visH = (fullH * (1f - collapseFrac)).roundToInt().coerceAtLeast(0)
                        val yOff = gapPx - (fullH - visH) / 2
                        layout(placeable.width, visH) {
                            if (visH > 0) placeable.placeRelative(0, yOff)
                        }
                    }
                    .graphicsLayer {
                        clip = collapseFrac > 0.005f
                        alpha = (1f - collapseFrac * 1.45f).coerceIn(0f, 1f)
                    },
            ) {
                IconSelectorRail(
                    tab = tab,
                    railHeight = railHeight,
                    interactive = tuckFrac < 0.55f,
                    assistantBusy = assistantBusy,
                    assistantReady = assistantReady,
                    orbSpeed = orbSpeed,
                    orbPaused = orbPaused || collapseFrac > 0.9f,
                    onNav = onNav,
                    libraryNew = libraryNew,
                )
            }
        }
    }
}

private class RailSpans {
    val l = mutableStateListOf<Float>()
    val r = mutableStateListOf<Float>()
    fun set(i: Int, left: Float, right: Float) {
        while (l.size <= i) { l.add(0f); r.add(0f) }
        l[i] = left
        r[i] = right
    }
    fun ready(i: Int) = i in l.indices && r[i] > l[i]
}

/**
 * Cohesive dual-spring state for the sliding Liquid Glass capsule.
 * Tracks [settledAt] explicitly so Frame 0 of a tab change (before [LaunchedEffect] launches)
 * stays anchored at [parkedL]..[parkedR] instead of flashing at the destination tab for 1 frame.
 */
private class RailFluidState {
    val left = Animatable(Float.NaN)
    val right = Animatable(Float.NaN)
    var settledAt by mutableIntStateOf(-1)
    var parkedL = Float.NaN
    var parkedR = Float.NaN

    fun isSettledAt(idx: Int): Boolean =
        settledAt == idx && !left.isRunning && !right.isRunning
}

@Composable
private fun rememberRailFluidEdges(target: Int, spans: RailSpans): RailFluidState {
    val reduced = rememberReducedMotion()
    val state = remember { RailFluidState() }
    val ready = spans.ready(target)
    LaunchedEffect(target, ready, reduced) {
        if (!ready) return@LaunchedEffect
        val l = spans.l[target]
        val r = spans.r[target]
        if (state.left.value.isNaN() || reduced) {
            state.parkedL = l
            state.parkedR = r
            state.settledAt = target
            state.left.snapTo(l)
            state.right.snapTo(r)
            return@LaunchedEffect
        }
        // Sync start coordinates if the monolith expanded/contracted while the capsule was parked
        if (state.settledAt >= 0 && state.settledAt != target && !state.parkedL.isNaN()) {
            if (abs(state.left.value - state.parkedL) > 0.5f) state.left.snapTo(state.parkedL)
            if (abs(state.right.value - state.parkedR) > 0.5f) state.right.snapTo(state.parkedR)
        }
        state.settledAt = -1
        state.parkedL = Float.NaN
        state.parkedR = Float.NaN
        val forward = l >= state.left.value
        val quick = spring<Float>(dampingRatio = 0.92f, stiffness = 520f)
        val lazy = spring<Float>(dampingRatio = 0.94f, stiffness = 380f)
        coroutineScope {
            launch { state.left.animateTo(l, if (forward) lazy else quick) }
            launch { state.right.animateTo(r, if (forward) quick else lazy) }
        }
        if (spans.ready(target)) {
            state.parkedL = spans.l[target]
            state.parkedR = spans.r[target]
        }
        state.settledAt = target
    }
    return state
}

@Composable
private fun IconSelectorRail(
    tab: kotlin.reflect.KClass<*>?,
    railHeight: Dp,
    interactive: Boolean,
    assistantBusy: Boolean,
    assistantReady: Boolean,
    orbSpeed: Float,
    orbPaused: Boolean,
    onNav: (Any) -> Unit,
    libraryNew: Boolean = false,
) {
    val haptics = LocalMusixHaptics.current
    val spans = remember { RailSpans() }
    val chosen = NAV_SLOTS.indexOfFirst { it.dest::class == (tab ?: HomeDest::class) }.coerceAtLeast(0)
    var hover by remember { mutableStateOf<Int?>(null) }
    var pendingIdx by remember { mutableStateOf<Int?>(null) }
    val navScope = rememberCoroutineScope()
    var navJob by remember { mutableStateOf<Job?>(null) }

    // Clear optimistic target once NavHost catches up or an external navigation changes tab
    LaunchedEffect(chosen) {
        if (pendingIdx == chosen || navJob?.isActive != true) {
            pendingIdx = null
        }
    }

    val activeIdx = hover ?: pendingIdx ?: chosen
    val fluid = rememberRailFluidEdges(activeIdx, spans)
    val onPick by rememberUpdatedState(onNav)
    val pillShape = RoundedCornerShape(50)

    fun selectTab(idx: Int) {
        if (idx == chosen && pendingIdx == null) {
            // Same tab tapped: pop nested stack to tab root immediately (pill doesn't travel)
            onPick(NAV_SLOTS[idx].dest)
            return
        }
        pendingIdx = idx
        navJob?.cancel()
        if (idx == chosen) {
            pendingIdx = null
            return
        }
        // Let the glass capsule accelerate smoothly on pure GPU frames before NavHost composes the destination
        navJob = navScope.launch {
            withFrameNanos { }
            withFrameNanos { }
            onPick(NAV_SLOTS[idx].dest)
        }
    }

    Box(
        Modifier
            .fillMaxWidth()
            .height(railHeight)
            .then(
                if (!interactive) Modifier else Modifier.pointerInput(Unit) {
                    fun slotAt(x: Float): Int =
                        spans.l.indices.firstOrNull { x >= spans.l[it] && x <= spans.r[it] }
                            ?: if (x < (spans.l.firstOrNull() ?: 0f)) 0 else NAV_SLOTS.lastIndex

                    detectHorizontalDragGestures(
                        onDragStart = {
                            navJob?.cancel()
                            hover = slotAt(it.x)
                        },
                        onDragEnd = {
                            val picked = hover
                            if (picked != null) {
                                pendingIdx = picked
                                hover = null
                                selectTab(picked)
                            } else {
                                hover = null
                            }
                        },
                        onDragCancel = { hover = null },
                    ) { change, _ ->
                        val next = slotAt(change.position.x)
                        if (next != hover) {
                            hover = next
                            haptics.perform(HapticCue.Tick, fromUser = true)
                        }
                    }
                },
            ),
    ) {
        // Genuine Kyant Liquid Glass (GlassTone.Chip) capsule laid out at constant slot size and driven
        // via Kyant's GPU layerBlock inverse-transform: 0 relayouts, 0 RenderEffect/AGSL shader rebuilds,
        // sub-pixel float translation, and cohesive critically-damped liquid stretch.
        Box(
            Modifier
                .layout { measurable, constraints ->
                    val slotW = (constraints.maxWidth / NAV_SLOTS.size).coerceAtLeast(1)
                    val h = constraints.maxHeight.coerceAtLeast(1)
                    val placeable = measurable.measure(Constraints.fixed(slotW, h))
                    layout(slotW, h) { placeable.place(0, 0) }
                }
                .liquidGlass(
                    shape = { pillShape },
                    tone = GlassTone.Chip,
                    shadow = false,
                    layerBlock = {
                        val spanReady = spans.ready(activeIdx)
                        val curL: Float
                        val curR: Float
                        if (fluid.isSettledAt(activeIdx) && spanReady) {
                            curL = spans.l[activeIdx]
                            curR = spans.r[activeIdx]
                            fluid.parkedL = curL
                            fluid.parkedR = curR
                        } else if (fluid.settledAt == -1 && fluid.left.value.isNaN() && spanReady) {
                            curL = spans.l[activeIdx]
                            curR = spans.r[activeIdx]
                            fluid.parkedL = curL
                            fluid.parkedR = curR
                        } else if (!fluid.parkedL.isNaN() && !fluid.left.isRunning && !fluid.right.isRunning) {
                            curL = fluid.parkedL
                            curR = fluid.parkedR
                        } else {
                            curL = fluid.left.value
                            curR = fluid.right.value
                        }
                        if (curL.isNaN() || curR.isNaN()) {
                            alpha = 0f
                        } else {
                            val baseW = size.width.coerceAtLeast(1f)
                            val w = (curR - curL).coerceAtLeast(baseW * 0.5f)
                            val sx = (w / baseW).coerceIn(0.82f, 1.42f)
                            val sy = 1f - 0.045f * (sx - 1f).coerceAtLeast(0f)
                            alpha = 1f
                            transformOrigin = TransformOrigin(0f, 0.5f)
                            translationX = curL
                            scaleX = sx
                            scaleY = sy
                        }
                    },
                ),
        )

        Row(
            Modifier.fillMaxWidth().height(railHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NAV_SLOTS.forEachIndexed { idx, slot ->
                val selected = idx == activeIdx
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .onPlaced { coords ->
                            val x = coords.positionInParent().x
                            spans.set(idx, x, x + coords.size.width)
                        }
                        .semantics {
                            role = Role.Tab
                            this.selected = idx == (pendingIdx ?: chosen)
                            contentDescription = if (idx == 2 && libraryNew) "${slot.label}, новая полка" else slot.label
                        }
                        .then(
                            if (!interactive) Modifier else Modifier.pressable(role = Press.Tab) {
                                if (idx != activeIdx) haptics.perform(HapticCue.Tick, fromUser = true)
                                selectTab(idx)
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    when (idx) {
                        0 -> MusixWaveLogoIcon(active = selected)
                        1 -> AssistantOrbIcon(
                            active = selected,
                            busy = assistantBusy,
                            ready = assistantReady,
                            speed = orbSpeed,
                            paused = orbPaused,
                        )
                        2 -> VinylLibraryIcon(active = selected, fresh = libraryNew)
                    }
                }
            }
        }
    }
}

/** MusiX 5-bar waveform mark: monochrome glass ink at rest, full brand spectrum + one-shot ripple when active. */
private val BRAND_BARS = listOf(
    0.44f to Color(0xFF5B81FE),
    0.70f to Color(0xFF858DFF),
    0.94f to Color(0xFFAD99FB),
    0.60f to Color(0xFFD08DAC),
    0.36f to Color(0xFFDCA744),
)

@Composable
private fun MusixWaveLogoIcon(active: Boolean) {
    val reduced = rememberReducedMotion()
    val inactiveInk = glassInk(soft = true)
    val colorFrac by animateFloatAsState(if (active) 1f else 0f, tween(220), label = "mxLogoColor")
    val pulse = remember { Animatable(0f) }
    var initialized by remember { mutableStateOf(false) }

    LaunchedEffect(active) {
        if (!initialized) {
            initialized = true
            return@LaunchedEffect
        }
        if (active && !reduced) {
            pulse.snapTo(0f)
            pulse.animateTo(1f, tween(420))
            pulse.snapTo(0f)
        }
    }

    Canvas(Modifier.size(26.dp)) {
        val w = size.width
        val h = size.height
        val barW = w * 0.105f
        val step = w * 0.19f
        val startX = (w - step * 4) / 2f
        val p = pulse.value
        BRAND_BARS.forEachIndexed { i, (ratio, brandColor) ->
            // Gentle staggered wave swell during the 420 ms activation, 0 motion at rest
            val phase = (p * 1.5f - i * 0.12f).coerceIn(0f, 1f)
            val swell = if (p > 0f) 1f + 0.22f * sin(phase * PI).toFloat() else 1f
            val bh = (ratio * h * 0.80f * swell).coerceIn(barW, h * 0.94f)
            val x = startX + i * step
            val col = lerpColor(inactiveInk, brandColor, colorFrac)
            drawLine(
                color = col,
                start = Offset(x, (h - bh) / 2f),
                end = Offset(x, (h + bh) / 2f),
                strokeWidth = barW,
                cap = StrokeCap.Round,
            )
        }
    }
}

/** Live 3D DotOrb tab icon: rotating sphere at rest, 3D tilted orbits while AI thinks, emerald beacon when done. */
@Composable
private fun AssistantOrbIcon(
    active: Boolean,
    busy: Boolean,
    ready: Boolean,
    speed: Float,
    paused: Boolean,
) {
    val c = MusixTheme.colors
    val reduced = rememberReducedMotion()
    val targetTint = when {
        busy -> Color(0xFFA99BFF)
        ready && !active -> Color(0xFF4ADE80)
        active -> c.accent
        // DotOrb already applies 3D depth shading (0.28..0.85), so use full-strength ink to match sibling icon weight
        else -> glassInk(soft = false)
    }
    val tint by animateColorAsState(targetTint, tween(280), label = "orbTabTint")
    val badgeScale by animateFloatAsState(
        targetValue = if (ready && !active) 1f else 0f,
        animationSpec = if (reduced) tween(120) else spring(dampingRatio = 0.62f, stiffness = 520f),
        label = "orbReadyBadge",
    )

    Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
        DotOrb(
            state = if (busy) DotOrbState.Working else DotOrbState.Searching,
            color = tint,
            size = 30.dp,
            hero = false,
            speed = speed.coerceAtLeast(0.05f),
            paused = paused,
        )
        if (badgeScale > 0.01f) {
            val ringCol = if (MusixTheme.isDark) Color(0xFF14141E) else Color.White
            Canvas(
                Modifier
                    .align(Alignment.TopEnd)
                    .size(9.dp)
                    .graphicsLayer {
                        scaleX = badgeScale
                        scaleY = badgeScale
                    },
            ) {
                drawCircle(ringCol, radius = size.minDimension * 0.5f)
                drawCircle(Color(0xFF4ADE80), radius = size.minDimension * 0.34f)
            }
        }
    }
}

/** Gatefold sleeve + peeking vinyl record that physically slides out and turns on a spring when selected. */
@Composable
private fun VinylLibraryIcon(active: Boolean, fresh: Boolean = false) {
    val dark = MusixTheme.isDark
    val reduced = rememberReducedMotion()
    val ink by animateColorAsState(if (active) glassInk(soft = false) else glassInk(soft = true), tween(200), label = "libInk")
    val slide by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = if (reduced) tween(120) else spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "vinylSlide",
    )
    // a shelf not seen yet: a dot at the sleeve's corner, gone once the library has been opened
    val dot by animateFloatAsState(if (fresh && !active) 1f else 0f, if (reduced) tween(120) else spring(dampingRatio = 0.62f, stiffness = 380f), label = "shelfDot")
    val dotInk = MusixTheme.colors.accentLight
    val sleeveFill = if (dark) Color(0xFF171722) else Color(0xFFF3F2F9)

    Canvas(Modifier.size(width = 30.dp, height = 27.dp)) {
        val u = size.height / 22f
        val strokeW = 1.7f * u

        // 1 · Peeking vinyl disc on the right (slides out +1.7u and turns 42° when active)
        val discCx = (13.8f + 1.75f * slide) * u
        val discCy = 11f * u
        val discR = 6.5f * u
        drawCircle(
            color = ink.copy(alpha = 0.12f + 0.10f * slide),
            radius = discR,
            center = Offset(discCx, discCy),
        )
        drawCircle(
            color = ink,
            radius = discR,
            center = Offset(discCx, discCy),
            style = Stroke(width = 1.55f * u),
        )
        // Rotating micro-groove highlight arc
        val grooveR = 3.8f * u
        drawArc(
            color = ink.copy(alpha = 0.78f),
            startAngle = -36f + 42f * slide,
            sweepAngle = 72f,
            useCenter = false,
            topLeft = Offset(discCx - grooveR, discCy - grooveR),
            size = Size(grooveR * 2f, grooveR * 2f),
            style = Stroke(width = 1.15f * u, cap = StrokeCap.Round),
        )
        // Center spindle label dot
        drawCircle(
            color = ink,
            radius = 1.45f * u,
            center = Offset(discCx, discCy),
        )

        // 2 · Square Gatefold Sleeve on the left (opaque body cleanly occludes left half of vinyl)
        val sx = 1.8f * u
        val sy = 4.0f * u
        val sw = 12.6f * u
        val sh = 14.0f * u
        val sr = CornerRadius(2.2f * u)
        drawRoundRect(
            color = sleeveFill,
            topLeft = Offset(sx, sy),
            size = Size(sw, sh),
            cornerRadius = sr,
        )
        drawRoundRect(
            color = ink,
            topLeft = Offset(sx, sy),
            size = Size(sw, sh),
            cornerRadius = sr,
            style = Stroke(width = strokeW),
        )
        // Gatefold spine crease
        val spineX = sx + 2.7f * u
        drawLine(
            color = ink.copy(alpha = 0.45f),
            start = Offset(spineX, sy + 1.2f * u),
            end = Offset(spineX, sy + sh - 1.2f * u),
            strokeWidth = 1.05f * u,
            cap = StrokeCap.Round,
        )
        if (dot > 0.01f) {
            val at = Offset(size.width / 2f + 9.dp.toPx(), 3.dp.toPx())
            drawCircle(sleeveFill, 5.5.dp.toPx() * dot, at)
            drawCircle(dotInk, 4.dp.toPx() * dot, at)
        }
    }
}
