package com.vick.photoprint.render

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.vick.photoprint.model.Background
import com.vick.photoprint.model.BorderStyle
import com.vick.photoprint.model.Box
import com.vick.photoprint.model.Collage
import com.vick.photoprint.model.Crop
import com.vick.photoprint.model.DateStyle
import com.vick.photoprint.model.PhotoItem
import com.vick.photoprint.model.Template
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Draws the collage for both the on-screen preview and the exported file. The only difference
 * between them is [pxPerInch][drawSheet] and the resolution of the bitmaps passed in.
 */
class SheetRenderer(
    private val stampFace: Typeface, private val inkFace: Typeface, private val captionFace: (String) -> Typeface,
) {

    /** @param editing also draws placeholders and card outlines, which are never printed. */
    fun drawSheet(
        canvas: Canvas, collage: Collage, pxPerInch: Float, editing: Boolean,
        backgroundFor: (Background) -> Bitmap? = { null },
        bitmapFor: (PhotoItem) -> Bitmap?,
    ) {
        val t = collage.template
        canvas.drawRect(
            0f, 0f, t.sheetWidth * pxPerInch, t.sheetHeight * pxPerInch,
            Paint().apply { color = Color.WHITE },
        )
        collage.visibleSlots.forEachIndexed { i, photo ->
            drawCardOnSheet(canvas, collage, i, pxPerInch, editing, photo?.let(bitmapFor), photo?.shownBackground?.let(backgroundFor))
        }
        drawCutGuides(canvas, t, pxPerInch)
    }

    /** Draws the card of [slot] at its place on the sheet, turned sideways if it has to be. */
    fun drawCardOnSheet(
        canvas: Canvas, collage: Collage, slot: Int, ppi: Float, editing: Boolean, bitmap: Bitmap?, background: Bitmap? = null,
    ) {
        val photo = collage.slots[slot]
        val cell = collage.template.card(slot)
        canvas.save()
        canvas.translate(cell.left * ppi, cell.top * ppi)
        if (collage.isSideways(photo)) {
            canvas.translate(0f, cell.height * ppi)
            canvas.rotate(-90f)
        }
        drawCard(canvas, collage.cardTemplate(photo), photo, ppi, editing, bitmap, slot, background)
        canvas.restore()
    }

    /** Dotted lines between the cards. Draw them last: every card paints its own white background. */
    fun drawCutGuides(canvas: Canvas, t: Template, ppi: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF9A9DA1.toInt(); strokeWidth = CUT_DOT * ppi; strokeCap = Paint.Cap.ROUND
        }
        fun dots(length: Float) = List((length / CUT_SPACING).roundToInt()) { (it + 0.5f) * CUT_SPACING * ppi }
        for (x in t.verticalCuts) for (y in dots(t.sheetHeight)) canvas.drawPoint(x * ppi, y, paint)
        for (y in t.horizontalCuts) for (x in dots(t.sheetWidth)) canvas.drawPoint(x, y * ppi, paint)
    }

    /** @param slot picks the colour of an empty card's placeholder; it has no effect unless [editing]. */
    fun drawCard(
        canvas: Canvas, t: Template, photo: PhotoItem?, ppi: Float, editing: Boolean, bitmap: Bitmap?,
        slot: Int = 0, background: Bitmap? = null,
    ) {
        canvas.drawRect(
            0f, 0f, t.cardWidth * ppi, t.cardHeight * ppi, Paint().apply { color = Color.WHITE },
        )
        photo?.shownBackground?.let { drawBackground(canvas, it, background, RectF(0f, 0f, t.cardWidth * ppi, t.cardHeight * ppi)) }
        val border = photo?.borderStyle ?: BorderStyle.TEXT
        val hasTextBorder = border == BorderStyle.TEXT
        val frame = t.frame(border).px(ppi)
        if (editing) drawEditingAids(canvas, t, ppi, frame, if (photo == null) PLACEHOLDERS[slot % PLACEHOLDERS.size] else null)
        if (photo == null) return
        if (bitmap != null) drawPicture(canvas, bitmap, photo.crop, photo.quarterTurns, frame)
        when (photo.dateStyle) {
            DateStyle.OFF -> {}
            DateStyle.FILM -> drawDate(canvas, photo.date, t.filmDateFrame(border).px(ppi), t.filmDateSize * ppi)
            DateStyle.INK -> if (hasTextBorder) drawInkDate(canvas, photo, t.inkDateArea.px(ppi), t.inkDateSize * ppi)
        }
        if (!hasTextBorder) return
        val captionArea = if (photo.dateStyle == DateStyle.INK) t.captionAreaBesideDate else t.captionArea
        drawCaption(canvas, photo, captionArea.px(ppi))
    }

    private fun drawEditingAids(canvas: Canvas, t: Template, ppi: Float, frame: RectF, empty: Placeholder?) {
        canvas.drawRect(frame, Paint().apply { color = empty?.fill ?: 0xFFE3E4E6.toInt() })
        if (empty != null) {
            val arm = min(frame.width(), frame.height()) * 0.09f
            val plus = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = empty.plus; strokeWidth = arm * 0.2f; strokeCap = Paint.Cap.ROUND
            }
            canvas.drawLine(frame.centerX() - arm, frame.centerY(), frame.centerX() + arm, frame.centerY(), plus)
            canvas.drawLine(frame.centerX(), frame.centerY() - arm, frame.centerX(), frame.centerY() + arm, plus)
        }
        canvas.drawRect(
            0f, 0f, t.cardWidth * ppi, t.cardHeight * ppi,
            Paint().apply { style = Paint.Style.STROKE; color = 0xFFD0D2D5.toInt(); strokeWidth = 1f },
        )
    }

    /** The border image, centred and filling the card, faded so that text on it can be read. */
    private fun drawBackground(canvas: Canvas, background: Background, bitmap: Bitmap?, card: RectF) {
        if (bitmap != null) drawPicture(canvas, bitmap, Crop(), 0, card)
        val fade = Paint().apply {
            color = if (background.dark) Color.BLACK else Color.WHITE
            alpha = (background.dim.coerceIn(0f, 1f) * 255).roundToInt()
        }
        canvas.drawRect(card, fade)
    }

    /** Colour of what is written in the border: white if that has been darkened. */
    private fun inkColor(photo: PhotoItem, normal: Int) = if (photo.shownBackground?.dark == true) Color.WHITE else normal

    private fun drawPicture(canvas: Canvas, bitmap: Bitmap, crop: Crop, quarterTurns: Int, frame: RectF) {
        val odd = quarterTurns % 2 != 0
        val bw = bitmap.width.toFloat()
        val bh = bitmap.height.toFloat()
        val rw = if (odd) bh else bw
        val rh = if (odd) bw else bh
        val src = CropMath.source(rw, rh, frame.width() / frame.height(), crop)
        val scale = frame.width() / src.width
        val m = Matrix().apply {
            postTranslate(-bw / 2, -bh / 2)
            postRotate(90f * quarterTurns)
            postTranslate(rw / 2 - src.left, rh / 2 - src.top)
            postScale(scale, scale)
            postTranslate(frame.left, frame.top)
        }
        canvas.save()
        canvas.clipRect(frame)
        canvas.drawBitmap(bitmap, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        canvas.restore()
    }

    /** Orange film-camera date, inside the photo at its bottom right. */
    private fun drawDate(canvas: Canvas, epochDay: Long, frame: RectF, size: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = stampFace; textSize = size }
        val gap = size * 0.5f
        val tick = size * 0.3f
        val parts = FilmDate.parts(epochDay)
        val widths = parts.map(paint::measureText)
        val margin = size * 1.1f
        val baseline = frame.bottom - margin
        val left = frame.right - margin - tick - widths.sum() - gap * (parts.size - 1)

        // The segment font has no apostrophe, so draw one as a short slanted segment.
        val apostrophe = Path().apply {
            moveTo(left + size * 0.10f, baseline - size)
            lineTo(left + size * 0.22f, baseline - size)
            lineTo(left + size * 0.15f, baseline - size * 0.68f)
            lineTo(left + size * 0.05f, baseline - size * 0.68f)
            close()
        }
        fun pass() {
            canvas.drawPath(apostrophe, paint)
            var x = left + tick
            parts.forEachIndexed { i, s ->
                canvas.drawText(s, x, baseline, paint)
                x += widths[i] + gap
            }
        }
        canvas.save()
        canvas.clipRect(frame)
        paint.color = 0xB3FF4A00.toInt()
        paint.maskFilter = BlurMaskFilter(size * 0.2f, BlurMaskFilter.Blur.NORMAL)
        pass()
        paint.maskFilter = null
        paint.color = 0xFFFF9A2E.toInt()
        pass()
        canvas.restore()
    }

    /** Black rubber-stamp date in the white border, its right edge in line with the photo's. */
    private fun drawInkDate(canvas: Canvas, photo: PhotoItem, area: RectF, maxSize: Float) {
        val text = FilmDate.inkText(photo.date)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            typeface = inkFace
            color = inkColor(photo, 0xFF141416.toInt())
            textSize = maxSize
        }
        paint.textSize *= min(1f, area.width() * 0.98f / paint.measureText(text))
        val size = paint.textSize
        val width = paint.measureText(text)
        val left = area.right - width
        val b = Rect()
        paint.getTextBounds(text, 0, text.length, b)

        canvas.saveLayer(area, null)
        canvas.drawText(text, left, area.centerY() - b.exactCenterY(), paint)
        // Wear the ink away. Seeded and relative to the text size, so preview and print look the same.
        val random = Random(photo.id.hashCode())
        val wear = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
        fun spot(radius: Float) {
            val x = left + random.nextFloat() * width
            val y = area.centerY() + (random.nextFloat() - 0.5f) * size
            if (radius > size * 0.1f) {
                wear.shader = RadialGradient(x, y, radius, 0x80000000.toInt(), 0, Shader.TileMode.CLAMP)
            } else {
                wear.shader = null
                wear.color = 0xD0000000.toInt()
            }
            canvas.drawCircle(x, y, radius, wear)
        }
        repeat(9) { spot(size * (0.3f + 0.4f * random.nextFloat())) }
        repeat(220) { spot(size * (0.008f + 0.022f * random.nextFloat())) }
        canvas.restore()
    }

    /** Caption in the white border under the photo. [area] never overlaps the photo. */
    private fun drawCaption(canvas: Canvas, photo: PhotoItem, area: RectF) {
        val layout = layoutCaption(photo, area) ?: return
        canvas.save()
        canvas.clipRect(area)
        canvas.drawText(layout.text, layout.x, layout.baseline, layout.paint)
        canvas.restore()
    }

    internal class CaptionLayout(val text: String, val x: Float, val baseline: Float, val paint: Paint, val ink: RectF)

    /** Shrinks and positions the caption so all of its ink, Thai tone marks included, fits [area]. */
    internal fun layoutCaption(photo: PhotoItem, area: RectF): CaptionLayout? {
        val text = photo.caption.replace('\n', ' ').trim()
        if (text.isEmpty()) return null
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            typeface = captionFace(photo.fontId)
            color = inkColor(photo, 0xFF26282B.toInt())
            textSize = area.height() * 0.62f * photo.textScale
        }
        val b = Rect()
        paint.getTextBounds(text, 0, text.length, b)
        // Glyph widths do not scale exactly with text size, so measure again after each step.
        while (paint.textSize > 1f) {
            val fit = min((area.width() - 2f) / maxOf(1, b.width()), (area.height() - 2f) / maxOf(1, b.height()))
            if (fit >= 1f) break
            paint.textSize *= min(fit, 0.99f)
            paint.getTextBounds(text, 0, text.length, b)
        }
        // A shared baseline keeps neighbouring captions level; move it only if ink would spill out.
        val low = area.top - b.top
        val high = area.bottom - b.bottom
        val baseline = (area.centerY() + paint.textSize * 0.25f).coerceIn(low, maxOf(low, high))
        val x = area.centerX() - b.exactCenterX()
        return CaptionLayout(
            text, x, baseline, paint,
            RectF(x + b.left, baseline + b.top, x + b.right, baseline + b.bottom),
        )
    }

    private fun Box.px(ppi: Float) = RectF(left * ppi, top * ppi, right * ppi, bottom * ppi)

    private class Placeholder(val fill: Int, val plus: Int)

    private companion object {
        /** Blue, red, yellow and green, by slot. On screen only. */
        val PLACEHOLDERS = listOf(
            Placeholder(0xFFD2E3FC.toInt(), 0xFF1A73E8.toInt()),
            Placeholder(0xFFFAD2CF.toInt(), 0xFFD93025.toInt()),
            Placeholder(0xFFFEEFC3.toInt(), 0xFFB06000.toInt()),
            Placeholder(0xFFCEEAD6.toInt(), 0xFF188038.toInt()),
        )

        /** Size and spacing of the cutting guide dots, in inches. */
        const val CUT_DOT = 0.012f
        const val CUT_SPACING = 0.05f
    }
}
