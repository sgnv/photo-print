package com.vick.photoprint.export

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import com.vick.photoprint.data.PhotoStore
import com.vick.photoprint.lut.LutStore
import com.vick.photoprint.lut.applyLut
import com.vick.photoprint.model.Collage
import com.vick.photoprint.model.PhotoItem
import com.vick.photoprint.model.Template
import com.vick.photoprint.render.CropMath
import com.vick.photoprint.render.SheetRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

class Exporter(
    private val context: Context,
    private val photos: PhotoStore,
    private val luts: LutStore,
    private val renderer: SheetRenderer,
) {
    /** Saves the sheet to Pictures/PhotoPrint and returns its address. */
    suspend fun export(collage: Collage): Uri = withContext(Dispatchers.Default) {
        val sheet = render(collage)
        val jpeg = ByteArrayOutputStream().use {
            if (!sheet.compress(Bitmap.CompressFormat.JPEG, 97, it)) throw IOException("The picture could not be encoded")
            JpegDpi.set(it.toByteArray(), DPI)
        }
        sheet.recycle()
        withContext(Dispatchers.IO) { save(jpeg) }
    }

    suspend fun render(collage: Collage): Bitmap {
        val t = collage.template
        val sheet = Bitmap.createBitmap(
            (t.sheetWidth * DPI).roundToInt(), (t.sheetHeight * DPI).roundToInt(), Bitmap.Config.ARGB_8888,
        )
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.WHITE)
        // One photo at a time keeps memory use flat.
        collage.visibleSlots.forEachIndexed { i, photo ->
            if (photo == null) return@forEachIndexed
            val card = t.card(i)
            val bitmap = fullQuality(photo, t)
            canvas.save()
            canvas.translate(card.left * DPI, card.top * DPI)
            renderer.drawCard(canvas, t, photo, DPI.toFloat(), false, bitmap)
            canvas.restore()
            bitmap.recycle()
        }
        renderer.drawCutGuides(canvas, t, DPI.toFloat())
        return sheet
    }

    private suspend fun fullQuality(photo: PhotoItem, t: Template): Bitmap {
        val w = photo.rotatedWidth.toFloat()
        val h = photo.rotatedHeight.toFloat()
        val shown = CropMath.source(w, h, t.frame.aspect, photo.crop)
        // Decode just large enough that the visible part has one photo pixel per printed dot.
        val longSide = ceil(maxOf(w, h) * t.frame.width * DPI / shown.width).toInt()
        val base = photos.load(photo.file, longSide)
        val lut = photo.lutId?.let {
            luts.load(it) ?: throw IOException("Filter \"${it.removeSuffix(".cube")}\" could not be read")
        } ?: return base
        return applyLut(base, lut, photo.lutStrength).also { if (it !== base) base.recycle() }
    }

    private fun save(jpeg: ByteArray): Uri {
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.US))
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "PhotoPrint_$stamp.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/PhotoPrint")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
            ?: throw IOException("The phone refused to create the file")
        try {
            (resolver.openOutputStream(uri) ?: throw IOException("The file could not be written")).use { it.write(jpeg) }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            return uri
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    companion object {
        const val DPI = 600
    }
}
