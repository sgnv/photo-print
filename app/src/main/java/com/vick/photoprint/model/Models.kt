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
) {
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
) {
    val visibleSlots get() = slots.take(count)

    /** The one shape all visible photos share, or null if they are mixed. */
    val commonPortrait: Boolean?
        get() {
            val shapes = visibleSlots.mapNotNull { it?.portrait }.distinct()
            return if (shapes.isEmpty()) portrait else shapes.singleOrNull()
        }

    /** The sheet's own layout. A mixed sheet is a portrait one with its landscape cards turned sideways. */
    val template get() = Template.of(count, commonPortrait ?: true)

    /** The layout of one card, which may differ from the sheet's: see [isSideways]. */
    fun cardTemplate(photo: PhotoItem?) = if (photo == null) template else Template.of(count, photo.portrait)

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
        const val MAX_PHOTOS = 4
    }
}
