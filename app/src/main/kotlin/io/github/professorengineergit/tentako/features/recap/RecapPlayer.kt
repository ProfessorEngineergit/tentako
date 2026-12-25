package io.github.professorengineergit.tentako.features.recap

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs

/** plays the video before it is a file: the pictures are drawn live, the music leads */
@Suppress("DEPRECATION")
internal class RecapPlayer(private val context: Context, private val recap: Recap, private val look: RecapLook, private val track: RecapTrack, private val avatar: Bitmap?, start: Boolean) :
    TextureView.SurfaceTextureListener, AudioManager.OnAudioFocusChangeListener {
    var playing by mutableStateOf(start)
        private set
    /** the first picture is there */
    var ready by mutableStateOf(false)
        private set
    var broken by mutableStateOf(false)
        private set
    var part by mutableFloatStateOf(0f)
        private set

    private val main = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var music: MediaPlayer? = MediaPlayer.create(context, track.file)
    private var drawing: Drawing? = null

    @Volatile private var runs = false
    /** the time shown when it stands still, seconds */
    @Volatile private var held = if (start) 0f else track.bar * 2.7f
    @Volatile private var since = 0L

    fun toggle() = if (playing) pause() else play()

    fun play() {
        if (held >= track.length - 0.1f || (!runs && part == 0f)) held = 0f
        playing = true
        if (ready) go()
    }

    private fun go() {
        audio.requestAudioFocus(this, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        music?.run { seekTo((held * 1000).toInt()); start() }
        since = SystemClock.elapsedRealtimeNanos()
        runs = true
    }

    fun pause() {
        if (runs) held = now()
        runs = false
        playing = false
        music?.run { if (isPlaying) pause() }
        audio.abandonAudioFocus(this)
    }

    private var goesOn = false

    fun grab() {
        goesOn = playing
        pause()
    }

    /** to a place in the video, 0..1 */
    fun seek(to: Float) {
        part = to.coerceIn(0.001f, 0.995f)
        held = part * track.length
    }

    fun letGo() {
        if (goesOn) play()
        goesOn = false
    }

    fun again() {
        pause()
        part = 0f
        play()
    }

    fun close() {
        pause()
        drawing?.end()
        drawing = null
        music?.release()
        music = null
    }

    override fun onAudioFocusChange(change: Int) {
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) pause()
    }

    private fun now(): Float = if (runs) held + (SystemClock.elapsedRealtimeNanos() - since) / 1e9f else held

    /** the clock is even, the music reports in steps. Only a real gap is closed */
    private fun follow() {
        val m = music ?: return
        if (!runs || !m.isPlaying) return
        val heard = m.currentPosition / 1000f
        val seen = now()
        if (heard > 0f && abs(heard - seen) > 0.09f) {
            held = heard
            since = SystemClock.elapsedRealtimeNanos()
        }
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        texture.setDefaultBufferSize(WIDTH, HEIGHT)
        drawing = Drawing(texture).also { it.start() }
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        drawing?.end()
        drawing = null
        return true
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = texture.setDefaultBufferSize(WIDTH, HEIGHT)
    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit

    private inner class Drawing(private val texture: SurfaceTexture) : Thread("recap") {
        @Volatile private var on = true

        fun end() {
            on = false
            join(2_000)
        }

        override fun run() {
            val surface = Surface(texture)
            var window: GlWindow? = null
            try {
                window = GlWindow(surface, video = false)
                val renderer = RecapRenderer(context, recap, look, track, avatar, WIDTH, HEIGHT, detail = if (look == RecapLook.TILES) 1f else 0.6f, shots = 4)
                // every scene once, unseen, so that none has to be prepared while the music plays
                for (scene in RecapScene.entries) if (on) renderer.draw((scene.ordinal * RecapTrack.BARS_PER_SCENE + 2f) * track.bar)
                main.post { ready = true; if (playing) go() }
                var last = -1f
                var slow = 0.03f
                while (on) {
                    val time = now()
                    if (time == last) { sleep(30); continue }
                    if (time >= track.length) { main.post { ended() }; sleep(60); continue }
                    last = time
                    val before = SystemClock.elapsedRealtimeNanos()
                    renderer.draw(time)
                    if (!window.show()) break
                    slow += ((SystemClock.elapsedRealtimeNanos() - before) / 1e9f - slow) * 0.08f
                    // fewer pictures per picture before it stutters
                    if (slow > 0.036f && renderer.shots > 1) { renderer.shots--; slow = 0.03f }
                    val rest = 16 - (SystemClock.elapsedRealtimeNanos() - before) / 1_000_000
                    if (rest > 0) sleep(rest)
                    main.post { follow(); if (runs) part = (time / track.length).coerceIn(0f, 1f) }
                }
            } catch (_: Exception) {
                main.post { broken = true; pause() }
            } finally {
                window?.close()
                surface.release()
            }
        }
    }

    private fun ended() {
        if (!runs) return
        pause()
        held = track.length - 1.6f
        part = 0f
    }

    companion object {
        const val WIDTH = 720
        const val HEIGHT = 1280
    }
}
