package ru.musixai.app.core.model

/**
 * A part of the sound field: what it is called ([sure] false: heard, but only described), how high it
 * sounds ([y] 0…1), the seconds it stands on the screen ([lanes], from–to pairs) and a drum's hits
 * (time–force pairs).
 */
class FieldPart(
    val kind: String,
    val key: String,
    val label: String,
    val sure: Boolean,
    val y: Float,
    val lanes: FloatArray,
    val hits: FloatArray,
)

/**
 * The sound field (`GET /tracks/{id}/sound/field`): for every 1/[fps] s of the song, each part's light
 * and how its sound is spread between the ears. [light] is `uint8[parts][6][frames]`: the light, then
 * five zones from the left ear to the right.
 */
class SoundField(val fps: Int, val frames: Int, val parts: List<FieldPart>, private val light: ByteArray, private val start: Int = 0) {
    /** Channel 0 is the light, 1…5 the zones; 0…1. */
    fun at(part: Int, channel: Int, frame: Int): Float =
        (light[start + (part * CHANNELS + channel) * frames + frame].toInt() and 0xFF) / 255f

    companion object { const val CHANNELS = 6 }
}
