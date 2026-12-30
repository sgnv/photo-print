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
import com.vick.photoprint.model.Background
import com.vick.photoprint.model.Box
import com.vick.photoprint.model.Collage
import com.vick.photoprint.model.Crop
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
            JpegDpi.set(it.toByteArray(), collage.paper.dpi)
        }
        sheet.recycle()
        withContext(Dispatchers.IO) { save(jpeg) }
    }

    suspend fun render(collage: Collage): Bitmap {
        val t = collage.template
        val dpi = collage.paper.dpi
        val sheet = Bitmap.createBitmap(
            (t.sheetWidth * dpi).roundToInt(), (t.sheetHeight * dpi).roundToInt(), Bitmap.Config.ARGB_8888,
        )
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.WHITE)
        // One photo at a time keeps memory use flat.
        // Cards often share a border image, so the last one is kept for the next card.
        var background: Bitmap? = null
        var loaded: Pair<String, Template>? = null
        collage.visibleSlots.forEachIndexed { i, photo ->
            if (photo == null) return@forEachIndexed
            val card = collage.cardTemplate(photo)
            val wanted = photo.shownBackground?.let { it.file to card }
            if (wanted != loaded) {
                background?.recycle()
                background = photo.shownBackground?.let { fullQuality(it, card) }
                loaded = wanted
            }
            val bitmap = fullQuality(photo, card)
            renderer.drawCardOnSheet(canvas, collage, i, dpi.toFloat(), false, bitmap, background)
            bitmap.recycle()
        }
        background?.recycle()
        renderer.drawCutGuides(canvas, t, dpi.toFloat())
        return sheet
    }

    private fun fullQuality(b: Background, t: Template): Bitmap {
        val card = Box(0f, 0f, t.cardWidth, t.cardHeight)
        return photos.load(b.file, longSide(b.width.toFloat(), b.height.toFloat(), card, Crop(), t.paper.dpi))
    }

    /** Just large enough that the visible part has one photo pixel per printed dot. */
    private fun longSide(w: Float, h: Float, frame: Box, crop: Crop, dpi: Int) =
        ceil(maxOf(w, h) * frame.width * dpi / CropMath.source(w, h, frame.aspect, crop).width).toInt()

    private suspend fun fullQuality(photo: PhotoItem, t: Template): Bitmap {
        val w = photo.rotatedWidth.toFloat()
        val h = photo.rotatedHeight.toFloat()
        val base = photos.load(photo.file, longSide(w, h, t.frame(photo.borderStyle), photo.crop, t.paper.dpi))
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
}
