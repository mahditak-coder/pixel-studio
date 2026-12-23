package ir.pixelstudio.app.export

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import ir.pixelstudio.app.core.OutputNaming
import java.io.File
import java.io.IOException

/** Saves the finished MP4, SRT and cover image into public MediaStore collections. */
object MediaStoreSaver {

    fun save(context: Context, source: File, displayName: String): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, OutputNaming.MIME_MP4)
            put(MediaStore.Video.Media.RELATIVE_PATH, OutputNaming.RELATIVE_PATH)
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: throw IOException("ساخت فایل در گالری ناموفق بود (MediaStore).")
        try {
            resolver.openOutputStream(uri)?.use { out ->
                source.inputStream().use { input -> input.copyTo(out) }
            } ?: throw IOException("باز کردن فایل خروجی در گالری ناموفق بود.")
            val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            return uri
        } catch (e: Exception) {
            try { resolver.delete(uri, null, null) } catch (_: Exception) {}
            throw e
        }
    }

    /** Saves the .srt subtitle file next to the MP4 in Movies/PixelStudio. */
    fun saveSrt(context: Context, srtText: String, displayName: String): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, displayName)
            put(MediaStore.Downloads.MIME_TYPE, "application/x-subrip")
            put(MediaStore.Downloads.RELATIVE_PATH, OutputNaming.RELATIVE_PATH)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values)
            ?: throw IOException("ساخت فایل زیرنویس در گالری ناموفق بود (MediaStore).")
        try {
            resolver.openOutputStream(uri)?.use { out ->
                out.write(srtText.toByteArray(Charsets.UTF_8))
            } ?: throw IOException("باز کردن فایل زیرنویس ناموفق بود.")
            val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            return uri
        } catch (e: Exception) {
            try { resolver.delete(uri, null, null) } catch (_: Exception) {}
            throw e
        }
    }

    /** Saves the cover image as JPEG in Pictures/PixelStudio. */
    fun saveCover(context: Context, bitmap: Bitmap, displayName: String): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, OutputNaming.COVER_RELATIVE_PATH)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values)
            ?: throw IOException("ساخت فایل کاور در گالری ناموفق بود (MediaStore).")
        try {
            resolver.openOutputStream(uri)?.use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)) {
                    throw IOException("فشرده‌سازی تصویر کاور ناموفق بود.")
                }
            } ?: throw IOException("باز کردن فایل کاور ناموفق بود.")
            val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            return uri
        } catch (e: Exception) {
            try { resolver.delete(uri, null, null) } catch (_: Exception) {}
            throw e
        }
    }

    fun displayPath(displayName: String): String {
        val base = Environment.DIRECTORY_MOVIES
        return "$base/${OutputNaming.ALBUM_DIR}/$displayName"
    }

    fun coverDisplayPath(displayName: String): String {
        val base = Environment.DIRECTORY_PICTURES
        return "$base/${OutputNaming.ALBUM_DIR}/$displayName"
    }
}
