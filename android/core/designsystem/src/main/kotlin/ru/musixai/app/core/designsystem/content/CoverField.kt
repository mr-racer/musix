package ru.musixai.app.core.designsystem.content

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The field of colour behind an album (the owner, 2026-12-31: the background came later than the card
 * and popped in). It is made on the phone out of the picture that is already on the screen — [source],
 * the cover that was touched — and is there while that cover still flies; without one, out of the
 * [hash] of the cover. The server's own [backdrop] (the same recipe, more of the picture in it) then
 * comes over it slowly, so nothing is ever seen to appear. Another [album]'s field comes over the last one's.
 *
 * Blurred once, off the main thread, into 96 px: nothing is blurred per frame.
 */
@Composable
fun CoverField(album: Any, source: GraphicsLayer?, hash: String?, backdrop: String?, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val reduced = rememberReducedMotion()
    val layers = remember { mutableStateListOf<FieldLayer>() }
    // the album whose server picture is up: its rougher stand-in is not wanted any more
    var settled by remember { mutableStateOf<Any?>(null) }

    suspend fun lay(picture: ImageBitmap, ms: Int) {
        val l = FieldLayer(picture)
        layers += l
        if (reduced) l.shown.snapTo(1f) else l.shown.animateTo(1f, tween(ms))
        // whole now: what lies under it is not seen
        val at = layers.indexOf(l)
        if (at > 0) layers.removeRange(0, at)
    }

    LaunchedEffect(album, source ?: hash) {
        if (settled == album) return@LaunchedEffect
        val near = source?.picture() ?: hash?.let { h -> withContext(Dispatchers.Default) { BlurHash.decode(h, 24, 24) } } ?: return@LaunchedEffect
        val field = withContext(Dispatchers.Default) { colourField(near) }
        if (settled != album) lay(field.asImageBitmap(), 220)
    }
    LaunchedEffect(album, backdrop) {
        if (backdrop == null || settled == album) return@LaunchedEffect
        val got = SingletonImageLoader.get(ctx).execute(ImageRequest.Builder(ctx).data(backdrop).allowHardware(false).build()) as? SuccessResult ?: return@LaunchedEffect
        settled = album
        lay(got.image.toBitmap().asImageBitmap(), 700)
    }

    Canvas(modifier) {
        for (l in layers) {
            val w = l.picture.width
            val h = l.picture.height
            // cropped to fill, and a quarter larger: the picture's own edge stays off the screen
            val k = max(size.width / w, size.height / h) * 1.24f
            val to = IntSize((w * k).roundToInt(), (h * k).roundToInt())
            drawImage(
                l.picture, dstOffset = IntOffset(((size.width - to.width) / 2).roundToInt(), ((size.height - to.height) / 2).roundToInt()),
                dstSize = to, alpha = l.shown.value, filterQuality = FilterQuality.Medium,
            )
        }
    }
}

private class FieldLayer(val picture: ImageBitmap) { val shown = Animatable(0f) }

/** What the layer draws, as pixels one can read; null when it is gone or empty. */
private suspend fun GraphicsLayer.picture(): Bitmap? = try {
    if (isReleased || size.width <= 0 || size.height <= 0) null
    else {
        val shot = toImageBitmap().asAndroidBitmap()
        withContext(Dispatchers.Default) { shot.copy(Bitmap.Config.ARGB_8888, false) }
    }
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

private const val SIDE = 96

/** [from] as a soft field of its own colours: small, blurred, richer, its highlights tamed (`design/code/color-and-backdrop.md`). */
internal fun colourField(from: Bitmap): Bitmap {
    val small = Bitmap.createScaledBitmap(if (from.width > SIDE * 4) Bitmap.createScaledBitmap(from, SIDE * 2, SIDE * 2, true) else from, SIDE, SIDE, true)
    val px = IntArray(SIDE * SIDE)
    small.getPixels(px, 0, SIDE, 0, 0, SIDE, SIDE)
    softField(px, SIDE)
    return Bitmap.createBitmap(px, SIDE, SIDE, Bitmap.Config.ARGB_8888)
}

/** The server's `backdrop` in place: a blur of 4.6 px in 192, saturation × 1.4, luma over 0.30 growing 0.18 as fast. */
internal fun softField(px: IntArray, side: Int) {
    val ch = Array(3) { c -> FloatArray(px.size) { ((px[it] shr (16 - 8 * c)) and 0xFF) / 255f } }
    val tmp = FloatArray(px.size)
    val r = max(1, (side * 4.6f / 192f).roundToInt())
    for (c in ch) repeat(3) { box(c, tmp, side, r, across = true); box(tmp, c, side, r, across = false) }
    for (i in px.indices) {
        val grey = 0.299f * ch[0][i] + 0.587f * ch[1][i] + 0.114f * ch[2][i]
        for (c in ch) c[i] = (grey + (c[i] - grey) * 1.4f).coerceIn(0f, 1f)
        val luma = 0.2126f * ch[0][i] + 0.7152f * ch[1][i] + 0.0722f * ch[2][i]
        val k = if (luma > KNEE) (KNEE + (luma - KNEE) * 0.18f) / luma else 1f
        var out = 0xFF
        for (c in ch) out = (out shl 8) or ((c[i] * k).coerceIn(0f, 1f) * 255f).roundToInt()
        px[i] = out
    }
}

private const val KNEE = 0.30f

/** One pass of a running mean along rows ([across]) or columns, the edge pixels repeated. */
private fun box(from: FloatArray, to: FloatArray, side: Int, r: Int, across: Boolean) {
    val step = if (across) 1 else side
    val line = if (across) side else 1
    val n = 2 * r + 1
    for (l in 0 until side) {
        val o = l * line
        fun at(i: Int) = from[o + i.coerceIn(0, side - 1) * step]
        var sum = 0f
        for (i in -r..r) sum += at(i)
        for (i in 0 until side) {
            to[o + i * step] = sum / n
            sum += at(i + r + 1) - at(i - r)
        }
    }
}
