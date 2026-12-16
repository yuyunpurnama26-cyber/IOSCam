package com.example.camera

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

/**
 * Universal Slow-Motion post-processor for devices without hardware 120/240fps HighSpeedVideoCapabilities.
 * Rewrites video presentation timestamps cleanly (e.g. 3x duration = smooth 0.33x slow motion)
 * so the exported MP4 plays in genuine slow motion in every media player.
 */
object SlowMoPostProcessor {

    fun convertToSlowMotion(
        sourceMp4: File,
        destMp4: File,
        slowFactor: Int = 3
    ): Boolean {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        return try {
            extractor.setDataSource(sourceMp4.absolutePath)
            var videoTrackIndex = -1
            var videoFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("video/")) {
                    videoTrackIndex = i
                    videoFormat = fmt
                    break
                }
            }
            if (videoTrackIndex < 0 || videoFormat == null) return false

            extractor.selectTrack(videoTrackIndex)
            muxer = MediaMuxer(destMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            if (videoFormat.containsKey(MediaFormat.KEY_ROTATION)) {
                muxer.setOrientationHint(videoFormat.getInteger(MediaFormat.KEY_ROTATION))
            }
            val outTrack = muxer.addTrack(videoFormat)
            muxer.start()
            muxerStarted = true

            val maxInputSize = if (videoFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                videoFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(256 * 1024)
            } else {
                1024 * 1024
            }
            val buffer = ByteBuffer.allocateDirect(maxInputSize)
            val info = MediaCodec.BufferInfo()
            var firstSampleTimeUs = -1L

            while (true) {
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break

                val sampleTime = extractor.sampleTime
                if (firstSampleTimeUs < 0L) firstSampleTimeUs = sampleTime

                info.offset = 0
                info.size = sampleSize
                info.presentationTimeUs = ((sampleTime - firstSampleTimeUs).coerceAtLeast(0L)) * slowFactor.toLong()
                val sampleFlags = extractor.sampleFlags
                info.flags = if ((sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                    MediaCodec.BUFFER_FLAG_KEY_FRAME
                } else {
                    0
                }

                muxer.writeSampleData(outTrack, buffer, info)
                extractor.advance()
            }
            destMp4.exists() && destMp4.length() > 1024L
        } catch (_: Throwable) {
            false
        } finally {
            runCatching { extractor.release() }
            if (muxerStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }
}
