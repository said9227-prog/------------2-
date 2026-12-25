package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

data class SavedImageResult(
    val imagePath: String,
    val thumbnailPath: String,
    val fileName: String,
    val sizeBytes: Long
)

data class SavedAudioResult(
    val audioPath: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long
)

sealed class MediaOpResult<out T> {
    data class Success<T>(val data: T) : MediaOpResult<T>()
    data class Error(val messageAr: String) : MediaOpResult<Nothing>()
}

/**
 * Handles permanent, memory-safe internal storage of high-quality product images,
 * lightweight list thumbnails, and audio files.
 *
 * Root-cause hardened for all Android versions (API 24–37), gallery apps, file managers,
 * cloud providers, and OEM cameras:
 *  - Copies content:// URIs ONCE to a seekable local temp file (many providers fail on 2nd stream open!)
 *  - Falls back to ParcelFileDescriptor when openInputStream returns null or throws
 *  - Uses ImageDecoder (API 28+) with ALLOCATOR_SOFTWARE to handle HEIC/HEIF/WebP/PNG/JPEG + EXIF natively
 *  - Falls back to BitmapFactory + full EXIF matrix rotation/flip for API 24–27 or exotic files
 *  - Generates a crisp high-res image (up to 2048px, Q90) AND a fast list thumbnail (up to 320px, Q80)
 */
class MediaStorageManager(private val context: Context) {

    private val imagesDir: File get() = File(context.filesDir, "product_images").apply { mkdirs() }
    private val audioDir: File get() = File(context.filesDir, "product_audio").apply { mkdirs() }
    private val cameraTempDir: File get() = File(context.cacheDir, "camera_temp").apply { mkdirs() }
    private val importTempDir: File get() = File(context.cacheDir, "image_import_temp").apply { mkdirs() }
    val exportsDir: File get() = File(context.cacheDir, "shared_exports").apply { mkdirs() }

    companion object {
        private const val MAX_IMAGE_DIM = 2048
        private const val FALLBACK_IMAGE_DIM = 1280
        private const val THUMB_DIM = 320
        private const val FULL_JPEG_QUALITY = 90
        private const val THUMB_JPEG_QUALITY = 80
        private val ALLOWED_AUDIO_EXTENSIONS = setOf("mp3", "wav", "m4a", "aac", "ogg", "flac")
    }

