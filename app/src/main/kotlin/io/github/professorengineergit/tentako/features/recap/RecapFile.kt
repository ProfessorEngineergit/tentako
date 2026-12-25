package io.github.professorengineergit.tentako.features.recap

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.ceil

/** renders the video on the phone itself. The music goes in as it is, it was cut to the right length before */
internal object RecapFile {
    /** the second for phones whose encoder can't do the first */
    private val SIZES = listOf(1080 to 1920, 720 to 1280)
    private const val FPS = 30
    private const val BITS = 9_000_000
    private const val WAIT = 10_000L

    private fun format(width: Int, height: Int) = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
        setInteger(MediaFormat.KEY_BIT_RATE, BITS)
        setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
    }

    /** whether any encoder takes it */
    private fun works(format: MediaFormat): Boolean {
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        return try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            true
        } catch (_: Exception) {
            false
        } finally {
            codec.release()
        }
    }

    /** blocks the thread. [progress] gets 0..1 and answers whether to go on */
    fun render(context: Context, recap: Recap, look: RecapLook, track: RecapTrack, avatar: Bitmap?, target: File, progress: (Float) -> Boolean): Boolean {
        val (width, height) = SIZES.firstOrNull { (w, h) -> works(format(w, h)) } ?: SIZES.last()
        val part = File(target.path + ".part")
        part.delete()
        val format = format(width, height)
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val music = MediaExtractor()
        val muxer = MediaMuxer(part.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var window: GlWindow? = null
        var video = -1
        var audio = -1
        var done = false
        try {
            context.resources.openRawResourceFd(track.file).use { music.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            music.selectTrack(0)
            // the encoder's run-up lies before zero
            while (music.sampleTime < -1) music.advance()
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val input = encoder.createInputSurface()
            encoder.start()
            window = GlWindow(input, video = true)
            val renderer = RecapRenderer(context, recap, look, track, avatar, width, height, detail = if (look == RecapLook.TILES) 1f else 0.75f, shots = 10)
            val info = MediaCodec.BufferInfo()
            val sound = ByteBuffer.allocate(256 * 1024)

            // music up to the picture, so the file can be played while it loads
            fun play(until: Long) {
                while (audio >= 0 && music.sampleTime in 0..until) {
                    val size = music.readSampleData(sound, 0)
                    if (size < 0) return
                    muxer.writeSampleData(audio, sound, MediaCodec.BufferInfo().apply { set(0, size, music.sampleTime, MediaCodec.BUFFER_FLAG_KEY_FRAME) })
                    music.advance()
                }
            }

            fun drain(end: Boolean) {
                while (true) {
                    val i = encoder.dequeueOutputBuffer(info, if (end) WAIT else 0)
                    when {
                        i == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!end) return
                        i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            video = muxer.addTrack(encoder.outputFormat)
                            audio = muxer.addTrack(music.getTrackFormat(0))
                            muxer.start()
                        }
                        i >= 0 -> {
                            val data = encoder.getOutputBuffer(i)
                            if (data != null && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                                muxer.writeSampleData(video, data, info)
                                play(info.presentationTimeUs)
                            }
                            encoder.releaseOutputBuffer(i, false)
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                        }
                    }
                }
            }

            val frames = ceil(track.length * FPS).toInt()
            for (f in 0 until frames) {
                if (!progress(f / frames.toFloat())) return false
                renderer.draw(f / FPS.toFloat())
                window.show(f * 1_000_000_000L / FPS)
                drain(end = false)
            }
            encoder.signalEndOfInputStream()
            drain(end = true)
            play((track.length * 1_000_000).toLong())
            muxer.stop()
            done = true
        } finally {
            runCatching { window?.close() }
            runCatching { encoder.stop() }
            encoder.release()
            music.release()
            runCatching { muxer.release() }
            if (!done) part.delete()
        }
        target.delete()
        return part.renameTo(target)
    }
}
