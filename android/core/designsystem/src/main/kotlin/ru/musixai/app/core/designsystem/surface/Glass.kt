package ru.musixai.app.core.designsystem.surface

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import ru.musixai.app.core.designsystem.MusixTheme

/**
 * How much of the world a piece of glass lets through (the owner, 2026-11-15: Kyant0's
 * AndroidLiquidGlass — «похоже на Apple», instead of Haze's optics).
 *
 * Two glasses, picked by purpose (the owner, 2026-11-15: «два стекла и выбирать в зависимости от
 * предназначения»):
 *
 * **Clear** — for a control or a lone element, where nothing is read: the world through it almost as is.
 * - [Chip] — buttons and capsules (`.lg` of the web): a thin blur and a strong lens at the rim.
 * - [Clear] — a large surface one looks through, with nothing to read on it.
 *
 * **Matte** — for words: a denser body, so the text holds over any cover.
 * - [Label] — a small chip that says a phrase (a hint, the time while scrubbing, a part's name).
 * - [Deep] — a sheet one reads from (about the song, the assistant, the queue).
 * - [Plate] — a plate over its own soft picture ([MattePlate]): what is behind is known and light, so in the
 *   light theme the body may be thinner and the picture's colour still reaches the eye.
 *
 * The matte light bodies are denser than the dark ones: a dark cover through white glass turns it
 * to a muddy grey that dark text loses on; a light one through dark glass does not.
 */
enum class GlassTone(internal val blur: Dp, internal val lensHeight: Dp, internal val lensAmount: Dp, internal val dark: Color, internal val light: Color) {
    Chip(4.dp, 16.dp, 32.dp, Color(0x5C181820), Color(0x99FFFFFF)),
    Clear(6.dp, 24.dp, 48.dp, Color(0x42181820), Color(0x80F4F3FA)),
    Label(6.dp, 16.dp, 32.dp, Color(0x75181820), Color(0xC2FFFFFF)),
    Deep(10.dp, 24.dp, 48.dp, Color(0x6E141420), Color(0xC9F4F3FA)),
    Plate(9.dp, 24.dp, 48.dp, Color(0x6E141420), Color(0x8FFCFBFF)),
}

/** The lens of the small tones keeps its depth off: a chip is too thin to show a rim of depth. */
private val GlassTone.small get() = this == GlassTone.Chip || this == GlassTone.Label

/** The picture glass is made of: what is drawn under it, recorded into one layer. */
internal val LocalGlassSource = staticCompositionLocalOf<LayerBackdrop?> { null }

/** Records [background] for the glass inside [content] (its siblings above, never its own foreground). */
@Composable
fun GlassScene(
    modifier: Modifier = Modifier,
    background: @Composable BoxScope.() -> Unit = {
        Box(Modifier.matchParentSize().background(MusixTheme.colors.bg))
    },
    content: @Composable BoxScope.() -> Unit,
) {
    val source = rememberLayerBackdrop()
    Box(modifier) {
        // glass drawn inside the recorded picture would read itself: the background gets none
        CompositionLocalProvider(LocalGlassSource provides null) {
            Box(Modifier.matchParentSize().layerBackdrop(source), content = background)
        }
        CompositionLocalProvider(LocalGlassSource provides source) { content() }
    }
}

/**
 * A picture of its own for glass that lives inside another recorded picture (a sheet host, a scene),
 * where the shared source is cut off so glass never reads itself — the cover under its play button,
 * the stage under its hint. Record the picture with [glassSource]; the glass must stay outside it.
 */
@Composable
fun rememberGlassSource(): LayerBackdrop = rememberLayerBackdrop()

fun Modifier.glassSource(source: LayerBackdrop): Modifier = layerBackdrop(source)

/** The glass inside [content] reads [source] (recorded by [glassSource] on a sibling, never an ancestor). */
@Composable
fun ProvideGlassSource(source: LayerBackdrop, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalGlassSource provides source, content = content)

/**
 * Liquid glass of the given [tone] in [shape]. Without a [source] (outside a [GlassScene], or
 * inside the picture it would read) it is the same surface without the world behind it; under
 * Android 12 there is no blur, under 13 no lens — the body then carries the separation.
 */
