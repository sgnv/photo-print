package com.vick.photoprint.model

/** Zoom 1 = the photo just fills its frame. The centre is a 0..1 position in the rotated photo. */
data class Crop(val zoom: Float = 1f, val cx: Float = 0.5f, val cy: Float = 0.5f)

const val DEFAULT_FONT = "asset:Itim-Regular.ttf"

/** FILM is the orange date inside the photo, INK a black stamp in the white border below it. */
enum class DateStyle { OFF, FILM, INK }

/**
 * TEXT is a polaroid card with a taller bottom border, EVEN has the same border on all sides, and with
 * NONE the photo fills the card. Only TEXT has room for the caption and the ink date; the others hide them.
 */
enum class BorderStyle { TEXT, EVEN, NONE }

/**
 * A picture behind the photo, showing in the card's border. It is faded to white, or to black with [dark],
 * so that the text on it can be read.
 */
data class Background(
    /** File name inside the app's photo folder. Cards can share it. */
    val file: String,
    val width: Int,
    val height: Int,
    val dark: Boolean = false,
    /** 0 = as it is, 1 = plain white or black. */
    val dim: Float = 0.5f,
)

data class PhotoItem(
    val id: String,
    /** File name inside the app's photo folder. */
    val file: String,
    /** Upright size (camera orientation already applied), before [quarterTurns]. */
    val width: Int,
    val height: Int,
    val quarterTurns: Int = 0,
    val crop: Crop = Crop(),
    val lutId: String? = null,
    val lutStrength: Float = 1f,
    val dateStyle: DateStyle = DateStyle.FILM,
    /** Days since 1970-01-01. */
    val date: Long,
    val fileDate: Long,
    val caption: String = "",
    val fontId: String = DEFAULT_FONT,
    val textScale: Float = 1f,
    /** Shape of this photo's card. Starts out matching the photo. */
    val portrait: Boolean = height >= width,
    val borderStyle: BorderStyle = BorderStyle.TEXT,
    val background: Background? = null,
) {
    /** The border image, unless there is no border for it to show in. */
    val shownBackground get() = background.takeIf { borderStyle != BorderStyle.NONE }

    val rotatedWidth get() = if (quarterTurns % 2 == 0) width else height
    val rotatedHeight get() = if (quarterTurns % 2 == 0) height else width
}

data class Collage(
    val count: Int = 2,
    /** Sheet shape while it has no photos; otherwise the photos decide, see [template]. */
    val portrait: Boolean = true,
    /** Always [MAX_PHOTOS] long, so hidden photos survive a switch to a template with fewer cards. */
    val slots: List<PhotoItem?> = List(MAX_PHOTOS) { null },
    /** Given to newly added photos: the style chosen last. */
    val newDateStyle: DateStyle = DateStyle.FILM,
    val newBorderStyle: BorderStyle = BorderStyle.TEXT,
    /** [count] is always one of the counts this paper offers. */
    val paper: Paper = Paper.PHOTO_4X6,
) {
    val visibleSlots get() = slots.take(count)

    /** The one shape all visible photos share, or null if they are mixed. */
    val commonPortrait: Boolean?
        get() {
            val shapes = visibleSlots.mapNotNull { it?.portrait }.distinct()
            return if (shapes.isEmpty()) portrait else shapes.singleOrNull()
        }

    /** The sheet's own layout. A mixed sheet is a portrait one with its landscape cards turned sideways. */
    val template get() = Template.of(paper, count, commonPortrait ?: true)

    /** The layout of one card, which may differ from the sheet's: see [isSideways]. */
    fun cardTemplate(photo: PhotoItem?) = if (photo == null) template else Template.of(paper, count, photo.portrait)

    /** Every picture file this page needs, also those of photos that are hidden now. */
    val files get() = slots.filterNotNull().flatMap { listOfNotNull(it.file, it.background?.file) }.toSet()

    /** Moves to another paper with the same size of cards. Photos without a place there are only hidden. */
    fun on(new: Paper) = copy(paper = new, count = Template.counts(new)[Template.counts(paper).indexOf(count)])

    /** Whether the card is turned a quarter turn anticlockwise on the sheet, its text side facing right. */
    fun isSideways(photo: PhotoItem?) = cardTemplate(photo) != template

    /** What is at a point on the sheet, in inches. */
    fun hit(x: Float, y: Float): Hit? {
        val slot = template.cardAt(x, y) ?: return null
        val photo = slots[slot] ?: return Hit(slot, CardPart.PHOTO)
        val cell = template.card(slot)
        val cx = x - cell.left
        val cy = y - cell.top
        val card = cardTemplate(photo)
        val part = if (isSideways(photo)) card.partAt(cell.height - cy, cx, photo.dateStyle, photo.borderStyle)
        else card.partAt(cx, cy, photo.dateStyle, photo.borderStyle)
        return Hit(slot, part)
    }

    data class Hit(val slot: Int, val part: CardPart)

    companion object {
        const val MAX_PHOTOS = 12
    }
}
