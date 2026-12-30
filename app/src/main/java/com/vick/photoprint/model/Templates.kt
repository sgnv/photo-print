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

/**
 * What the page is printed on. A4 holds more cards of the same sizes.
 *
 * @param dpi resolution of the exported picture. A whole A4 page at 600 dpi would need too much memory.
 */
enum class Paper(val label: String, val shortSide: Float, val longSide: Float, val dpi: Int) {
    PHOTO_4X6("4×6", 4f, 6f, 600),
    A4("A4", 210 / 25.4f, 297 / 25.4f, 400),
}

/** A size of card, held upright or sideways, with its white borders. All sizes are in inches. */
enum class CardSize(val shortSide: Float, val longSide: Float, val border: Float, val textPortrait: Float, val textLandscape: Float) {
    LARGE(4f, 6f, 0.2f, 0.7f, 0.6f),
    MEDIUM(3f, 4f, 0.2f, 0.7f, 0.6f),
    SMALL(2f, 3f, 0.13f, 0.5f, 0.4f),
}

/** A sheet holding one polaroid card or a centred grid of equal ones. All sizes are in inches. */
enum class Template(
    val paper: Paper,
    private val size: CardSize,
    val portrait: Boolean,
    private val columns: Int,
    private val rows: Int,
    landscapeSheet: Boolean,
) {
    ONE_PORTRAIT(Paper.PHOTO_4X6, CardSize.LARGE, true, 1, 1, false),
    ONE_LANDSCAPE(Paper.PHOTO_4X6, CardSize.LARGE, false, 1, 1, true),
    TWO_PORTRAIT(Paper.PHOTO_4X6, CardSize.MEDIUM, true, 2, 1, true),
    TWO_LANDSCAPE(Paper.PHOTO_4X6, CardSize.MEDIUM, false, 1, 2, false),
    FOUR_PORTRAIT(Paper.PHOTO_4X6, CardSize.SMALL, true, 2, 2, false),
    FOUR_LANDSCAPE(Paper.PHOTO_4X6, CardSize.SMALL, false, 2, 2, true),
    A4_TWO_PORTRAIT(Paper.A4, CardSize.LARGE, true, 2, 1, true),
    A4_TWO_LANDSCAPE(Paper.A4, CardSize.LARGE, false, 1, 2, false),
    A4_SIX_PORTRAIT(Paper.A4, CardSize.MEDIUM, true, 3, 2, true),
    A4_SIX_LANDSCAPE(Paper.A4, CardSize.MEDIUM, false, 2, 3, false),
    A4_TWELVE_PORTRAIT(Paper.A4, CardSize.SMALL, true, 4, 3, false),
    A4_TWELVE_LANDSCAPE(Paper.A4, CardSize.SMALL, false, 3, 4, true);

    val count = columns * rows
    val sheetWidth = if (landscapeSheet) paper.longSide else paper.shortSide
    val sheetHeight = if (landscapeSheet) paper.shortSide else paper.longSide
    val cardWidth = if (portrait) size.shortSide else size.longSide
    val cardHeight = if (portrait) size.longSide else size.shortSide
    val border = size.border
    val bottomBorder = if (portrait) size.textPortrait else size.textLandscape

    /** Empty paper around the grid: none on 4x6. */
    private val marginX = (sheetWidth - columns * cardWidth) / 2
    private val marginY = (sheetHeight - rows * cardHeight) / 2

    /** Where to cut the sheet into cards: x positions of the vertical cuts, y of the horizontal ones. */
    val verticalCuts = List(columns + 1) { marginX + it * cardWidth }.filter { it > 0.01f && it < sheetWidth - 0.01f }
    val horizontalCuts = List(rows + 1) { marginY + it * cardHeight }.filter { it > 0.01f && it < sheetHeight - 0.01f }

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
        Box(marginX + (index % columns) * cardWidth, marginY + (index / columns) * cardHeight, cardWidth, cardHeight)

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

        /** The photo counts on offer for a paper, smallest first: the same card sizes in the same order for each. */
        fun counts(paper: Paper) = entries.filter { it.paper == paper }.map { it.count }.distinct()

        fun of(paper: Paper, count: Int, portrait: Boolean) =
            entries.first { it.paper == paper && it.count == count && it.portrait == portrait }
    }
}
