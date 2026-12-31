package ru.musixai.app.core.designsystem.content

import ru.musixai.app.core.designsystem.text
import ru.musixai.app.core.designsystem.motion.Arrive
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.layout.requiredSize
import ru.musixai.app.core.designsystem.motion.Entry
import ru.musixai.app.core.designsystem.gesture.HapticPattern
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Stable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.gesture.HapticCue
import ru.musixai.app.core.designsystem.gesture.LocalMusixHaptics
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.motion.springOf
import ru.musixai.app.core.model.Image as CoverImage
import kotlin.math.abs
import kotlin.math.roundToInt

/** One cover of a [CoverStack]. With [cover] (the server's picture: its blurhash, its palette) it waits and
 *  develops as every cover of the app does; [image] is a bare model for a caller that has no more than that. */
data class StackItem(val image: Any?, val name: String, val year: String?, val cover: CoverImage? = null)

/** The stack gathered into a small row: covers of [size], [step] apart, the first [start] from the stack's
 *  left edge, their feet where the stack's feet are. [open] 0 gathered … 1 the stack, read in the draw. */
@Stable
class StackGather(val size: Dp, val step: Dp, val start: Dp = 0.dp, val open: () -> Float)

/** The room under a stack's covers' feet at their own place, and over their heads. */
val StackHead = 18.dp

/**
 * A card's face: opaque from the first frame. Another item in its place comes over the old one, which
 * stays under it until it stands; while the stack is [waiting] for new covers the old one goes out of
 * focus into its own blurhash with a light passing over it.
 */
@Composable
private fun StackFace(item: StackItem, size: Dp, waiting: Boolean = false, delayMs: Int = 0) {
    val reduced = rememberReducedMotion()
    val ground = if (MusixTheme.isDark) Color(0xFF1D1D24) else Color(0xFFE7E6EE)
    AnimatedContent(
        item, Modifier.size(size).background(ground),
        transitionSpec = {
            val ms = if (reduced) 120 else 420
            val after = if (reduced) 0 else delayMs
            (fadeIn(tween(ms, after)) togetherWith fadeOut(tween(1, ms + after))).apply { targetContentZIndex = 1f } using null
        },
        label = "stack_face",
    ) { x ->
        Box(Modifier.size(size)) {
            if (x.cover != null || x.image == null) Cover(x.cover, x.name, "", size = size, radius = 8.dp, shadow = false, develop = true)
            else ProgressiveImage(null, x.image, Modifier.size(size))
            // the one that leaves keeps its veil: it never clears up again under the new one
            val veil by animateFloatAsState(if (waiting || x != item) 1f else 0f, tween(if (waiting) 260 else 420, if (reduced) 0 else delayMs), label = "stack_veil")
            if (veil > 0.004f) CoverWait(x.cover, x.name, "", size, moving = true, Modifier.graphicsLayer { alpha = veil })
        }
    }
}

/**
 * «Стопка обложек» (CoverStack, spec §6 — «Ещё у артиста» of the album; later the player's «Далее»
 * and the library): a fan of covers. The finger lifts the one under it (Tick on each new one), the
 * neighbours make way and its name shows above it; letting go picks it — [onPick] gets its index
 * and where it stands (root px), so the page can fly it out of there. Each card on its own spring.
 */
