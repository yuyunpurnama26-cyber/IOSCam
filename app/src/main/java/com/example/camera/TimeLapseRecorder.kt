package com.example.camera

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.view.Surface
import androidx.camera.core.ImageProxy
import com.example.model.AspectRatioOption
import com.example.model.CustomLutConfig
import com.example.model.WhiteBalanceMode
import java.io.File
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Interval-based Time-Lapse ("Selang Waktu") MP4 recorder encoding at smooth 30fps FHD/HD.
 */
class TimeLapseRecorder {

    @Volatile var isRecording: Boolean = false
        private set

    private var codec: MediaCodec? = null
    private var muxer: MediaMuxer? = null
    private var inputSurface: Surface? = null
    private var trackIndex = -1
    private var muxerStarted = false

    private var encWidth = 1080
    private var encHeight = 1920
    private var intervalMs = 1000L
    private var lastCaptureMs = 0L
    private var capturedFrames = 0
    private var nextPtsUs = 0L

    private var outputFile: File? = null
    private var lutConfig: CustomLutConfig = CustomLutConfig()
    private var hdrNatural: Boolean = true
    private var aspectRatio: AspectRatioOption = AspectRatioOption.RATIO_16_9
    private var mirrorFront: Boolean = false
    private var whiteBalance: WhiteBalanceMode = WhiteBalanceMode.AUTO

    private val bufferInfo = MediaCodec.BufferInfo()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    fun start(
        destFile: File,
        intervalMs: Long,
        targetShortSide: Int,
        aspect: AspectRatioOption,
        lut: CustomLutConfig,
        hdr: Boolean,
        mirror: Boolean,
        wb: WhiteBalanceMode
    ) {
        this.outputFile = destFile
        this.intervalMs = intervalMs.coerceAtLeast(250L)
        this.aspectRatio = aspect
        this.lutConfig = lut
        this.hdrNatural = hdr
        this.mirrorFront = mirror
        this.whiteBalance = wb
        this.capturedFrames = 0
        this.nextPtsUs = 0L
        this.lastCaptureMs = 0L
        this.trackIndex = -1
        this.muxerStarted = false

        val ratio = aspect.ratioWidth.toFloat() / aspect.ratioHeight.toFloat()
        val shortSide = ((targetShortSide / 16) * 16).coerceIn(480, 1080)
        val longSide = (((shortSide * ratio).roundToInt() / 16) * 16).coerceAtLeast(shortSide)
        encWidth = shortSide
        encHeight = longSide

        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, encWidth, encHeight).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 8_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, 30)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
            configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            inputSurface = createInputSurface()
            start()
        }
        muxer = MediaMuxer(destFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        isRecording = true
    }

    fun onAnalysisFrame(image: ImageProxy) {
        if (!isRecording) return
        val now = System.currentTimeMillis()
        if (now - lastCaptureMs < intervalMs) return
        lastCaptureMs = now

        val surface = inputSurface ?: return
        val activeCodec = codec ?: return
        val activeMuxer = muxer ?: return

        val oriented = LivePhotoEngine.imageProxyToOrientedBitmap(image, mirrorFront, maxShortSide = min(encWidth, encHeight))
            ?: return
        val cropped = PhotoPostProcessor.cropToAspect(oriented, aspectRatio)
        if (cropped !== oriented) oriented.recycle()
        val graded = PhotoPostProcessor.applyColorGradeInPlace(cropped, lutConfig, hdrNatural, whiteBalance)
        if (graded !== cropped) cropped.recycle()

        try {
            val canvas = surface.lockCanvas(null)
            try {
                canvas.drawBitmap(graded, null, Rect(0, 0, encWidth, encHeight), paint)
            } finally {
                surface.unlockCanvasAndPost(canvas)
            }
            capturedFrames++
            drain(activeCodec, activeMuxer, endOfStream = false)
        } catch (_: Throwable) {
            // Keep session safe
        } finally {
            graded.recycle()
        }
    }

    fun stop(): File? {
        if (!isRecording) return null
        isRecording = false
        val activeCodec = codec
        val activeMuxer = muxer
        try {
            activeCodec?.signalEndOfInputStream()
            if (activeCodec != null && activeMuxer != null) {
                drain(activeCodec, activeMuxer, endOfStream = true)
            }
        } catch (_: Throwable) {
        } finally {
            runCatching { activeCodec?.stop() }
            runCatching { activeCodec?.release() }
            runCatching { inputSurface?.release() }
            if (muxerStarted) runCatching { activeMuxer?.stop() }
            runCatching { activeMuxer?.release() }
            codec = null
            muxer = null
            inputSurface = null
        }
        val file = outputFile
        return if (file != null && file.exists() && capturedFrames > 0) file else null
    }

    private fun drain(codec: MediaCodec, muxer: MediaMuxer, endOfStream: Boolean) {
        val timeoutUs = if (endOfStream) 10_000L else 0L
        while (true) {
            val outIndex = codec.dequeueOutputBuffer(bufferInfo, timeoutUs)
            if (outIndex == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!endOfStream) break
            } else if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                trackIndex = muxer.addTrack(codec.outputFormat)
                muxer.start()
                muxerStarted = true
            } else if (outIndex >= 0) {
                val buf = codec.getOutputBuffer(outIndex)
                if (buf != null && bufferInfo.size > 0 && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && muxerStarted) {
                    buf.position(bufferInfo.offset)
                    buf.limit(bufferInfo.offset + bufferInfo.size)
                    bufferInfo.presentationTimeUs = nextPtsUs
                    nextPtsUs += 33_333L
                    muxer.writeSampleData(trackIndex, buf, bufferInfo)
                }
                codec.releaseOutputBuffer(outIndex, false)
                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
            }
        }
    }
}
