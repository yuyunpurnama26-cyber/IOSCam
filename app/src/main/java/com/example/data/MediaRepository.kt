package com.example.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

class MediaRepository(
    private val context: Context,
    private val dao: MediaDao
) {
    val allMedia: Flow<List<MediaEntity>> = dao.observeAll()
    val latestMedia: Flow<MediaEntity?> = dao.observeLatest()

    val mediaDir: File by lazy {
        File(context.filesDir, "media").apply { if (!exists()) mkdirs() }
    }

    fun createImageFile(prefix: String = "IMG"): File {
        val stamp = System.currentTimeMillis()
        return File(mediaDir, "${prefix}_${stamp}.jpg")
    }

    fun createVideoFile(prefix: String = "VID"): File {
        val stamp = System.currentTimeMillis()
        return File(mediaDir, "${prefix}_${stamp}.mp4")
    }

    fun createThumbnailFile(prefix: String = "THM"): File {
        val stamp = System.currentTimeMillis()
        return File(mediaDir, "${prefix}_${stamp}.jpg")
    }

    suspend fun saveEntry(entry: MediaEntity): Long = withContext(Dispatchers.IO) {
        dao.insert(entry)
    }

    suspend fun getById(id: Long): MediaEntity? = withContext(Dispatchers.IO) {
        dao.getById(id)
    }

    suspend fun deleteEntry(entry: MediaEntity) = withContext(Dispatchers.IO) {
        dao.deleteById(entry.id)
        entry.stillPath?.let { runCatching { File(it).delete() } }
        entry.videoPath?.let { runCatching { File(it).delete() } }
        runCatching { File(entry.thumbnailPath).delete() }
    }

    fun generateThumbnailFromBitmap(bitmap: Bitmap, maxDim: Int = 420): File {
        val thumbFile = createThumbnailFile()
        val scale = (maxDim.toFloat() / maxOf(bitmap.width, bitmap.height)).coerceAtMost(1f)
        val targetW = (bitmap.width * scale).toInt().coerceAtLeast(1)
        val targetH = (bitmap.height * scale).toInt().coerceAtLeast(1)
        val scaled = if (scale < 1f) Bitmap.createScaledBitmap(bitmap, targetW, targetH, true) else bitmap
        FileOutputStream(thumbFile).use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
        }
        if (scaled !== bitmap) {
            scaled.recycle()
        }
        return thumbFile
    }

    fun generateThumbnailFromVideo(videoFile: File): Triple<File, Int, Int> {
        val thumbFile = createThumbnailFile("VTHM")
        var width = 1920
        var height = 1080
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(videoFile.absolutePath)
            val wStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
            val hStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            val rotStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
            val rawW = wStr?.toIntOrNull() ?: 1920
            val rawH = hStr?.toIntOrNull() ?: 1080
            val rot = rotStr?.toIntOrNull() ?: 0
            if (rot == 90 || rot == 270) {
                width = rawH
                height = rawW
            } else {
                width = rawW
                height = rawH
            }
            val frame = retriever.getFrameAtTime(200_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
            if (frame != null) {
                val scale = (420f / maxOf(frame.width, frame.height)).coerceAtMost(1f)
                val targetW = (frame.width * scale).toInt().coerceAtLeast(1)
                val targetH = (frame.height * scale).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(frame, targetW, targetH, true)
                FileOutputStream(thumbFile).use { out ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
                }
                if (scaled !== frame) scaled.recycle()
                frame.recycle()
            }
        } catch (_: Exception) {
            val fallback = Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888)
            FileOutputStream(thumbFile).use { fallback.compress(Bitmap.CompressFormat.JPEG, 80, it) }
            fallback.recycle()
        } finally {
            runCatching { retriever.release() }
        }
        return Triple(thumbFile, width, height)
    }

    fun getVideoDurationMs(videoFile: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(videoFile.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    suspend fun exportToDeviceGallery(entry: MediaEntity): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val isVideo = entry.type.isVideoOnly
            val sourcePath = if (isVideo) entry.videoPath else (entry.stillPath ?: entry.videoPath)
            val sourceFile = File(sourcePath ?: error("Berkas media tidak ditemukan"))
            if (!sourceFile.exists()) error("Berkas media tidak ditemukan")

            val mime = if (isVideo) "video/mp4" else "image/jpeg"
            val ext = if (isVideo) "mp4" else "jpg"
            val displayName = "IOSCam_${entry.createdAt}.$ext"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val collection = if (isVideo) {
                    MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                } else {
                    MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                }
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/IOSCam")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(collection, values) ?: error("Gagal menyimpan ke Galeri")
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(sourceFile).use { input -> input.copyTo(out) }
                } ?: error("Gagal menulis berkas")
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)

                // If Live Photo, also export motion video alongside still photo
                if (entry.type == MediaType.LIVE_PHOTO && entry.videoPath != null) {
                    val liveFile = File(entry.videoPath)
                    if (liveFile.exists()) {
                        val liveValues = ContentValues().apply {
                            put(MediaStore.MediaColumns.DISPLAY_NAME, "IOSCam_Live_${entry.createdAt}.mp4")
                            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/IOSCam")
                            put(MediaStore.MediaColumns.IS_PENDING, 1)
                        }
                        resolver.insert(
                            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                            liveValues
                        )?.let { liveUri ->
                            resolver.openOutputStream(liveUri)?.use { out ->
                                FileInputStream(liveFile).use { it.copyTo(out) }
                            }
                            liveValues.clear()
                            liveValues.put(MediaStore.MediaColumns.IS_PENDING, 0)
                            resolver.update(liveUri, liveValues, null, null)
                        }
                    }
                }
            } else {
                // Android 8/9: export into app-visible external DCIM folder without broad storage perms
                val targetRoot = context.getExternalFilesDir(Environment.DIRECTORY_DCIM)
                    ?: error("Penyimpanan tidak tersedia")
                val targetDir = File(targetRoot, "IOSCam").apply { if (!exists()) mkdirs() }
                val destFile = File(targetDir, displayName)
                sourceFile.copyTo(destFile, overwrite = true)
                MediaScannerConnection.scanFile(context, arrayOf(destFile.absolutePath), arrayOf(mime), null)
            }
            displayName
        }
    }

    fun createShareIntent(entry: MediaEntity): Intent? {
        val path = if (entry.type.isVideoOnly) entry.videoPath else (entry.stillPath ?: entry.videoPath)
        val file = path?.let { File(it) } ?: return null
        if (!file.exists()) return null
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val mime = if (entry.type.isVideoOnly) "video/mp4" else "image/jpeg"
        return Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
