package ru.musixai.app.core.designsystem.gesture

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView

/** Only deliberate gestures use this vocabulary; navigation and automatic events are silent. */
enum class HapticCue {
    Tick, ToggleOn, ToggleOff, Threshold, ThresholdOff, Lift, Drop, Confirm, Reject,
    /** A short, clearly felt click under a press that acts at once (play and pause on the cover):
     *  the toggle cues are too faint on many phones for it. */
    Press,
}

/**
 * Custom tactile patterns built from Android VibrationEffect.Composition primitives (API 30/31+),
 * with waveform and [HapticCue] fallbacks (owner, 2026-11-26: stock cues feel too uniform).
 * Same gate (45 ms for single ticks, 120 ms for composite patterns); only from a finger.
 */
enum class HapticPattern(internal val fallback: HapticCue, internal val fastGate: Boolean = false) {
    Notch(HapticCue.Tick, fastGate = true),
    Detent(HapticCue.Confirm),
    Crinkle(HapticCue.Drop),
    Slap(HapticCue.Drop),
    Pull(HapticCue.Threshold),
    Scrub(HapticCue.Tick, fastGate = true),
    Peak(HapticCue.Confirm),
    Group(HapticCue.Tick, fastGate = true),
    Edge(HapticCue.Reject),
    Turn(HapticCue.Tick),
    Create(HapticCue.Confirm),
    Press(HapticCue.Press),
    Page(HapticCue.Tick),
    /** Subtle spring-winding micro-tick as the user pulls a tab swipe against resistance. */
    Tension(HapticCue.Tick, fastGate = true),
    /** Crisp physical detent when a swipe overcomes resistance and commits the page change. */
    PageBreak(HapticCue.Threshold),
    /** Soft release when a swipe retreats below the commit threshold without switching. */
    TensionRelease(HapticCue.ThresholdOff, fastGate = true),
    /** Gentle inward breath when a tapped question or chip launches into the assistant orb. */
    Absorb(HapticCue.Tick),
}

/** A shared gate prevents separate controls from producing a burst of haptics. */
internal class HapticGate(private val clock: () -> Long) {
    private val previous = mutableMapOf<HapticCue, Long>()
    private val previousPattern = mutableMapOf<HapticPattern, Long>()

    fun accept(cue: HapticCue, enabled: Boolean, fromUser: Boolean): Boolean {
        if (!enabled || !fromUser) return false
        val now = clock()
        val interval = if (cue == HapticCue.Tick) 45L else 120L
        if (previous[cue]?.let { now - it < interval } == true) return false
        previous[cue] = now
        return true
    }

    fun accept(pattern: HapticPattern, enabled: Boolean, fromUser: Boolean): Boolean {
        if (!enabled || !fromUser) return false
        val now = clock()
        val interval = if (pattern.fastGate) 45L else 120L
        if (previousPattern[pattern]?.let { now - it < interval } == true) return false
        previousPattern[pattern] = now
        return true
    }
}

@Stable
class Haptics internal constructor(
    private val emit: (HapticCue, Boolean) -> Unit,
    private val emitPattern: (HapticPattern, Boolean) -> Unit = { p, u -> emit(p.fallback, u) },
) {
    fun perform(cue: HapticCue, fromUser: Boolean) = emit(cue, fromUser)
    fun perform(pattern: HapticPattern, fromUser: Boolean) = emitPattern(pattern, fromUser)
}

val LocalMusixHaptics = staticCompositionLocalOf { Haptics({ _, _ -> }) }

/** Platform haptics honour system settings (VibrationAttributes.USAGE_TOUCH on API 33+). */
@Composable
fun ProvideMusixHaptics(enabled: Boolean, content: @Composable () -> Unit) {
    val platform = LocalHapticFeedback.current
    val view = LocalView.current
    val context = LocalContext.current
    val currentEnabled = rememberUpdatedState(enabled)
    val gate = remember { HapticGate(SystemClock::uptimeMillis) }
    val vibrator = remember(context) { obtainVibrator(context) }
    val haptics = remember(platform, view, gate, vibrator) {
        fun performCueRaw(cue: HapticCue) {
            if (Build.VERSION.SDK_INT >= 34) {
                if (cue == HapticCue.ThresholdOff) view.performHapticFeedback(HapticFeedbackConstants.GESTURE_THRESHOLD_DEACTIVATE)
                else platform.performHapticFeedback(when (cue) {
                    HapticCue.Tick -> HapticFeedbackType.SegmentTick
                    HapticCue.ToggleOn -> HapticFeedbackType.ToggleOn
                    HapticCue.ToggleOff -> HapticFeedbackType.ToggleOff
                    HapticCue.Threshold -> HapticFeedbackType.GestureThresholdActivate
                    HapticCue.ThresholdOff -> error("Handled by the platform view")
                    HapticCue.Lift -> HapticFeedbackType.LongPress
                    HapticCue.Drop -> HapticFeedbackType.GestureEnd
                    HapticCue.Confirm -> HapticFeedbackType.Confirm
                    HapticCue.Reject -> HapticFeedbackType.Reject
                    HapticCue.Press -> HapticFeedbackType.ContextClick
                })
            } else {
                view.performHapticFeedback(legacyHaptic(cue, Build.VERSION.SDK_INT))
            }
        }
        Haptics(
            emit = { cue, fromUser ->
                if (gate.accept(cue, currentEnabled.value && view.hasWindowFocus(), fromUser)) {
                    performCueRaw(cue)
                }
            },
            emitPattern = { pattern, fromUser ->
                if (gate.accept(pattern, currentEnabled.value && view.hasWindowFocus(), fromUser)) {
                    if (!vibratePattern(vibrator, pattern)) {
                        performCueRaw(pattern.fallback)
                    }
                }
            },
        )
    }
    CompositionLocalProvider(LocalMusixHaptics provides haptics, content = content)
}

