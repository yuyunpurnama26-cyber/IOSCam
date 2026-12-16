package com.example.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.media.ExifInterface
import com.example.model.AspectRatioOption
import com.example.model.CustomLutConfig
import com.example.model.WhiteBalanceMode
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * High-resolution still photo processor:
 * - Upright EXIF orientation fix + optional front camera mirroring
 * - Aspect ratio framing (4:3, 16:9, 1:1, 2.39:1)
 * - iOS Natural HDR tonal balance & Custom LUT ColorMatrix grading
 * - Portrait depth-of-field radial bokeh around focus point
 */
object PhotoPostProcessor {

    fun buildColorMatrix(
        lut: CustomLutConfig,
        hdrNatural: Boolean,
        whiteBalance: WhiteBalanceMode = WhiteBalanceMode.AUTO
    ): ColorMatrix {
        val contrast = lut.effectiveContrast() + if (hdrNatural) 0.04f else 0f
        val saturation = lut.effectiveSaturation() * if (hdrNatural && !lut.preset.monochrome) 1.05f else 1f
        val warmth = lut.effectiveWarmth() + whiteBalance.warmthBias
        val shadowBoost = lut.effectiveShadows() + if (hdrNatural) 0.05f else 0f
        val highlightLift = lut.effectiveHighlights()
        val split = lut.effectiveSplit()

        val result = ColorMatrix()

        // 1. Saturation
        val satMatrix = ColorMatrix().apply { setSaturation(saturation) }
        result.postConcat(satMatrix)

        // 2. Contrast + shadow/highlight lift + warmth + subtle split-toning
        val translate = 128f * (1f - contrast) + (shadowBoost * 24f) + (highlightLift * 8f)
        val rScale = contrast * (1f + warmth * 0.25f + split * 0.08f)
        val gScale = contrast * (1f + whiteBalance.tintBias * 0.2f)
        val bScale = contrast * (1f - warmth * 0.25f - split * 0.05f)

        val toneMatrix = ColorMatrix(
            floatArrayOf(
                rScale, 0f, 0f, 0f, translate + warmth * 12f,
                0f, gScale, 0f, 0f, translate,
                0f, 0f, bScale, 0f, translate - warmth * 12f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        result.postConcat(toneMatrix)
        return result
    }

    fun applyColorGradeInPlace(
        source: Bitmap,
        lut: CustomLutConfig,
        hdrNatural: Boolean,
        whiteBalance: WhiteBalanceMode = WhiteBalanceMode.AUTO
    ): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(buildColorMatrix(lut, hdrNatural, whiteBalance))
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }

    fun processCapturedPhoto(
        sourceFile: File,
        destFile: File,
        lut: CustomLutConfig,
        hdrNatural: Boolean,
        aspectRatio: AspectRatioOption,
        mirrorHorizontally: Boolean,
        portraitBlurStrength: Float = 0f,
        focusPoint: PointF = PointF(0.5f, 0.5f),
        whiteBalance: WhiteBalanceMode = WhiteBalanceMode.AUTO
    ): Pair<Int, Int> {
        val exif = runCatching { ExifInterface(sourceFile.absolutePath) }.getOrNull()
        val orientation = exif?.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        ) ?: ExifInterface.ORIENTATION_NORMAL

        val decodeOpts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = BitmapFactory.decodeFile(sourceFile.absolutePath, decodeOpts)
            ?: error("Gagal membaca hasil foto")

        val oriented = orientAndMirror(raw, orientation, mirrorHorizontally)
        if (oriented !== raw) raw.recycle()

        val cropped = cropToAspect(oriented, aspectRatio)
        if (cropped !== oriented) oriented.recycle()

        val graded = applyColorGradeInPlace(cropped, lut, hdrNatural, whiteBalance)
        if (graded !== cropped) cropped.recycle()

        val finalBitmap = if (portraitBlurStrength > 0.05f) {
            applyPortraitBokeh(graded, portraitBlurStrength, focusPoint).also {
                if (it !== graded) graded.recycle()
            }
        } else {
            graded
        }

        FileOutputStream(destFile).use { out ->
            finalBitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
        }
        val dims = finalBitmap.width to finalBitmap.height
        finalBitmap.recycle()
        return dims
    }

