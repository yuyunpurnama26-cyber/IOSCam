package com.example.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import androidx.camera.core.ImageProxy
import com.example.model.AspectRatioOption
import com.example.model.CustomLutConfig
import com.example.model.WhiteBalanceMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * True iOS-style Pre-Capture Live Photo Engine.
 * Continuously buffers ~1.4 seconds of camera motion BEFORE the shutter button is pressed,
 * then appends brief settle frames and the final crisp still photo into an H.264 MP4 clip.
 * Works across all Android 8+ devices without proprietary hardware HAL requirements.
 */
class LivePhotoEngine {

    private data class BufferedFrame(
        val jpegBytes: ByteArray,
        val timestampMs: Long
    )

    private val lock = ReentrantLock()
    private val ringBuffer = ArrayDeque<BufferedFrame>(MAX_PRE_FRAMES)
    private var lastFramePushMs = 0L

    @Volatile var isBufferingEnabled: Boolean = true
    @Volatile var lutConfig: CustomLutConfig = CustomLutConfig()
    @Volatile var hdrNatural: Boolean = true
    @Volatile var aspectRatio: AspectRatioOption = AspectRatioOption.RATIO_4_3
    @Volatile var mirrorFront: Boolean = false
    @Volatile var whiteBalance: WhiteBalanceMode = WhiteBalanceMode.AUTO

    fun clear() {
        lock.withLock {
            ringBuffer.clear()
        }
    }

    fun onAnalysisFrame(image: ImageProxy) {
        if (!isBufferingEnabled) return
        val now = System.currentTimeMillis()
        if (now - lastFramePushMs < FRAME_INTERVAL_MS) return
        lastFramePushMs = now

        val bitmap = imageProxyToOrientedBitmap(image, mirrorFront, maxShortSide = 540) ?: return
        val cropped = PhotoPostProcessor.cropToAspect(bitmap, aspectRatio)
        if (cropped !== bitmap) bitmap.recycle()

        val graded = PhotoPostProcessor.applyColorGradeInPlace(cropped, lutConfig, hdrNatural, whiteBalance)
        if (graded !== cropped) cropped.recycle()

        val baos = ByteArrayOutputStream(32 * 1024)
        graded.compress(Bitmap.CompressFormat.JPEG, 78, baos)
        graded.recycle()

        val frameBytes = baos.toByteArray()
        lock.withLock {
            if (ringBuffer.size >= MAX_PRE_FRAMES) {
                ringBuffer.removeFirst()
            }
            ringBuffer.addLast(BufferedFrame(frameBytes, now))
        }
    }

    fun snapshotPreShutterFrames(): List<ByteArray> {
        return lock.withLock {
            ringBuffer.map { it.jpegBytes }
        }
    }

    fun encodeLivePhotoVideo(
        preFrames: List<ByteArray>,
        stillFile: File,
        outputMp4: File
    ): Boolean {
        val stillBitmap = BitmapFactory.decodeFile(stillFile.absolutePath) ?: return false
        return try {
            val aspectW = stillBitmap.width
            val aspectH = stillBitmap.height
            // Target ~720p short side aligned to multiple of 16 for universal Android 8+ H.264 compatibility
            val scale = (720f / min(aspectW, aspectH)).coerceAtMost(1f)
            val encW = (((aspectW * scale).roundToInt() / 16) * 16).coerceAtLeast(320)
            val encH = (((aspectH * scale).roundToInt() / 16) * 16).coerceAtLeast(320)

            val bitmaps = ArrayList<Bitmap>(preFrames.size + 6)
            for (bytes in preFrames) {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { bmp ->
                    bitmaps.add(bmp)
                }
            }
            // End cleanly on the crisp high-resolution still frame (held for ~420ms -> 8 frames at 18fps)
            val scaledStill = Bitmap.createScaledBitmap(stillBitmap, encW, encH, true)
            repeat(7) {
                bitmaps.add(scaledStill)
            }

            if (bitmaps.size < 3) {
                scaledStill.recycle()
                return false
            }

            val success = encodeBitmapsToMp4(bitmaps, encW, encH, fps = 18, outputMp4 = outputMp4)
            // Recycle pre-frame bitmaps (avoid double recycling scaledStill)
            for (bmp in bitmaps) {
                if (bmp !== scaledStill && !bmp.isRecycled) {
                    bmp.recycle()
                }
            }
            if (!scaledStill.isRecycled) scaledStill.recycle()
            success
        } catch (_: Throwable) {
            false
        } finally {
            if (!stillBitmap.isRecycled) stillBitmap.recycle()
        }
    }