@Composable
fun CoverStack(items: List<StackItem>, onPick: (Int, Rect) -> Unit, modifier: Modifier = Modifier, size: Dp = 92.dp) {
    if (items.isEmpty()) return
    val c = MusixTheme.colors
    val n = items.size
    val haptics = LocalMusixHaptics.current
    val scope = rememberCoroutineScope()
    val lift = remember(n) { List(n) { Animatable(0f) } }
    var held by remember { mutableIntStateOf(-1) }
    val origin = remember { Ref(Offset.Zero) }
    val pick by rememberUpdatedState(onPick)
    val spec = remember { springOf<Float>(0.3f, 0.86f) }
    BoxWithConstraints(modifier.fillMaxWidth().height(size + 34.dp).onGloballyPositioned { origin.value = it.positionInRoot() }) {
        val density = LocalDensity.current
        val w = constraints.maxWidth.toFloat()
        val sz = with(density) { size.toPx() }
        val step = if (n > 1) minOf(sz * 0.72f, (w - sz) / (n - 1)) else 0f
        fun at(x: Float) = if (step <= 0f) 0 else (x / step).toInt().coerceIn(0, n - 1)
        fun hold(i: Int) {
            if (i == held) return
            held = i
            haptics.perform(HapticCue.Tick, fromUser = true)
            lift.forEachIndexed { j, a -> scope.launch { a.animateTo(if (j == i) 1f else 0f, spec) } }
        }
        fun letGo() { held = -1; lift.forEach { a -> scope.launch { a.animateTo(0f, spec) } } }
        Box(
            Modifier.fillMaxWidth().height(size + 34.dp)
                .semantics { contentDescription = "Стопка обложек: ${items.joinToString { it.name }}" }
                .pointerInput(n, step) {
                    awaitEachGesture {
                        // nothing is taken until the finger goes sideways: a page scrolled with the finger
                        // on the stack used to pick the cover it was let go on (a swipe swapped the album)
                        val down = awaitFirstDown(requireUnconsumed = false)
                        hold(at(down.position.x))
                        val slop = viewConfiguration.touchSlop
                        var up = false
                        var mine = false
                        while (true) {
                            val e = awaitPointerEvent(PointerEventPass.Main)
                            val ch = e.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) { up = true; break }
                            if (!mine) {
                                val d = ch.position - down.position
                                if (abs(d.y) > slop && abs(d.y) > abs(d.x)) break   // the page's scroll
                                if (abs(d.x) > slop) mine = true
                            }
                            if (mine) ch.consume()
                            hold(at(ch.position.x))
                        }
                        val i = held
                        letGo()
                        if (up && i >= 0) {
                            val x = origin.value.x + i * step
                            val y = origin.value.y + with(density) { 34.dp.toPx() }
                            pick(i, Rect(x, y, x + sz, y + sz))
                        }
                    }
                },
        ) {
            val hi = held
            if (hi >= 0) {
                val it = items[hi]
                Text(
                    buildAnnotatedString {
                        append(it.name)
                        if (it.year != null) withStyle(SpanStyle(fontSize = 12.sp, fontWeight = FontWeight.Normal, color = c.textSubtle)) { append("  " + it.year) }
                    },
                    Modifier.offset { IntOffset(((hi * step + sz / 2) - w * 0.35f).coerceIn(0f, w * 0.3f).roundToInt(), 0) },
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MusixTheme.text.label.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.text),
                )
            }
            for (i in 0 until n) {
                val item = items[i]
                Box(
                    Modifier.zIndex(if (hi == i) 50f else i.toFloat())
                        .offset { IntOffset((i * step).roundToInt(), with(density) { 34.dp.roundToPx() }) }
                        .size(size)
                        .semantics { role = Role.Button; contentDescription = item.name + (item.year?.let { ", $it" } ?: ""); onClick { pick(i, Rect.Zero); true } }
                        .graphicsLayer {
                            val v = lift[i].value
                            val h = held
                            val spread = if (h < 0) 0f else (if (i < h) -1f else if (i > h) 1f else 0f) * minOf(14.dp.toPx(), step * 0.4f) * lift.maxOf { it.value }
                            val tilt = (i - (n - 1) / 2f) * (if (h < 0) 1.2f else 0.6f)
                            transformOrigin = TransformOrigin(0.5f, 1f)
                            translationX = spread
                            translationY = -16.dp.toPx() * v
                            rotationZ = tilt * (1f - v)
                            val s = 1f + 0.08f * v
                            scaleX = s; scaleY = s
                        }
                        .shadow(8.dp, RoundedCornerShape(8.dp))
                        .clip(RoundedCornerShape(8.dp)),
                ) { StackFace(item, size) }
            }
        }
    }
}

private class Ref<T>(var value: T)