    fun getFileProviderUri(file: File): Uri {
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    fun createTempCameraUri(): Pair<Uri, File> {
        // Ensure directory exists & remove stale camera files older than 24h
        cleanupOldFiles(cameraTempDir, maxAgeMs = 24L * 60L * 60L * 1000L)
        val tempFile = File(cameraTempDir, "cam_${UUID.randomUUID()}.jpg")
        try {
            if (!tempFile.exists()) tempFile.createNewFile()
        } catch (_: Exception) {
            // Camera app will create/write via FileProvider descriptor
        }
        val uri = getFileProviderUri(tempFile)
        return uri to tempFile
    }

    /**
     * Imports a camera capture by preferring the direct local File if populated,
     * and falling back to the content:// URI if needed.
     */
    suspend fun saveCompressedCameraImage(uri: Uri?, filePath: String?): MediaOpResult<SavedImageResult> =
        withContext(Dispatchers.IO) {
            val localFile = filePath?.takeIf { it.isNotBlank() }?.let { File(it) }
            try {
                if (localFile != null && localFile.exists() && localFile.length() > 0L) {
                    val result = processLocalImageFile(localFile)
                    if (result is MediaOpResult.Success) return@withContext result
                }
                if (uri != null) {
                    return@withContext saveCompressedImageFromUri(uri)
                }
                MediaOpResult.Error("تعذر العثور على الصورة الملتقطة. يرجى المحاولة مرة أخرى.")
            } finally {
                try {
                    localFile?.delete()
                } catch (_: Exception) {
                }
            }
        }

    /**
     * Safely imports an image from ANY gallery app, Photo Picker, File Manager,
     * cloud DocumentProvider, or file:// URI using a single-pass copy into internal cache.
     */
    suspend fun saveCompressedImageFromUri(uri: Uri): MediaOpResult<SavedImageResult> =
        withContext(Dispatchers.IO) {
            var tempCopy: File? = null
            try {
                tempCopy = File(importTempDir, "imp_${UUID.randomUUID()}.tmp")
                val copiedBytes = copyUriToFileSinglePass(uri, tempCopy)
                if (copiedBytes <= 0L) {
                    return@withContext MediaOpResult.Error(
                        "تعذر قراءة الصورة المختارة. تأكد من أن الملف متوفر على الجهاز وأنه صورة صالحة."
                    )
                }
                processLocalImageFile(tempCopy)
            } catch (_: SecurityException) {
                MediaOpResult.Error("لا يوجد إذن لقراءة هذا الملف. جرّب اختيار الصورة من معرض الصور أو مدير الملفات.")
            } catch (_: OutOfMemoryError) {
                MediaOpResult.Error("الذاكرة غير كافية لمعالجة هذه الصورة. اختر صورة أصغر حجمًا.")
            } catch (_: Exception) {
                MediaOpResult.Error("تعذر معالجة وحفظ الصورة. يرجى اختيار صورة أخرى.")
            } finally {
                try {
                    tempCopy?.delete()
                } catch (_: Exception) {
                }
            }
        }

    /**
     * Copies raw bytes from a URI ONCE. Handles content://, file://, and falls back to
     * ParcelFileDescriptor if openInputStream returns null or throws on OEM providers.
     */
    private fun copyUriToFileSinglePass(uri: Uri, dest: File): Long {
        // Direct file:// URI
        if (uri.scheme.equals("file", ignoreCase = true)) {
            val src = uri.path?.let { File(it) }
            if (src != null && src.exists() && src.canRead() && src.length() > 0L) {
                src.inputStream().use { input ->
                    FileOutputStream(dest).use { output ->
                        return input.copyTo(output, bufferSize = 32 * 1024)
                    }
                }
            }
        }

        // Primary: ContentResolver.openInputStream (single read)
        try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                }
            }
            if (bytes != null && bytes > 0L) return bytes
        } catch (_: Exception) {
            // Fall through to ParcelFileDescriptor fallback
        }

        // Fallback: openFileDescriptor (handles certain file managers & Samsung/Huawei galleries)
        try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                FileInputStream(pfd.fileDescriptor).use { input ->
                    FileOutputStream(dest).use { output ->
                        val bytes = input.copyTo(output, bufferSize = 32 * 1024)
                        if (bytes > 0L) return bytes
                    }
                }
            }
        } catch (_: Exception) {
            // Handled by caller
        }

        // Final fallback: read file via openTypedAssetFileDescriptor if provider exposes image stream
        try {
            context.contentResolver.openTypedAssetFileDescriptor(uri, "image/*", null)?.use { afd ->
                afd.createInputStream().use { input ->
                    FileOutputStream(dest).use { output ->
                        val bytes = input.copyTo(output, bufferSize = 32 * 1024)
                        if (bytes > 0L) return bytes
                    }
                }
            }
        } catch (_: Exception) {
            // Handled by caller
        }

        return -1L
    }

    private fun processLocalImageFile(sourceFile: File): MediaOpResult<SavedImageResult> {
        if (!sourceFile.exists() || sourceFile.length() <= 0L) {
            return MediaOpResult.Error("ملف الصورة فارغ أو غير موجود.")
        }

        var decoded: Bitmap? = null
        try {
            decoded = decodeBitmapSafely(sourceFile, MAX_IMAGE_DIM)
        } catch (_: OutOfMemoryError) {
            decoded = try {
                decodeBitmapSafely(sourceFile, FALLBACK_IMAGE_DIM)
            } catch (_: OutOfMemoryError) {
                null
            }
        }

        if (decoded == null) {
            return MediaOpResult.Error(
                "صيغة الصورة غير مدعومة أو الملف تالف. الصيغ المدعومة: JPG, PNG, WebP, HEIC, BMP."
            )
        }

        var resized: Bitmap? = null
        var thumb: Bitmap? = null
        return try {
            resized = scaleDownToMax(decoded, MAX_IMAGE_DIM)
            if (resized !== decoded) decoded.recycle()

            thumb = scaleDownToMax(resized, THUMB_DIM)

            val baseId = UUID.randomUUID().toString()
            val fullFile = File(imagesDir, "img_${baseId}.jpg")
            val thumbFile = File(imagesDir, "thumb_${baseId}.jpg")

            FileOutputStream(fullFile).use { out ->
                val ok = resized.compress(Bitmap.CompressFormat.JPEG, FULL_JPEG_QUALITY, out)
                if (!ok) throw IllegalStateException("JPEG compression failed")
            }
            FileOutputStream(thumbFile).use { out ->
                thumb.compress(Bitmap.CompressFormat.JPEG, THUMB_JPEG_QUALITY, out)
            }

            MediaOpResult.Success(
                SavedImageResult(
                    imagePath = fullFile.absolutePath,
                    thumbnailPath = thumbFile.absolutePath,
                    fileName = fullFile.name,
                    sizeBytes = fullFile.length()
                )
            )
        } catch (_: OutOfMemoryError) {
            MediaOpResult.Error("الذاكرة غير كافية لضغط الصورة. اختر صورة أصغر حجمًا.")
        } catch (_: Exception) {
            MediaOpResult.Error("تعذر حفظ الصورة في التخزين الداخلي.")
        } finally {
            if (thumb != null && thumb !== resized && !thumb.isRecycled) thumb.recycle()
            if (resized != null && !resized.isRecycled) resized.recycle()
            if (!decoded.isRecycled) decoded.recycle()
        }
    }

    private fun decodeBitmapSafely(file: File, maxDim: Int): Bitmap? {
        // Primary on API 28+: ImageDecoder supports HEIC/HEIF/WebP/PNG/JPEG/BMP + EXIF automatically!
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val source = ImageDecoder.createSource(file)
                return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = false
                    val srcW = info.size.width
                    val srcH = info.size.height
                    val largest = maxOf(srcW, srcH)
                    if (largest > maxDim) {
                        val ratio = maxDim.toFloat() / largest.toFloat()
                        val targetW = (srcW * ratio).toInt().coerceAtLeast(1)
                        val targetH = (srcH * ratio).toInt().coerceAtLeast(1)
                        decoder.setTargetSize(targetW, targetH)
                    }
                }
            } catch (_: Exception) {
                // Fall back to BitmapFactory below
            }
        }

        // Fallback (and API 24–27): BitmapFactory with bounds pass + EXIF transform
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) {
            return null
        }

        val sampleSize = calculateInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, maxDim)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return null
        val orientation = readExifOrientation(file)
        val transformed = applyExifOrientation(raw, orientation)
        if (transformed !== raw) raw.recycle()
        return transformed
    }

    private fun readExifOrientation(file: File): Int {
        return try {
            val exif = ExifInterface(file.absolutePath)
            exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return try {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        } catch (_: Exception) {
            bitmap
        }
    }

    /**
     * Generates a thumbnail file for an existing high-res image if missing.
     */
    suspend fun ensureThumbnail(imagePath: String?, existingThumbPath: String?): String? =
        withContext(Dispatchers.IO) {
            if (!existingThumbPath.isNullOrBlank() && File(existingThumbPath).exists()) {
                return@withContext existingThumbPath
            }
            val srcFile = imagePath?.takeIf { it.isNotBlank() }?.let { File(it) } ?: return@withContext null
            if (!srcFile.exists()) return@withContext null
            try {
                val bmp = decodeBitmapSafely(srcFile, THUMB_DIM) ?: return@withContext imagePath
                val thumbFile = File(imagesDir, "thumb_${srcFile.nameWithoutExtension.removePrefix("img_")}.jpg")
                FileOutputStream(thumbFile).use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, THUMB_JPEG_QUALITY, out)
                }
                bmp.recycle()
                thumbFile.absolutePath
            } catch (_: Exception) {
                imagePath
            }
        }

    fun decodeImageForExport(imagePath: String?, maxDim: Int = 1024): Bitmap? {
        if (imagePath.isNullOrBlank()) return null
        val file = File(imagePath)
        if (!file.exists() || file.length() <= 0L) return null
        return try {
            decodeBitmapSafely(file, maxDim)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun copyAudioFromUri(uri: Uri, maxSizeMb: Int): MediaOpResult<SavedAudioResult> =
        withContext(Dispatchers.IO) {
            try {
                val resolver = context.contentResolver
                val mimeType = resolver.getType(uri).orEmpty()
                val displayName = queryDisplayName(uri) ?: "audio_${System.currentTimeMillis()}"
                val ext = resolveAudioExtension(displayName, mimeType)

                if (ext !in ALLOWED_AUDIO_EXTENSIONS) {
                    return@withContext MediaOpResult.Error(
                        "صيغة الملف الصوتي غير مدعومة. الصيغ المدعومة: MP3, WAV, M4A, AAC, OGG, FLAC."
                    )
                }

                val maxBytes = maxSizeMb.coerceAtLeast(1).toLong() * 1024L * 1024L
                val reportedSize = queryFileSize(uri)
                if (reportedSize != null && reportedSize > maxBytes) {
                    return@withContext MediaOpResult.Error(
                        "حجم الملف الصوتي يتجاوز الحد الأقصى المسموح ($maxSizeMb ميجابايت)."
                    )
                }

                val targetFile = File(audioDir, "aud_${UUID.randomUUID()}.$ext")
                var totalBytes = 0L
                resolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(targetFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            totalBytes += read
                            if (totalBytes > maxBytes) {
                                targetFile.delete()
                                return@withContext MediaOpResult.Error(
                                    "حجم الملف الصوتي يتجاوز الحد الأقصى المسموح ($maxSizeMb ميجابايت)."
                                )
                            }
                            output.write(buffer, 0, read)
                        }
                    }
                } ?: return@withContext MediaOpResult.Error("تعذر قراءة الملف الصوتي المختار.")

                if (totalBytes == 0L) {
                    targetFile.delete()
                    return@withContext MediaOpResult.Error("الملف الصوتي فارغ أو غير صالح.")
                }

                val durationMs = extractAudioDurationMs(targetFile.absolutePath)
                val finalMime = mimeType.ifBlank { mimeForExtension(ext) }

                MediaOpResult.Success(
                    SavedAudioResult(
                        audioPath = targetFile.absolutePath,
                        fileName = displayName,
                        mimeType = finalMime,
                        sizeBytes = totalBytes,
                        durationMs = durationMs
                    )
                )
            } catch (_: Exception) {
                MediaOpResult.Error("تعذر نسخ الملف الصوتي إلى التخزين الداخلي.")
            }
        }

    fun createNewRecordingFile(): File {
        return File(audioDir, "rec_${UUID.randomUUID()}.m4a")
    }

    suspend fun inspectSavedAudioFile(file: File, displayName: String? = null): SavedAudioResult =
        withContext(Dispatchers.IO) {
            val durationMs = extractAudioDurationMs(file.absolutePath)
            SavedAudioResult(
                audioPath = file.absolutePath,
                fileName = displayName ?: file.name,
                mimeType = mimeForExtension(file.extension.lowercase()),
                sizeBytes = file.length(),
                durationMs = durationMs
            )
        }

    fun deleteFileQuietly(path: String?) {
        if (path.isNullOrBlank()) return
        try {
            val file = File(path)
            val canonical = file.canonicalPath
            val filesRoot = context.filesDir.canonicalPath
            val cacheRoot = context.cacheDir.canonicalPath
            if ((canonical.startsWith(filesRoot) || canonical.startsWith(cacheRoot)) && file.exists()) {
                file.delete()
            }
        } catch (_: Exception) {
        }
    }

    fun cleanupExportsCache() {
        cleanupOldFiles(exportsDir, maxAgeMs = 2L * 60L * 60L * 1000L)
    }

    private fun cleanupOldFiles(dir: File, maxAgeMs: Long) {
        try {
            val now = System.currentTimeMillis()
            dir.listFiles()?.forEach { f ->
                if (f.isFile && now - f.lastModified() > maxAgeMs) {
                    f.delete()
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun extractAudioDurationMs(path: String): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(path)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        } catch (_: Exception) {
            null
        }
    }

    private fun queryFileSize(uri: Uri): Long? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else null
                }
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveAudioExtension(fileName: String, mimeType: String): String {
        val fromName = fileName.substringAfterLast('.', "").lowercase()
        if (fromName in ALLOWED_AUDIO_EXTENSIONS) return fromName
        return when (mimeType.lowercase()) {
            "audio/mpeg", "audio/mp3" -> "mp3"
            "audio/wav", "audio/x-wav", "audio/wave" -> "wav"
            "audio/mp4", "audio/x-m4a", "audio/m4a" -> "m4a"
            "audio/aac", "audio/aacp" -> "aac"
            "audio/ogg", "audio/opus", "application/ogg" -> "ogg"
            "audio/flac", "audio/x-flac" -> "flac"
            else -> fromName
        }
    }

    private fun mimeForExtension(ext: String): String = when (ext.lowercase()) {
        "mp3" -> "audio/mpeg"
        "wav" -> "audio/wav"
        "m4a" -> "audio/mp4"
        "aac" -> "audio/aac"
        "ogg" -> "audio/ogg"
        "flac" -> "audio/flac"
        else -> "audio/*"
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        while ((width / inSampleSize) > maxDim * 2 || (height / inSampleSize) > maxDim * 2) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    private fun scaleDownToMax(bitmap: Bitmap, maxDim: Int): Bitmap {
        val largest = maxOf(bitmap.width, bitmap.height)
        if (largest <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / largest.toFloat()
        val w = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val h = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, w, h, true)
    }
}
