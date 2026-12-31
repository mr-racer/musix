package ru.musixai.app.core.designsystem.content

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.innerShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImagePainter
import coil3.compose.SubcomposeAsyncImage
import coil3.compose.rememberAsyncImagePainter
import coil3.decode.DataSource
import kotlinx.coroutines.delay
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.oklch
import ru.musixai.app.core.model.Image as CoverImage
import kotlin.math.roundToInt

private val DevelopEasing = CubicBezierEasing(0.2f, 0.75f, 0.25f, 1f)
private const val DEVELOP_MS = 540
private val developedUrls = android.util.LruCache<String, Boolean>(512)

/**
 * Album/artist cover: picks the server's variant nearest the drawn size, renders a blurhash
 * while loading, and falls back to the deterministic gradient with two initials when absent.
 *
 * When [develop] is true (library walls and grids, matching web `WallCover`), covers arrive
 * organically: instant palette tint + off-main-thread blurhash with a gentle light sweep, then
 * a staggered optical unblur (`11 dp -> 0 dp` on API 31+, `scale 1.055 -> 1.0`, `alpha 0 -> 1`).
 * Covers already in memory cache or previously developed appear at once with zero GPU cost at rest.
 */
@Composable
fun Cover(
    image: CoverImage?,
    title: String,
    artist: String,
    modifier: Modifier = Modifier,
    size: Dp? = 44.dp,
    radius: Dp? = null,
    shadow: Boolean = true,
    develop: Boolean = false,
    waveDelayMs: Int = 0,
) {
    val dark = MusixTheme.isDark
    val br = radius ?: when { size == null -> 14.dp; size > 100.dp -> 14.dp; size > 60.dp -> 10.dp; else -> 8.dp }
    val shape = RoundedCornerShape(br)
    val px = with(LocalDensity.current) { ((size ?: 320.dp).toPx()).roundToInt() }
    val box = (if (size != null) modifier.size(size) else modifier.fillMaxWidth().aspectRatio(1f))
        .then(if (shadow) Modifier.dropShadow(shape, Shadow(radius = 8.dp, color = if (dark) Color(0x8C000000) else Color(0x21281E3C), offset = DpOffset(0.dp, 3.dp))) else Modifier)
        .clip(shape)
    Box(box) {
        val url = image?.url(px)
        if (url == null) {
            Fallback(title, artist, size)
        } else if (develop) {
            DevelopingCoverImage(
                url = url,
                image = image,
                title = title,
                artist = artist,
                size = size,
                waveDelayMs = waveDelayMs,
            )
        } else {
            SubcomposeAsyncImage(
                model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                loading = { image.blurhash?.let { Blurhash(it) } ?: Fallback(title, artist, size) },
                error = { Fallback(title, artist, size) },
            )
        }
        Box(Modifier.fillMaxSize()
            .innerShadow(shape, Shadow(radius = 0.dp, color = if (dark) Color(0x24FFFFFF) else Color(0xD9FFFFFF), offset = DpOffset(0.dp, 1.dp)))
            .innerShadow(shape, Shadow(radius = 0.dp, spread = 1.dp, color = if (dark) Color(0x80000000) else Color(0x14000000))))
    }
}

@Composable
private fun DevelopingCoverImage(
    url: String,
    image: CoverImage,
    title: String,
    artist: String,
    size: Dp?,
    waveDelayMs: Int,
) {
    val reduced = rememberReducedMotion()
    val painter = rememberAsyncImagePainter(url)
    val state by painter.state.collectAsState()
    val alreadySeen = remember(url) { developedUrls.get(url) == true }
    val progress = remember(url) { Animatable(if (alreadySeen) 1f else 0f) }
    var settled by remember(url) { mutableStateOf(alreadySeen) }

    LaunchedEffect(url, state is AsyncImagePainter.State.Success) {
        val s = state as? AsyncImagePainter.State.Success ?: return@LaunchedEffect
        if (settled) return@LaunchedEffect
        if (reduced || alreadySeen || s.result.dataSource == DataSource.MEMORY_CACHE) {
            progress.snapTo(1f)
            developedUrls.put(url, true)
            settled = true
        } else {
            if (waveDelayMs > 0) delay(waveDelayMs.toLong())
            progress.animateTo(1f, tween(DEVELOP_MS, easing = DevelopEasing))
            developedUrls.put(url, true)
            settled = true
        }
    }

    if (state is AsyncImagePainter.State.Error) {
        Fallback(title, artist, size)
        return
    }

    // a cover seen before may have left the memory: it too waits under its placeholder, never see-through
    if (!settled || state !is AsyncImagePainter.State.Success) {
        CoverWait(image = image, title = title, artist = artist, size = size, moving = state !is AsyncImagePainter.State.Success)
    }

    val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    Image(
        painter = painter,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val t = progress.value
                if (t >= 0.999f) {
                    alpha = 1f
                    scaleX = 1f
                    scaleY = 1f
                    renderEffect = null
                } else {
                    alpha = (t / 0.72f).coerceIn(0f, 1f)
                    val s = 1.055f - 0.055f * t
                    scaleX = s
                    scaleY = s
                    if (canBlur) {
                        val r = (1f - t) * 11.dp.toPx()
                        renderEffect = if (r > 0.5f) BlurEffect(r, r, TileMode.Clamp) else null
                    }
                }
            },
    )
}

