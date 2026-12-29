package com.vick.photoprint.model

import kotlin.math.min
import kotlin.math.sqrt

/** A rectangle in inches. */
data class Box(val left: Float, val top: Float, val width: Float, val height: Float) {
    val right get() = left + width
    val bottom get() = top + height
    val aspect get() = width / height
    fun contains(x: Float, y: Float) = x >= left && x < right && y >= top && y < bottom
}

/** The parts of a card that can be tapped to edit them. */
enum class CardPart { PHOTO, DATE, TEXT }

/** A 4x6 sheet holding one polaroid card, or split into equal ones. All sizes are in inches. */
enum class Template(
    val count: Int,
    val portrait: Boolean,
    val sheetWidth: Float,
    val sheetHeight: Float,
    private val columns: Int,
    private val rows: Int,
    val border: Float,
    val bottomBorder: Float,
) {
    ONE_PORTRAIT(1, true, 4f, 6f, 1, 1, 0.2f, 0.7f),
    ONE_LANDSCAPE(1, false, 6f, 4f, 1, 1, 0.2f, 0.6f),
    TWO_PORTRAIT(2, true, 6f, 4f, 2, 1, 0.2f, 0.7f),
    TWO_LANDSCAPE(2, false, 4f, 6f, 1, 2, 0.2f, 0.6f),
    FOUR_PORTRAIT(4, true, 4f, 6f, 2, 2, 0.13f, 0.5f),
    FOUR_LANDSCAPE(4, false, 6f, 4f, 2, 2, 0.13f, 0.4f);

    val cardWidth get() = sheetWidth / columns
    val cardHeight get() = sheetHeight / rows

    /** Where to cut the sheet into cards: x positions of the vertical cuts, y of the horizontal ones. */
    val verticalCuts get() = List(columns - 1) { (it + 1) * cardWidth }
    val horizontalCuts get() = List(rows - 1) { (it + 1) * cardHeight }

    /** Photo area of a card with a text border, relative to its card. */
    val frame get() = Box(border, border, cardWidth - 2 * border, cardHeight - border - bottomBorder)

    /** Photo area, relative to its card. */
    fun frame(style: BorderStyle) = when (style) {
        BorderStyle.TEXT -> frame
        BorderStyle.EVEN -> Box(border, border, cardWidth - 2 * border, cardHeight - 2 * border)
        BorderStyle.NONE -> Box(0f, 0f, cardWidth, cardHeight)
    }

    /** The film date sits in the bottom right corner of this. Without a border it keeps clear of the cut. */
    fun filmDateFrame(style: BorderStyle) = frame(if (style == BorderStyle.NONE) BorderStyle.EVEN else style)

    /** Where the caption may be drawn: inside the white bottom border, relative to its card. */
    val captionArea: Box
        get() {
            val f = frame
            return Box(f.left, f.bottom + bottomBorder * 0.1f, f.width, bottomBorder * 0.72f)
        }

    /** Where the ink date goes: the right end of [captionArea], under the photo's bottom right corner. */
    val inkDateArea: Box
        get() {
            val a = captionArea
            val width = bottomBorder * 1.65f
            return Box(a.right - width, a.top, width, a.height)
        }

    /** What is left of [captionArea] when the card has an ink date. */
    val captionAreaBesideDate: Box
        get() = captionArea.let { it.copy(width = it.width - inkDateArea.width - bottomBorder * 0.15f) }

    /** Text size of the film date, which is also its digit height. Smaller only on small photos. */
    val filmDateSize get() = min(FILM_DATE_SIZE, sqrt(frame.width * frame.height) * 0.05f)

    /** Text size of the ink date. Smaller only in narrow borders. */
    val inkDateSize get() = min(INK_DATE_SIZE, inkDateArea.height * 0.34f)

    fun card(index: Int) =
        Box((index % columns) * cardWidth, (index / columns) * cardHeight, cardWidth, cardHeight)

    fun cardAt(x: Float, y: Float): Int? = (0 until count).firstOrNull { card(it).contains(x, y) }

    /** What is at a point on the card. The date's area is larger than its digits, to be easy to tap. */
    fun partAt(x: Float, y: Float, dateStyle: DateStyle, borderStyle: BorderStyle): CardPart {
        val f = filmDateFrame(borderStyle)
        return when {
            borderStyle == BorderStyle.TEXT && y >= f.bottom -> if (dateStyle == DateStyle.INK && x >= inkDateArea.left) CardPart.DATE else CardPart.TEXT
            dateStyle == DateStyle.FILM && x >= f.right - filmDateSize * 8.5f && y >= f.bottom - filmDateSize * 4 -> CardPart.DATE
            else -> CardPart.PHOTO
        }
    }

    companion object {
        /** 3 mm: a camera's date is 0.7 mm high on the negative, and a 4x6 print enlarges that 4.2 times. */
        const val FILM_DATE_SIZE = 0.118f

        /** Makes the date 20 mm wide, like a small office date stamp. */
        const val INK_DATE_SIZE = 0.136f

        /** The photo counts on offer, smallest first. */
        val counts = entries.map { it.count }.distinct()

        fun of(count: Int, portrait: Boolean) =
            entries.first { it.count == count && it.portrait == portrait }
    }
}