fun Modifier.liquidGlass(
    shape: Shape,
    tone: GlassTone = GlassTone.Chip,
    shadow: Boolean = true,
    source: LayerBackdrop? = null,
    onArt: Boolean = false,
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
): Modifier = liquidGlass({ shape }, tone, shadow, source, onArt, layerBlock = layerBlock)

/** The same glass with a shape read as it draws — a corner that changes every frame (a morph)
 *  without a recomposition. The lens needs a corner-based shape. [art], when given, is read as it
 *  draws and overrides [onArt]: 0 the page's own glass, 1 the dark glass over artwork, in between a
 *  blend — a button whose ground changes (the cover scrolls away under it) moves between the two
 *  instead of switching in one frame (the owner, 2026-11-24). [layerBlock] transforms the glass on
 *  the GPU while inversely transforming its backdrop sampling so moving/stretching glass refracts
 *  the live world beneath it at sub-pixel precision without relayout or RenderEffect rebuilds. */
fun Modifier.liquidGlass(
    shape: () -> Shape,
    tone: GlassTone = GlassTone.Chip,
    shadow: Boolean = true,
    source: LayerBackdrop? = null,
    onArt: Boolean = false,
    art: (() -> Float)? = null,
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
): Modifier = composed {
    // glass laid over artwork stays dark in both themes (the web's `.lg.on-art`)
    val themeDark = MusixTheme.isDark
    val dark = themeDark || onArt
    val from = source ?: LocalGlassSource.current
    val reach = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    // without the blur behind it the body has to hide what it would have softened
    fun bodyOf(c: Color) = if (from == null || !reach) c.copy(alpha = (c.alpha + 0.42f).coerceAtMost(0.94f)) else c
    val fixed = bodyOf(if (dark) tone.dark else tone.light)
    val plain = bodyOf(if (themeDark) tone.dark else tone.light)
    val onArtBody = bodyOf(tone.dark)
    val k: () -> Float = if (art == null) ({ if (dark) 1f else 0f }) else ({ if (themeDark) 1f else art().coerceIn(0f, 1f) })
    val body: () -> Color = if (art == null) ({ fixed }) else ({ lerpColor(plain, onArtBody, k()) })
    if (from == null) {
        // clipped as before (its content stays inside); the body drawn from the live shape
        val live = object : Shape {
            override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = shape().createOutline(size, layoutDirection, density)
        }
        this.then(if (layerBlock != null) Modifier.graphicsLayer(layerBlock) else Modifier)
            .clip(live)
            .drawBehind { drawOutline(shape().createOutline(size, layoutDirection, this), body()) }
    } else {
        this.drawBackdrop(
            backdrop = from,
            shape = shape,
            effects = {
                vibrancy()
                blur(tone.blur.toPx())
                lens(tone.lensHeight.toPx(), tone.lensAmount.toPx(), depthEffect = !tone.small)
            },
            highlight = { Highlight.Default },
            shadow = if (shadow) ({ Shadow(radius = 24.dp, color = Color.Black.copy(alpha = 0.10f + 0.18f * k())) }) else null,
            layerBlock = layerBlock,
            onDrawSurface = { drawRect(body()) },
        )
    }
}

/** A box of liquid glass ([GlassTone.Chip] unless told otherwise) over [GlassScene]'s picture. */
@Composable
fun LiquidGlass(
    modifier: Modifier = Modifier,
    radius: Dp = 22.dp,
    tone: GlassTone = GlassTone.Chip,
    onArt: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    Box(modifier.liquidGlass(shape, tone, onArt = onArt).clip(shape), content = content)
}

/** Text and glyph colour on liquid glass: light on the dark body, near-black on the light one. */
@Composable
fun glassInk(onArt: Boolean = false, soft: Boolean = false): Color =
    if (onArt || MusixTheme.isDark) Color.White.copy(alpha = if (soft) 0.76f else 0.92f)
    else Color(0xFF161422).copy(alpha = if (soft) 0.72f else 0.92f)