/**
 * «Обложка в пути»: what stands in a cover's place until it comes, and over it while another is being
 * fetched. Opaque (a stack's covers must not show through each other): the palette's tint, the blurhash,
 * and while it is [moving] a soft light passing over it. Nothing runs when it is not.
 */
@Composable
fun CoverWait(
    image: CoverImage?,
    title: String,
    artist: String,
    size: Dp?,
    moving: Boolean,
    modifier: Modifier = Modifier,
) {
    val dark = MusixTheme.isDark
    val reduced = rememberReducedMotion()
    val tint = remember(image?.palette, dark) {
        val hex = image?.palette?.muted?.takeIf { it.isNotBlank() } ?: image?.palette?.dominant
        hex?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() }
    }
    val ground = if (dark) Color(0xFF1D1D24) else Color(0xFFE7E6EE)
    val base = tint?.copy(alpha = if (dark) 0.62f else 0.42f)?.compositeOver(ground) ?: ground
    val glow = if (dark) Color(0x1EFFFFFF) else Color(0x75FFFFFF)
    val sweep = if (!reduced && moving) {
        val inf = rememberInfiniteTransition(label = "covph")
        inf.animateFloat(-1f, 2f, infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Restart), label = "sw")
    } else null

    Box(
        modifier
            .fillMaxSize()
            .background(base)
            .drawWithContent {
                drawContent()
                val v = sweep?.value ?: return@drawWithContent
                val w = size?.toPx() ?: this.size.width
                val span = this.size.width
                drawRect(
                    Brush.linearGradient(
                        0f to Color.Transparent,
                        0.5f to glow,
                        1f to Color.Transparent,
                        start = Offset(v * span * 1.4f - w * 0.65f, 0f),
                        end = Offset(v * span * 1.4f, this.size.height * 0.45f),
                    )
                )
            },
    ) {
        val hash = image?.blurhash
        if (hash != null) {
            Blurhash(hash)
        } else if (tint == null) {
            Fallback(title, artist, size)
        }
    }
}

@Composable
private fun Fallback(title: String, artist: String, size: Dp?) {
    val hue = (((title.firstOrNull()?.code ?: 65) * 37 + (artist.firstOrNull()?.code ?: 65) * 17) % 360).toFloat()
    Box(
        Modifier.fillMaxSize().background(Brush.linearGradient(listOf(oklch(38f, 0.13f, hue), oklch(52f, 0.18f, (hue + 45) % 360)))),
        contentAlignment = Alignment.Center,
    ) {
        Text(title.ifEmpty { "?" }.take(2).uppercase(), style = MusixTheme.type.label.copy(
            fontSize = if ((size ?: 200.dp) > 60.dp) 22.sp else 12.sp, fontWeight = FontWeight.Bold, color = Color(0xA6FFFFFF), letterSpacing = 0.5.sp))
    }
}

private val blurhashes = android.util.LruCache<String, Bitmap>(256)

/** The placeholder decode runs off the main thread (a grid scroll shows dozens at once). */
@Composable
fun Blurhash(hash: String) {
    val bmp by androidx.compose.runtime.produceState(blurhashes.get(hash), hash) {
        if (value == null) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            BlurHash.decode(hash, 24, 24)?.also { blurhashes.put(hash, it) }
        }
    }
    bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
}

/** v1 `MosaicCover`: the first 1-4 track covers of a playlist; three = the first full width. */
@Composable
fun MosaicCover(images: List<CoverImage?>, modifier: Modifier = Modifier, size: Dp? = 160.dp, radius: Dp = 12.dp, develop: Boolean = false) {
    val shape = RoundedCornerShape(radius)
    val n = images.size.coerceAtMost(4)
    val box = (if (size != null) modifier.size(size) else modifier.fillMaxWidth().aspectRatio(1f)).clip(shape)
    if (n == 0) {
        Box(box.background(Brush.linearGradient(listOf(Color(0x387C5BFF), Color(0x24FF78C8)))), contentAlignment = Alignment.Center) {
            Text("\u266B", style = MusixTheme.type.body.copy(fontSize = ((size ?: 160.dp).value * 0.34f).sp, color = Color(0x73FFFFFF)))
        }
        return
    }
    androidx.compose.foundation.layout.Column(box.background(Color(0x66000000)), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(1.dp)) {
        val rows: List<List<CoverImage?>> = when (n) { 1 -> listOf(images.take(1)); 2 -> listOf(images.take(2)); 3 -> listOf(images.take(1), images.subList(1, 3)); else -> listOf(images.take(2), images.subList(2, 4)) }
        for (row in rows) {
            androidx.compose.foundation.layout.Row(Modifier.weight(1f), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(1.dp)) {
                for (img in row) Cover(img, "", "", Modifier.weight(1f).fillMaxSize(), size = null, radius = 0.dp, shadow = false, develop = develop)
            }
        }
    }
}
