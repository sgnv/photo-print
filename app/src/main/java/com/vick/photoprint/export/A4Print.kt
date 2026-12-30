package com.vick.photoprint.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import com.vick.photoprint.model.Paper
import kotlin.concurrent.thread

/** Opens the print dialog for an exported A4 sheet. */
fun Context.printA4(uri: Uri, landscape: Boolean) {
    val size = PrintAttributes.MediaSize.ISO_A4
    getSystemService(PrintManager::class.java).print(
        "Photo Print A4", A4Print(this, uri),
        PrintAttributes.Builder()
            .setMediaSize(if (landscape) size.asLandscape() else size.asPortrait())
            .setColorMode(PrintAttributes.COLOR_MODE_COLOR).build(),
    )
}

/**
 * Prints the sheet at its real size, centred on the page, whatever paper is chosen. PrintHelper would
 * stretch it to that paper, and shrinks large pictures so far that A4 loses sharpness.
 */
private class A4Print(private val context: Context, private val uri: Uri) : PrintDocumentAdapter() {
    private var media = PrintAttributes.MediaSize.ISO_A4

    override fun onLayout(
        old: PrintAttributes?, new: PrintAttributes, cancel: CancellationSignal, callback: LayoutResultCallback, extras: Bundle?,
    ) {
        if (cancel.isCanceled) return callback.onLayoutCancelled()
        media = new.mediaSize ?: PrintAttributes.MediaSize.ISO_A4
        val info = PrintDocumentInfo.Builder("PhotoPrint_A4.pdf")
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_PHOTO).setPageCount(1).build()
        callback.onLayoutFinished(info, old?.mediaSize != new.mediaSize)
    }

    override fun onWrite(
        pages: Array<out PageRange>, target: ParcelFileDescriptor, cancel: CancellationSignal, callback: WriteResultCallback,
    ) {
        val media = media
        thread {
            try {
                val sheet = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, _, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
                try {
                    if (!cancel.isCanceled) write(sheet, media, target)
                } finally {
                    sheet.recycle()
                }
                if (cancel.isCanceled) callback.onWriteCancelled() else callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: Exception) {
                callback.onWriteFailed(e.message)
            } catch (e: OutOfMemoryError) {
                callback.onWriteFailed("Not enough memory")
            }
        }
    }

    private fun write(sheet: Bitmap, media: PrintAttributes.MediaSize, target: ParcelFileDescriptor) {
        // A PDF measures in points, 72 to the inch; paper sizes come in thousandths of an inch.
        val width = Math.round(media.widthMils * 0.072f)
        val height = Math.round(media.heightMils * 0.072f)
        val pdf = PdfDocument()
        try {
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(width, height, 1).create())
            page.canvas.translate(width / 2f, height / 2f)
            if ((width > height) != (sheet.width > sheet.height)) page.canvas.rotate(90f)
            val w = sheet.width * 72f / Paper.A4.dpi
            val h = sheet.height * 72f / Paper.A4.dpi
            page.canvas.drawBitmap(sheet, null, RectF(-w / 2, -h / 2, w / 2, h / 2), Paint(Paint.FILTER_BITMAP_FLAG))
            pdf.finishPage(page)
            ParcelFileDescriptor.AutoCloseOutputStream(target).use(pdf::writeTo)
        } finally {
            pdf.close()
        }
    }
}
