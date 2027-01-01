package io.github.sikamikanikobg.hark.audio

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** PCM to a small .m4a (32 kbit/s: 20 s is about 80 KB), lifted to a level a phone speaker can play. */
object Aac {
    /** A clip back to PCM, at the level it was written with. */
    fun read(file: File): ShortArray {
        val from = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            from.setDataSource(file.path)
            val format = from.getTrackFormat(0)
            from.selectTrack(0)
            val c = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!).also { codec = it }
            c.configure(format, null, null, 0)
            c.start()
            val out = java.io.ByteArrayOutputStream()
            val info = MediaCodec.BufferInfo()
            var ended = false
            while (true) {
                if (!ended) {
                    val i = c.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val n = from.readSampleData(c.getInputBuffer(i)!!, 0)
                        ended = n < 0
                        c.queueInputBuffer(i, 0, max(0, n), max(0L, from.sampleTime), if (ended) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                        if (!ended) from.advance()
                    }
                }
                val o = c.dequeueOutputBuffer(info, 10_000)
                if (o < 0) continue
                if (info.size > 0) {
                    val b = c.getOutputBuffer(o)!!
                    out.write(ByteArray(info.size).also { b.position(info.offset); b.get(it) })
                }
                c.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
            val s = java.nio.ByteBuffer.wrap(out.toByteArray()).order(ByteOrder.nativeOrder()).asShortBuffer()
            return ShortArray(s.remaining()).also { s.get(it) }
        } finally {
            codec?.release()
            from.release()
        }
    }

    fun write(pcm: ShortArray, file: File) {
        var top = 1
        for (s in pcm) top = max(top, abs(s.toInt()))
        val gain = min(12f, 26_000f / top).coerceAtLeast(1f)

        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 32_000)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        val muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var track = -1
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val info = MediaCodec.BufferInfo()
            var pos = 0
            var ended = false
            while (true) {
                if (!ended) {
                    val i = codec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val buf = codec.getInputBuffer(i)!!.order(ByteOrder.nativeOrder())
                        buf.clear()
                        val n = min(buf.remaining() / 2, pcm.size - pos)
                        repeat(n) { buf.putShort((pcm[pos + it] * gain).toInt().coerceIn(-32768, 32767).toShort()) }
                        ended = pos + n >= pcm.size
                        codec.queueInputBuffer(i, 0, n * 2, pos * 1_000_000L / RATE, if (ended) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                        pos += n
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { track = muxer.addTrack(codec.outputFormat); muxer.start() }
                if (o >= 0) {
                    if (info.size > 0 && track >= 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0)
                        muxer.writeSampleData(track, codec.getOutputBuffer(o)!!, info)
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
            codec.stop()
            muxer.stop()
        } catch (e: Exception) {
            file.delete()
            throw e
        } finally {
            codec.release()
            runCatching { muxer.release() }
        }
    }
}