private fun obtainVibrator(context: Context): Vibrator? = runCatching {
    if (Build.VERSION.SDK_INT >= 31) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
}.getOrNull()?.takeIf { it.hasVibrator() }

private fun vibratePattern(vibrator: Vibrator?, pattern: HapticPattern): Boolean {
    if (vibrator == null) return false
    val effect = buildPatternEffect(vibrator, pattern) ?: return false
    return runCatching {
        if (Build.VERSION.SDK_INT >= 33) {
            val attrs = VibrationAttributes.Builder().setUsage(VibrationAttributes.USAGE_TOUCH).build()
            vibrator.vibrate(effect, attrs)
        } else if (Build.VERSION.SDK_INT >= 26) {
            vibrator.vibrate(effect)
        } else {
            return false
        }
        true
    }.getOrDefault(false)
}

private fun buildPatternEffect(vibrator: Vibrator, pattern: HapticPattern): VibrationEffect? {
    if (Build.VERSION.SDK_INT >= 30) {
        val steps = compositionSteps(pattern)
        val ids = steps.map { it.primitive }.distinct().toIntArray()
        if (ids.isNotEmpty() && runCatching { vibrator.areAllPrimitivesSupported(*ids) }.getOrDefault(false)) {
            val comp = VibrationEffect.startComposition()
            for (s in steps) comp.addPrimitive(s.primitive, s.scale, s.delayMs)
            return comp.compose()
        }
    }
    if (Build.VERSION.SDK_INT >= 26) {
        val (timings, amps) = waveformFallback(pattern)
        return runCatching { VibrationEffect.createWaveform(timings, amps, -1) }.getOrNull()
    }
    return null
}

private data class PrimStep(val primitive: Int, val scale: Float, val delayMs: Int)

private fun compositionSteps(pattern: HapticPattern): List<PrimStep> {
    if (Build.VERSION.SDK_INT < 30) return emptyList()
    val tick = VibrationEffect.Composition.PRIMITIVE_TICK
    val click = VibrationEffect.Composition.PRIMITIVE_CLICK
    val quickRise = VibrationEffect.Composition.PRIMITIVE_QUICK_RISE
    val slowRise = VibrationEffect.Composition.PRIMITIVE_SLOW_RISE
    val quickFall = VibrationEffect.Composition.PRIMITIVE_QUICK_FALL
    val lowTick = if (Build.VERSION.SDK_INT >= 31) VibrationEffect.Composition.PRIMITIVE_LOW_TICK else tick
    val thud = if (Build.VERSION.SDK_INT >= 31) VibrationEffect.Composition.PRIMITIVE_THUD else click
    return when (pattern) {
        HapticPattern.Notch -> listOf(PrimStep(tick, 0.45f, 0))
        HapticPattern.Detent -> listOf(PrimStep(lowTick, 0.7f, 0), PrimStep(click, 0.85f, 26))
        HapticPattern.Crinkle -> listOf(
            PrimStep(tick, 0.25f, 0), PrimStep(tick, 0.42f, 38), PrimStep(tick, 0.30f, 22),
            PrimStep(tick, 0.55f, 46), PrimStep(tick, 0.34f, 30), PrimStep(tick, 0.50f, 54),
            PrimStep(quickFall, 0.40f, 40),
        )
        HapticPattern.Slap -> listOf(PrimStep(slowRise, 0.22f, 0), PrimStep(thud, 0.60f, 300))
        HapticPattern.Pull -> listOf(PrimStep(quickRise, 0.55f, 0), PrimStep(click, 1.0f, 10))
        HapticPattern.Scrub -> listOf(PrimStep(tick, 0.30f, 0))
        HapticPattern.Peak -> listOf(PrimStep(click, 0.75f, 0), PrimStep(tick, 0.30f, 34))
        HapticPattern.Group -> listOf(PrimStep(tick, 0.55f, 0))
        HapticPattern.Edge -> listOf(PrimStep(thud, 0.70f, 0))
        HapticPattern.Turn -> listOf(PrimStep(quickFall, 0.50f, 0), PrimStep(tick, 0.40f, 60))
        HapticPattern.Create -> listOf(PrimStep(click, 0.60f, 0), PrimStep(click, 1.0f, 70))
        HapticPattern.Press -> listOf(PrimStep(click, 0.70f, 0))
        HapticPattern.Page -> listOf(PrimStep(quickFall, 0.35f, 0), PrimStep(tick, 0.30f, 34))
        HapticPattern.Tension -> listOf(PrimStep(lowTick, 0.34f, 0))
        HapticPattern.PageBreak -> listOf(PrimStep(quickRise, 0.55f, 0), PrimStep(click, 0.90f, 12))
        HapticPattern.TensionRelease -> listOf(PrimStep(quickFall, 0.30f, 0))
        HapticPattern.Absorb -> listOf(PrimStep(quickRise, 0.40f, 0), PrimStep(tick, 0.50f, 40))
    }
}

