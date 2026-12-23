package com.vick.photoprint.model

/** A rectangle in inches. */
data class Box(val left: Float, val top: Float, val width: Float, val height: Float) {
    val right get() = left + width
    val bottom get() = top + height
    val aspect get() = width / height
    fun contains(x: Float, y: Float) = x >= left && x < right && y >= top && y < bottom
}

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

    /** Photo area, relative to its card. */
    val frame get() = Box(border, border, cardWidth - 2 * border, cardHeight - border - bottomBorder)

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

    fun card(index: Int) =
        Box((index % columns) * cardWidth, (index / columns) * cardHeight, cardWidth, cardHeight)

    fun cardAt(x: Float, y: Float): Int? = (0 until count).firstOrNull { card(it).contains(x, y) }

    companion object {
        /** The photo counts on offer, smallest first. */
        val counts = entries.map { it.count }.distinct()

        fun of(count: Int, portrait: Boolean) =
            entries.first { it.count == count && it.portrait == portrait }
    }
}