    companion object {
        private const val MAX_PRE_FRAMES = 26 // ~1.45s at ~18fps
        private const val FRAME_INTERVAL_MS = 55L

        fun imageProxyToOrientedBitmap(
            image: ImageProxy,
            mirror: Boolean,
            maxShortSide: Int
        ): Bitmap? {
            return try {
                val plane = image.planes[0]
                val buffer = plane.buffer
                buffer.rewind()
                val pixelStride = plane.pixelStride.coerceAtLeast(4)
                val rowStride = plane.rowStride
                val width = image.width
                val height = image.height

                val rawBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                if (rowStride == width * pixelStride && pixelStride == 4) {
                    rawBitmap.copyPixelsFromBuffer(buffer)
                } else {
                    val tightBuffer = ByteBuffer.allocateDirect(width * height * 4)
                    val rowBytes = ByteArray(width * 4)
                    for (y in 0 until height) {
                        val rowOffset = y * rowStride
                        if (rowOffset >= buffer.limit()) break
                        buffer.position(rowOffset)
                        val toRead = min(width * 4, buffer.remaining())
                        buffer.get(rowBytes, 0, toRead)
                        tightBuffer.put(rowBytes, 0, toRead)
                    }
                    tightBuffer.rewind()
                    rawBitmap.copyPixelsFromBuffer(tightBuffer)
                }

                val rot = image.imageInfo.rotationDegrees
                val shortSide = min(rawBitmap.width, rawBitmap.height)
                val scale = (maxShortSide.toFloat() / shortSide.toFloat()).coerceAtMost(1f)

                val matrix = Matrix()
                if (rot != 0) matrix.postRotate(rot.toFloat())
                if (mirror) matrix.postScale(-1f, 1f)
                if (scale < 0.99f) matrix.postScale(scale, scale)

                if (matrix.isIdentity) {
                    rawBitmap
                } else {
                    Bitmap.createBitmap(
                        rawBitmap,
                        0,
                        0,
                        rawBitmap.width,
                        rawBitmap.height,
                        matrix,
                        true
                    ).also {
                        rawBitmap.recycle()
                    }
                }
            } catch (_: Throwable) {
                null
            }
        }

        fun encodeBitmapsToMp4(
            frames: List<Bitmap>,
            width: Int,
            height: Int,
            fps: Int,
            outputMp4: File
        ): Boolean {
            if (frames.isEmpty()) return false
            var codec: MediaCodec? = null
            var muxer: MediaMuxer? = null
            var inputSurface: android.view.Surface? = null
            var muxerStarted = false

            return try {
                val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                    setInteger(MediaFormat.KEY_BIT_RATE, 4_500_000)
                    setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                }

                codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                inputSurface = codec.createInputSurface()
                codec.start()

                muxer = MediaMuxer(outputMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                var trackIndex = -1
                val bufferInfo = MediaCodec.BufferInfo()
                val dstRect = Rect(0, 0, width, height)
                val paint = Paint(Paint.FILTER_BITMAP_FLAG)

                val frameDurationUs = 1_000_000L / fps.coerceAtLeast(1)
                val ptsCounter = longArrayOf(0L)

                for (frame in frames) {
                    val canvas: Canvas = inputSurface.lockCanvas(null)
                    try {
                        canvas.drawBitmap(frame, null, dstRect, paint)
                    } finally {
                        inputSurface.unlockCanvasAndPost(canvas)
                    }

                    drainEncoder(
                        codec = codec,
                        muxer = muxer,
                        bufferInfo = bufferInfo,
                        endOfStream = false,
                        trackIndexHolder = { idx ->
                            if (idx >= 0) {
                                trackIndex = idx
                                muxerStarted = true
                            }
                        },
                        currentTrackIndex = { trackIndex },
                        ptsCounter = ptsCounter,
                        frameDurationUs = frameDurationUs
                    )
                }

                codec.signalEndOfInputStream()
                drainEncoder(
                    codec = codec,
                    muxer = muxer,
                    bufferInfo = bufferInfo,
                    endOfStream = true,
                    trackIndexHolder = { idx ->
                        if (idx >= 0) {
                            trackIndex = idx
                            muxerStarted = true
                        }
                    },
                    currentTrackIndex = { trackIndex },
                    ptsCounter = ptsCounter,
                    frameDurationUs = frameDurationUs
                )

                outputMp4.exists() && outputMp4.length() > 1024L
            } catch (_: Throwable) {
                false
            } finally {
                runCatching { codec?.stop() }
                runCatching { codec?.release() }
                runCatching { inputSurface?.release() }
                if (muxerStarted) {
                    runCatching { muxer?.stop() }
                }
                runCatching { muxer?.release() }
            }
        }

        private fun drainEncoder(
            codec: MediaCodec,
            muxer: MediaMuxer,
            bufferInfo: MediaCodec.BufferInfo,
            endOfStream: Boolean,
            trackIndexHolder: (Int) -> Unit,
            currentTrackIndex: () -> Int,
            ptsCounter: LongArray,
            frameDurationUs: Long
        ) {
            val timeoutUs = if (endOfStream) 10_000L else 0L
            while (true) {
                val outIndex = codec.dequeueOutputBuffer(bufferInfo, timeoutUs)
                if (outIndex == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (!endOfStream) break
                } else if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val newFormat = codec.outputFormat
                    val idx = muxer.addTrack(newFormat)
                    muxer.start()
                    trackIndexHolder(idx)
                } else if (outIndex >= 0) {
                    val encodedData = codec.getOutputBuffer(outIndex)
                    if (encodedData != null && bufferInfo.size > 0 && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        val idx = currentTrackIndex()
                        if (idx >= 0) {
                            encodedData.position(bufferInfo.offset)
                            encodedData.limit(bufferInfo.offset + bufferInfo.size)
                            bufferInfo.presentationTimeUs = ptsCounter[0]
                            ptsCounter[0] += frameDurationUs
                            muxer.writeSampleData(idx, encodedData, bufferInfo)
                        }
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break
                    }
                }
            }
        }
    }
}
