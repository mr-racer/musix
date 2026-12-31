package ru.musixai.app.core.designsystem.content

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.decode.DataSource
import kotlinx.coroutines.delay
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.motion.WordArrive
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion

/**
 * «Сначала лёгкая, потом чёткая» (the owner, 2026-11-15: the player's cover came at 256 px): the
 * [light] picture at once (usually already in the cache — the list, the mini-player had it), the
 * [sharp] one faded in over it once decoded, never a blank in between. On a slow network one sees
 * the light one; nothing waits for the sharp one. Coil models: URLs, files, bitmaps.
 *
 * Before anything has come (the owner, 2026-11-22: the artist's page stood black while its counts
 * were already there) the [hash] — the server's blurhash, decoded on the phone, no network — or the
 * [tint] shows at once with a soft light passing over it: the picture is on its way. Each layer then
 * fades in as it is decoded (the web's `Cover fresh`, 280 ms), not at all when it came from the
 * memory cache. Once a layer stands the placeholder goes, and its light with it: nothing runs at rest.
 * [placeholder] false — a layer over another picture (the frame's blurred half): no placeholder.
 * [colorFilter] is applied to every layer, the placeholder included. [onShown] once a picture stands.
 */
@Composable
fun ProgressiveImage(
    light: Any?,
    sharp: Any?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.Center,
    colorFilter: ColorFilter? = null,
    hash: String? = null,
    tint: Color? = null,
    placeholder: Boolean = true,
    onShown: (() -> Unit)? = null,
) {
    var shown by remember(light, sharp) { mutableStateOf(false) }
    val done by rememberUpdatedState(onShown)
    val stand = { if (!shown) { shown = true; done?.invoke() } }
    Box(modifier) {
        if (placeholder && !shown) Placeholder(hash, tint, colorFilter)
        if (light != null) FadeLayer(light, contentScale, alignment, colorFilter, stand)
        if (sharp != null && sharp != light) FadeLayer(sharp, contentScale, alignment, colorFilter, stand)
    }
}

/**
 * «Без пустого кадра»: a picture that changes in one place (the mini-player's cover, a song's art). The last
 * one stands until the next is decoded, and the next fades in over it; one already in memory is there at
 * once. When the next is slow to come, its own [hash] or [tint] takes the place meanwhile, with the light of
 * a picture on its way: never a hole, and never the old picture for long.
 */
@Composable
fun SteadyImage(model: Any?, modifier: Modifier = Modifier, hash: String? = null, tint: Color? = null, contentScale: ContentScale = ContentScale.Crop) {
    val ground = if (MusixTheme.isDark) Color(0xFF1D1D24) else Color(0xFFE7E6EE)
    var stands by remember { mutableStateOf<Any?>(null) }
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(model) { slow = false; delay(SLOW_MS); slow = true }
    Box(modifier.background(ground)) {
        val under = stands
        if (under != null && under != model) key(under) { FadeLayer(under, contentScale, Alignment.Center, null) {} }
        val wait by animateFloatAsState(if (stands == model) 0f else if (under == null || slow) 1f else 0f, tween(if (under == null) 0 else FADE_MS), label = "steady_wait")
        if (wait > 0.004f && stands != model) Box(Modifier.fillMaxSize().graphicsLayer { alpha = wait }.background(ground)) { Placeholder(hash, tint, null) }
        if (model != null) key(model) { FadeLayer(model, contentScale, Alignment.Center, null) { stands = model } }
    }
}

/** A picture not here by then is not coming at once. */
private const val SLOW_MS = 220L

/** How long a decoded picture takes to come in (the web's `.cover img.fresh`). */
private const val FADE_MS = 280

@Composable
private fun FadeLayer(model: Any, contentScale: ContentScale, alignment: Alignment, colorFilter: ColorFilter?, onShown: () -> Unit) {
    val painter = rememberAsyncImagePainter(model)
    val state by painter.state.collectAsState()
    val reduced = rememberReducedMotion()
    val a = remember(model) { Animatable(0f) }
    LaunchedEffect(model, state is AsyncImagePainter.State.Success) {
        val s = state as? AsyncImagePainter.State.Success ?: return@LaunchedEffect
        // from memory (the list, the mini-player had it): there at once, no fade
        if (reduced || s.result.dataSource == DataSource.MEMORY_CACHE) a.snapTo(1f)
        else a.animateTo(1f, tween(FADE_MS, easing = WordArrive))
        onShown()
    }
    // drawn even while invisible: the painter learns its size from the draw and only then loads
    Image(
        painter,
        null,
        Modifier.fillMaxSize().graphicsLayer {
            alpha = a.value
            if (colorFilter != null) this.colorFilter = colorFilter
        },
        contentScale = contentScale,
        alignment = alignment,
    )
}

/** The blurhash (or the tint) with a slow light sweeping over it, read in the draw phase only. */
@Composable
private fun Placeholder(hash: String?, tint: Color?, colorFilter: ColorFilter?) {
    val dark = MusixTheme.isDark
    val reduced = rememberReducedMotion()
    val base = tint?.copy(alpha = if (dark) 0.55f else 0.45f) ?: if (dark) Color(0x14FFFFFF) else Color(0x0F000000)
    val glow = if (dark) Color(0x1FFFFFFF) else Color(0x80FFFFFF)
    val t = if (reduced) null else rememberInfiniteTransition(label = "ph")
    val x = t?.animateFloat(-1f, 2f, infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart), label = "x")
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { if (colorFilter != null) this.colorFilter = colorFilter }
            .background(base)
            .drawWithContent {
                drawContent()
                val v = x?.value ?: return@drawWithContent
                val w = size.width
                drawRect(Brush.linearGradient(
                    0f to Color.Transparent, 0.5f to glow, 1f to Color.Transparent,
                    start = androidx.compose.ui.geometry.Offset(v * w * 1.4f - w * 0.7f, 0f),
                    end = androidx.compose.ui.geometry.Offset(v * w * 1.4f, size.height * 0.4f),
                ))
            },
    ) {
        if (hash != null) Blurhash(hash)
    }
}