private fun waveformFallback(pattern: HapticPattern): Pair<LongArray, IntArray> = when (pattern) {
    HapticPattern.Notch -> longArrayOf(0, 6) to intArrayOf(0, 110)
    HapticPattern.Detent -> longArrayOf(0, 8, 26, 12) to intArrayOf(0, 140, 0, 210)
    HapticPattern.Crinkle -> longArrayOf(0, 5, 38, 6, 22, 5, 46, 8, 30, 5, 54, 7, 40, 14) to intArrayOf(0, 70, 0, 110, 0, 80, 0, 145, 0, 90, 0, 130, 0, 105)
    HapticPattern.Slap -> longArrayOf(0, 4, 60, 4, 60, 4, 170, 18) to intArrayOf(0, 40, 0, 55, 0, 70, 0, 165)
    HapticPattern.Pull -> longArrayOf(0, 10, 16, 12) to intArrayOf(0, 140, 0, 240)
    HapticPattern.Scrub -> longArrayOf(0, 4) to intArrayOf(0, 75)
    HapticPattern.Peak -> longArrayOf(0, 10, 34, 5) to intArrayOf(0, 190, 0, 80)
    HapticPattern.Group -> longArrayOf(0, 6) to intArrayOf(0, 135)
    HapticPattern.Edge -> longArrayOf(0, 16) to intArrayOf(0, 175)
    HapticPattern.Turn -> longArrayOf(0, 8, 60, 6) to intArrayOf(0, 125, 0, 100)
    HapticPattern.Create -> longArrayOf(0, 8, 70, 14) to intArrayOf(0, 150, 0, 245)
    HapticPattern.Press -> longArrayOf(0, 8) to intArrayOf(0, 175)
    HapticPattern.Page -> longArrayOf(0, 6, 34, 5) to intArrayOf(0, 90, 0, 75)
    HapticPattern.Tension -> longArrayOf(0, 4) to intArrayOf(0, 72)
    HapticPattern.PageBreak -> longArrayOf(0, 8, 12, 12) to intArrayOf(0, 130, 0, 225)
    HapticPattern.TensionRelease -> longArrayOf(0, 6) to intArrayOf(0, 70)
    HapticPattern.Absorb -> longArrayOf(0, 6, 40, 9) to intArrayOf(0, 110, 0, 155)
}

internal fun legacyHaptic(cue: HapticCue, sdk: Int): Int = when (cue) {
    HapticCue.Confirm -> if (sdk >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
    HapticCue.Reject -> if (sdk >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
    HapticCue.Lift -> HapticFeedbackConstants.LONG_PRESS
    HapticCue.Threshold -> if (sdk >= 30) HapticFeedbackConstants.GESTURE_START else HapticFeedbackConstants.LONG_PRESS
    HapticCue.Drop -> if (sdk >= 30) HapticFeedbackConstants.GESTURE_END else HapticFeedbackConstants.VIRTUAL_KEY
    HapticCue.ToggleOn -> HapticFeedbackConstants.VIRTUAL_KEY
    HapticCue.Press -> HapticFeedbackConstants.CONTEXT_CLICK
    HapticCue.Tick, HapticCue.ToggleOff, HapticCue.ThresholdOff -> HapticFeedbackConstants.CLOCK_TICK
}