    fun cropToAspect(bitmap: Bitmap, aspect: AspectRatioOption): Bitmap {
        val targetRatio = aspect.ratioWidth.toFloat() / aspect.ratioHeight.toFloat()
        val w = bitmap.width
        val h = bitmap.height
        // Preserve orientation of photo (portrait vs landscape)
        val desiredRatio = if (h >= w) {
            min(targetRatio, 1f / targetRatio)
        } else {
            max(targetRatio, 1f / targetRatio)
        }
        val currentRatio = w.toFloat() / h.toFloat()
        if (abs(currentRatio - desiredRatio) < 0.015f) return bitmap

        val cropW: Int
        val cropH: Int
        if (currentRatio > desiredRatio) {
            cropH = h
            cropW = (h * desiredRatio).roundToInt().coerceIn(1, w)
        } else {
            cropW = w
            cropH = (w / desiredRatio).roundToInt().coerceIn(1, h)
        }
        val x = ((w - cropW) / 2).coerceAtLeast(0)
        val y = ((h - cropH) / 2).coerceAtLeast(0)
        return Bitmap.createBitmap(bitmap, x, y, cropW, cropH)
    }

    private fun orientAndMirror(bitmap: Bitmap, orientation: Int, mirror: Boolean): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        }
        if (mirror) {
            matrix.postScale(-1f, 1f)
        }
        return if (matrix.isIdentity) {
            bitmap
        } else {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }
    }

    private fun applyPortraitBokeh(source: Bitmap, strength: Float, focus: PointF): Bitmap {
        val w = source.width
        val h = source.height
        val downScale = 0.25f
        val sw = (w * downScale).roundToInt().coerceAtLeast(64)
        val sh = (h * downScale).roundToInt().coerceAtLeast(64)
        val small = Bitmap.createScaledBitmap(source, sw, sh, true)
        val radius = (6 + strength * 16).roundToInt().coerceIn(4, 24)
        val blurredSmall = stackBlur(small, radius)
        if (blurredSmall !== small) small.recycle()
        val blurredFull = Bitmap.createScaledBitmap(blurredSmall, w, h, true)
        blurredSmall.recycle()

        // Mask sharp subject circle around focusPoint
        val mask = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val maskCanvas = Canvas(mask)
        val cx = (focus.x.coerceIn(0.15f, 0.85f)) * w
        val cy = (focus.y.coerceIn(0.15f, 0.85f)) * h
        val clearRadius = min(w, h) * 0.42f
        val gradient = RadialGradient(
            cx,
            cy,
            clearRadius,
            intArrayOf(0x00000000, 0x33000000, 0xFF000000.toInt()),
            floatArrayOf(0.45f, 0.72f, 1.0f),
            Shader.TileMode.CLAMP
        )
        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = gradient }
        maskCanvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), maskPaint)

        // Compose blurred background masked over sharp foreground
        val maskedBlur = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val mbCanvas = Canvas(maskedBlur)
        mbCanvas.drawBitmap(blurredFull, 0f, 0f, null)
        val xferPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        mbCanvas.drawBitmap(mask, 0f, 0f, xferPaint)
        blurredFull.recycle()
        mask.recycle()

        val output = source.copy(Bitmap.Config.ARGB_8888, true)
        val outCanvas = Canvas(output)
        outCanvas.drawBitmap(maskedBlur, 0f, 0f, null)
        maskedBlur.recycle()
        return output
    }

    /**
     * Fast pure-Kotlin StackBlur (zero RenderScript dependency, works on all Android 8+ devices).
     */
    private fun stackBlur(sentBitmap: Bitmap, radius: Int): Bitmap {
        if (radius < 1) return sentBitmap
        val bitmap = sentBitmap.copy(Bitmap.Config.ARGB_8888, true)
        val w = bitmap.width
        val h = bitmap.height
        val pix = IntArray(w * h)
        bitmap.getPixels(pix, 0, w, 0, 0, w, h)

        val wm = w - 1
        val hm = h - 1
        val wh = w * h
        val div = radius + radius + 1

        val r = IntArray(wh)
        val g = IntArray(wh)
        val b = IntArray(wh)
        var rsum: Int
        var gsum: Int
        var bsum: Int
        var x: Int
        var y: Int
        var i: Int
        var p: Int
        var yp: Int
        var yi: Int
        var yw: Int
        val vmin = IntArray(max(w, h))

        var divsum = (div + 1) shr 1
        divsum *= divsum
        val dv = IntArray(256 * divsum)
        i = 0
        while (i < 256 * divsum) {
            dv[i] = i / divsum
            i++
        }

        yi = 0
        yw = 0

        val stack = Array(div) { IntArray(3) }
        var stackpointer: Int
        var stackstart: Int
        var sir: IntArray
        var rbs: Int
        val r1 = radius + 1
        var routsum: Int
        var goutsum: Int
        var boutsum: Int
        var rinsum: Int
        var ginsum: Int
        var binsum: Int

        y = 0
        while (y < h) {
            bsum = 0; gsum = 0; rsum = 0
            boutsum = 0; goutsum = 0; routsum = 0
            binsum = 0; ginsum = 0; rinsum = 0
            i = -radius
            while (i <= radius) {
                p = pix[yi + min(wm, max(i, 0))]
                sir = stack[i + radius]
                sir[0] = (p and 0xff0000) shr 16
                sir[1] = (p and 0x00ff00) shr 8
                sir[2] = p and 0x0000ff
                rbs = r1 - abs(i)
                rsum += sir[0] * rbs
                gsum += sir[1] * rbs
                bsum += sir[2] * rbs
                if (i > 0) {
                    rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2]
                } else {
                    routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2]
                }
                i++
            }
            stackpointer = radius
            x = 0
            while (x < w) {
                r[yi] = dv[rsum]; g[yi] = dv[gsum]; b[yi] = dv[bsum]
                rsum -= routsum; gsum -= goutsum; bsum -= boutsum
                stackstart = stackpointer - radius + div
                sir = stack[stackstart % div]
                routsum -= sir[0]; goutsum -= sir[1]; boutsum -= sir[2]
                if (y == 0) vmin[x] = min(x + radius + 1, wm)
                p = pix[yw + vmin[x]]
                sir[0] = (p and 0xff0000) shr 16
                sir[1] = (p and 0x00ff00) shr 8
                sir[2] = p and 0x0000ff
                rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2]
                rsum += rinsum; gsum += ginsum; bsum += binsum
                stackpointer = (stackpointer + 1) % div
                sir = stack[stackpointer % div]
                routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2]
                rinsum -= sir[0]; ginsum -= sir[1]; binsum -= sir[2]
                yi++
                x++
            }
            yw += w
            y++
        }

        x = 0
        while (x < w) {
            bsum = 0; gsum = 0; rsum = 0
            boutsum = 0; goutsum = 0; routsum = 0
            binsum = 0; ginsum = 0; rinsum = 0
            yp = -radius * w
            i = -radius
            while (i <= radius) {
                yi = max(0, yp) + x
                sir = stack[i + radius]
                sir[0] = r[yi]; sir[1] = g[yi]; sir[2] = b[yi]
                rbs = r1 - abs(i)
                rsum += r[yi] * rbs; gsum += g[yi] * rbs; bsum += b[yi] * rbs
                if (i > 0) {
                    rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2]
                } else {
                    routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2]
                }
                if (i < hm) yp += w
                i++
            }
            yi = x
            stackpointer = radius
            y = 0
            while (y < h) {
                pix[yi] = (0xff000000.toInt() or (dv[rsum] shl 16) or (dv[gsum] shl 8) or dv[bsum])
                rsum -= routsum; gsum -= goutsum; bsum -= boutsum
                stackstart = stackpointer - radius + div
                sir = stack[stackstart % div]
                routsum -= sir[0]; goutsum -= sir[1]; boutsum -= sir[2]
                if (x == 0) vmin[y] = min(y + r1, hm) * w
                p = x + vmin[y]
                sir[0] = r[p]; sir[1] = g[p]; sir[2] = b[p]
                rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2]
                rsum += rinsum; gsum += ginsum; bsum += binsum
                stackpointer = (stackpointer + 1) % div
                sir = stack[stackpointer]
                routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2]
                rinsum -= sir[0]; ginsum -= sir[1]; binsum -= sir[2]
                yi += w
                y++
            }
            x++
        }

        bitmap.setPixels(pix, 0, w, 0, 0, w, h)
        return bitmap
    }
}
