package ru.musixai.app.core.designsystem

import androidx.compose.ui.graphics.Color
import ru.musixai.app.core.model.Palette
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/** CSS `oklch(L% C h / a)` → sRGB, for the colors v1 computes at runtime (cover-fallback
 *  hues, stats hues). The static tokens are converted at build time (design/gen). */
fun oklch(lightnessPct: Float, chroma: Float, hueDeg: Float, alpha: Float = 1f): Color {
    val l0 = lightnessPct / 100f
    val h = Math.toRadians(hueDeg.toDouble())
    val a = chroma * cos(h)
    val b = chroma * sin(h)
    val l = (l0 + 0.3963377774 * a + 0.2158037573 * b).pow(3)
    val m = (l0 - 0.1055613458 * a - 0.0638541728 * b).pow(3)
    val s = (l0 - 0.0894841775 * a - 1.2914855480 * b).pow(3)
    fun gamma(x: Double) = (if (x > 0.0031308) 1.055 * x.pow(1 / 2.4) - 0.055 else 12.92 * x).coerceIn(0.0, 1.0).toFloat()
    return Color(
        gamma(4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s),
        gamma(-1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s),
        gamma(-0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s),
        alpha,
    )
}

private val HSL_RE = Regex(
    """^hsl\(\s*([+-]?\d+(?:\.\d+)?)\s*(?:,\s*|\s+)([+-]?\d+(?:\.\d+)?)%\s*(?:,\s*|\s+)([+-]?\d+(?:\.\d+)?)%\s*\)$""",
    RegexOption.IGNORE_CASE,
)

private val RGB_RE = Regex(
    """^rgb\(\s*(\d{1,3})\s*(?:,\s*|\s+)(\d{1,3})\s*(?:,\s*|\s+)(\d{1,3})\s*\)$""",
    RegexOption.IGNORE_CASE,
)

/** CSS `#rrggbb` / `#rgb` / `hsl(h, s%, l%)` / `rgb(r, g, b)` → [Color] (the server palette emits `#rrggbb` for swatches and `hsl(…)` for `palette.accent`), null when malformed. */
fun hexColor(hex: String?): Color? {
    val s = hex?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (s.startsWith('#')) {
        val body = s.substring(1)
        return when (body.length) {
            6 -> body.toLongOrNull(16)?.let { Color(0xFF000000 or it) }
            3 -> body.toLongOrNull(16)?.let { n ->
                val r = (n shr 8) and 0xF; val g = (n shr 4) and 0xF; val b = n and 0xF
                val rgb = ((r shl 4 or r) shl 16) or ((g shl 4 or g) shl 8) or (b shl 4 or b)
                Color(0xFF000000 or rgb)
            }
            else -> null
        }
    }
    HSL_RE.matchEntire(s)?.let { m ->
        val hRaw = m.groupValues[1].toFloatOrNull() ?: return null
        val sat = ((m.groupValues[2].toFloatOrNull() ?: return null) / 100f).coerceIn(0f, 1f)
        val lum = ((m.groupValues[3].toFloatOrNull() ?: return null) / 100f).coerceIn(0f, 1f)
        val h = ((hRaw % 360f) + 360f) % 360f
        val c = (1f - abs(2f * lum - 1f)) * sat
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m0 = lum - c / 2f
        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return Color(
            (r1 + m0).coerceIn(0f, 1f),
            (g1 + m0).coerceIn(0f, 1f),
            (b1 + m0).coerceIn(0f, 1f),
            1f,
        )
    }
    RGB_RE.matchEntire(s)?.let { m ->
        val r = m.groupValues[1].toIntOrNull() ?: return null
        val g = m.groupValues[2].toIntOrNull() ?: return null
        val b = m.groupValues[3].toIntOrNull() ?: return null
        return Color((r / 255f).coerceIn(0f, 1f), (g / 255f).coerceIn(0f, 1f), (b / 255f).coerceIn(0f, 1f), 1f)
    }
    return s.takeIf { it.length == 6 }?.toLongOrNull(16)?.let { Color(0xFF000000 or it) }
}

/** `oklch(from color min(l, maxLightness) c h)` — keeps chroma and hue while taming bright hues for light-theme ink and strokes (`color-and-backdrop.md`: OKLCH L ≤ 0.46). */
fun clampOklchLightness(color: Color, maxLightness: Float = 0.46f): Color {
    fun lin(v: Float): Double = if (v <= 0.04045f) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    val r = lin(color.red)
    val g = lin(color.green)
    val b = lin(color.blue)
    val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
    val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
    val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
    val okL = (0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s).toFloat()
    if (okL <= maxLightness) return color
    val okA = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s
    val okB = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s
    val chroma = hypot(okA, okB).toFloat()
    val hue = Math.toDegrees(atan2(okB, okA)).toFloat()
    return oklch(maxLightness * 100f, chroma, hue, color.alpha)
}

/** Cover-derived accent matching web's `player.tsx` / `MiniPlayer.tsx` (`palette.accent[theme]`, capped at OKLCH L 0.46 in light theme). */
fun coverAccent(palette: Palette?, dark: Boolean, fallback: Color): Color {
    val raw = hexColor(if (dark) palette?.accentDark else palette?.accentLight)
        ?: hexColor(palette?.vibrant)
        ?: hexColor(palette?.dominant)
        ?: return fallback
    return if (dark) raw else clampOklchLightness(raw, 0.46f)
}
