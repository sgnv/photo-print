package com.vick.photoprint.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.vick.photoprint.model.PhotoItem
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlin.math.sqrt

/** Keeps private copies of picked photos, so a collage survives the original being moved. */
class PhotoStore(private val context: Context) {
    private val dir = File(context.filesDir, "photos").apply { mkdirs() }

    fun import(uri: Uri): PhotoItem {
        val id = UUID.randomUUID().toString()
        val file = File(dir, id)
        try {
            context.copyToFile(uri, file, maxBytes = 300L shl 20)
            var width = 0
            var height = 0
            // A tiny decode proves the file is readable and gives its upright size.
            decode(file) { w, h -> width = w; height = h; 64 }.recycle()
            val exif = runCatching { ExifInterface(file) }.getOrNull()
            val date = PhotoDate.resolve(
                listOf(ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED, ExifInterface.TAG_DATETIME)
                    .map { exif?.getAttribute(it) },
                context.lastModified(uri), ZoneId.systemDefault(), LocalDate.now(),
            ).toEpochDay()
            return PhotoItem(id = id, file = id, width = width, height = height, date = date, fileDate = date)
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }

    /** Decodes upright, in sRGB, with the long side at most [longSide] pixels. Never enlarges. */
    fun load(name: String, longSide: Int): Bitmap = decode(File(dir, name)) { _, _ -> longSide }

    private fun decode(file: File, longSide: (Int, Int) -> Int): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            val scale = minOf(
                1.0,
                longSide(w, h).toDouble() / maxOf(w, h),
                sqrt(MAX_PIXELS / (w.toDouble() * h)),
            )
            if (scale < 1.0) decoder.setTargetSize(
                (w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1),
            )
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
        }

    fun deleteAllExcept(names: Set<String>) {
        dir.listFiles().orEmpty().filter { it.name !in names }.forEach { it.delete() }
    }

    private companion object {
        const val MAX_PIXELS = 24_000_000.0
    }
}