/**
 * The same stack with one cover standing out at rest (the library's shelf, 2026-12-26): [selected] stays
 * lifted, the others are dimmed and make way. A finger going sideways slides the choice along the stack
 * ([onSelect], a tick on each), a tap on another cover chooses it, a tap on the chosen one picks it
 * ([onPick] with where it stands, root px). A page scrolled over the stack takes nothing.
 * [spot] marks a cover (a flight's source); [entry] plays the covers' way in while it is fresh.
 * [waiting]: other covers are on their way (each goes out of focus at once, and the new ones develop in the
 * same places). [gather] folds the stack into a small row and back, the same covers all the way; while it is
 * not [enabled] the stack takes no touches and says nothing.
 */
@Composable
fun CoverStack(
    items: List<StackItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    onPick: (Int, Rect) -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 124.dp,
    entry: Entry? = null,
    waiting: Boolean = false,
    enabled: Boolean = true,
    gather: StackGather? = null,
    spot: (Int) -> Modifier = { Modifier },
) {
    if (items.isEmpty()) return
    val n = items.size
    val haptics = LocalMusixHaptics.current
    val chosen by rememberUpdatedState(selected.coerceIn(0, n - 1))
    val select by rememberUpdatedState(onSelect)
    val pick by rememberUpdatedState(onPick)
    val origin = remember { Ref(Offset.Zero) }
    val lift = remember(n) { List(n) { Animatable(if (it == selected) 1f else 0f) } }
    val ring = MusixTheme.colors.bg
    val spec = remember { springOf<Float>(0.3f, 0.86f) }
    LaunchedEffect(selected, n) { lift.forEachIndexed { i, a -> launch { a.animateTo(if (i == selected) 1f else 0f, spec) } } }
    // the way in: the covers are dealt out of one pile, opaque all the while. Only the stack as a whole fades:
    // each fading by itself showed the ones under it (the owner, 2026-12-31: «обложки прозрачные»)
    val dealt = remember(entry) { Animatable(if (entry == null || !entry.fresh()) 1f else 0f) }
    LaunchedEffect(entry) { if (dealt.value < 1f) dealt.animateTo(1f, tween(620, easing = LinearEasing)) }
    BoxWithConstraints(modifier.fillMaxWidth().height(size + 22.dp).onGloballyPositioned { origin.value = it.positionInRoot() }) {
        val density = LocalDensity.current
        val w = constraints.maxWidth.toFloat()
        val sz = with(density) { size.toPx() }
        val step = if (n > 1) minOf(sz * 0.72f, (w - sz) / (n - 1)) else 0f
        fun rect(i: Int): Rect { val x = origin.value.x + i * step; val y = origin.value.y + with(density) { 9.dp.toPx() }; return Rect(x, y, x + sz, y + sz) }
        fun turn(i: Int) { haptics.perform(HapticPattern.Turn, fromUser = true); select(i) }
        // a layer that fades is cut at its bounds: without the bleed the shadows and the lifted cover's edges
        // were missing on the way in and jumped out at its end (the owner, 2026-12-31)
        Box(
            Modifier.wrapContentSize(Alignment.Center, unbounded = true).requiredSize(maxWidth + Bleed * 2, maxHeight + Bleed * 2)
                .graphicsLayer { alpha = (dealt.value * 4f).coerceAtMost(1f) }.padding(Bleed),
        ) { Box(
            if (!enabled) Modifier.fillMaxSize() else Modifier.fillMaxSize().pointerInput(n, step) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val slop = viewConfiguration.touchSlop
                    var mine = false
                    var up = false
                    while (true) {
                        val ch = awaitPointerEvent(PointerEventPass.Main).changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) { up = true; if (mine) ch.consume(); break }
                        if (!mine) {
                            val d = ch.position - down.position
                            if (abs(d.y) > slop && abs(d.y) > abs(d.x)) break   // the page's scroll
                            if (abs(d.x) > slop) mine = true
                        }
                        if (mine) {
                            ch.consume()
                            val i = stackUnder(ch.position.x, sz, step, n)
                            if (i != chosen) turn(i)
                        }
                    }
                    if (up && !mine) {
                        val i = stackAt(down.position.x, chosen, sz, step, n)
                        if (i == chosen) pick(i, rect(i)) else turn(i)
                    }
                }
            },
        ) {
            items.forEachIndexed { i, item ->
                Box(
                    Modifier.zIndex(if (i == selected) 50f else 20f - abs(i - selected))
                        .offset { IntOffset((i * step).roundToInt(), StackHead.roundToPx()) }
                        .size(size)
                        .then(if (!enabled) Modifier else Modifier.semantics {
                            role = Role.Button; this.selected = i == chosen
                            contentDescription = item.name + (item.year?.let { ", $it" } ?: "")
                            onClick { if (i == chosen) pick(i, rect(i)) else select(i); true }
                        })
                        .graphicsLayer {
                            val v = lift[i].value
                            val side = if (i < chosen) -1f else if (i > chosen) 1f else 0f
                            val spread = side * minOf(14.dp.toPx(), step * 0.4f) * lift.maxOf { it.value }
                            transformOrigin = TransformOrigin(0.5f, 1f)
                            // the ends stay on the page: the stack makes way only as far as its edges
                            val x = (i * step + spread).coerceIn(0f, (n - 1) * step) - i * step
                            val s = 1f + 0.08f * v
                            val k = gather?.open?.invoke() ?: 1f
                            // the feet of the card travel straight between its two places
                            val home = if (gather == null) 0f else (gather.start + gather.step * i + gather.size / 2).toPx() - (i * step + sz / 2)
                            val small = if (gather == null) 1f else gather.size / size
                            // each a little after the one before it
                            val into = 1f - Arrive.transform(((dealt.value * 620f - i * 45f) / 440f).coerceIn(0f, 1f))
                            translationX = home + (x - home) * k - into * i * step * 0.6f
                            translationY = -9.dp.toPx() * v * k + into * 16.dp.toPx()
                            rotationZ = (i - (n - 1) / 2f) * 1.1f * (1f - v) * k * (1f - into)
                            val z = small + (s - small) * k
                            scaleX = z; scaleY = z
                        }
                        .then(if (gather == null) Modifier else Modifier.drawBehind {
                            // gathered, the covers part by a thin ring of the page's colour
                            val k = gather.open().coerceIn(0f, 1f)
                            if (k < 0.99f) { val w0 = this.size.width; val r = 2.dp.toPx() * (w0 / gather.size.toPx()); drawRoundRect(ring, Offset(-r, -r), Size(w0 + 2 * r, w0 + 2 * r), CornerRadius(8.dp.toPx() + r), alpha = 1f - k) }
                        })
                        .shadow(8.dp, StackShape)
                        .then(if (enabled) spot(i) else Modifier)
                        .clip(StackShape)
                        .drawWithContent { drawContent(); drawRect(Color.Black.copy(alpha = 0.34f * (1f - lift[i].value.coerceIn(0f, 1f)) * (gather?.open?.invoke()?.coerceIn(0f, 1f) ?: 1f))) },
                ) { StackFace(item, size, waiting, delayMs = i * 45) }
            }
        } }
    }
}

private val StackShape = RoundedCornerShape(8.dp)

/** What the stack's layer keeps free around it: a card's lift, its growth and its shadow. */
private val Bleed = 30.dp

/** The cover a tap at [x] falls on: the nearer to the chosen one, the higher it lies, so to the left of it
 *  covers show their left edges and to the right of it their right ones. */
internal fun stackAt(x: Float, chosen: Int, size: Float, step: Float, n: Int): Int = when {
    step <= 0f || (x >= chosen * step && x <= chosen * step + size) -> chosen
    x < chosen * step -> (x / step).toInt().coerceIn(0, n - 1)
    else -> kotlin.math.ceil((x - size) / step).toInt().coerceIn(0, n - 1)
}

/** The cover under a finger sliding along the stack: the one whose middle is nearest. */
internal fun stackUnder(x: Float, size: Float, step: Float, n: Int): Int =
    if (step <= 0f) 0 else ((x - (size - step) / 2f) / step).let { kotlin.math.floor(it).toInt() }.coerceIn(0, n - 1)
