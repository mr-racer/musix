package ru.musixai.app.core.player

import android.content.Context
import android.media.AudioAttributes as SystemAudio
import android.media.AudioFocusRequest
import android.media.AudioManager
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.OkHttpClient
import javax.inject.Inject

/**
 * The game's own player for its ten-second clips. It is not the playback service: the listener's queue, the
 * notification and the statistics never hear of it. While a game is on it holds the sound *for a time*
 * ([AudioManager.AUDIOFOCUS_GAIN_TRANSIENT]), so the music that was playing pauses by itself and goes on by
 * itself after [release]. Main thread only.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class ClipPlayer @Inject constructor(@ApplicationContext private val context: Context, private val http: OkHttpClient) {
    enum class State { Idle, Loading, Playing, Ended, Failed }

    private val _state = MutableStateFlow(State.Idle)
    val state: StateFlow<State> = _state
    private var exo: ExoPlayer? = null
    private var ready: String? = null
    private val audio = context.getSystemService(AudioManager::class.java)
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(SystemAudio.Builder().setUsage(SystemAudio.USAGE_GAME).setContentType(SystemAudio.CONTENT_TYPE_MUSIC).build())
        // a call, another player: the clip gives way and does not come back by itself
        .setOnAudioFocusChangeListener { if (it == AudioManager.AUDIOFOCUS_LOSS || it == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) stop() }
        .build()
    private var held = false

    private fun player(): ExoPlayer = exo ?: ExoPlayer.Builder(context, DefaultMediaSourceFactory(OkHttpDataSource.Factory(http)))
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_GAME).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), false)
        .setHandleAudioBecomingNoisy(true)
        .build().also { p ->
            exo = p
            p.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) { if (isPlaying) _state.value = State.Playing else if (_state.value == State.Playing) _state.value = State.Idle }
                override fun onPlaybackStateChanged(s: Int) { if (s == Player.STATE_ENDED) _state.value = State.Ended }
                override fun onPlayerError(error: PlaybackException) { ready = null; _state.value = State.Failed }
            })
        }

    /** Loads a clip ahead: it starts at once when its question comes. */
    fun prepare(url: String) {
        if (ready == url) return
        ready = url
        _state.value = State.Idle
        player().run { playWhenReady = false; setMediaItem(MediaItem.fromUri(url)); prepare() }
    }

    /** Plays [url] from its beginning; the second time too. */
    fun play(url: String) {
        if (!held) held = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (!held) { _state.value = State.Failed; return }
        prepare(url)
        if (_state.value != State.Playing) _state.value = State.Loading
        player().run { seekTo(0); play() }
    }

    fun stop() { exo?.pause(); if (_state.value == State.Loading) _state.value = State.Idle }

    /** How much of the clip is still to come, 1 → 0; whole while nothing has played. */
    fun left(): Float {
        val p = exo ?: return 1f
        if (_state.value == State.Ended) return 0f
        val d = p.duration.takeIf { it > 0 } ?: return 1f
        return (1f - p.currentPosition.toFloat() / d).coerceIn(0f, 1f)
    }

    /** The game is over: the sound goes back to whoever had it. */
    fun release() {
        exo?.release(); exo = null; ready = null
        if (held) { audio.abandonAudioFocusRequest(focus); held = false }
        _state.value = State.Idle
    }
}
