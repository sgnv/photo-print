package com.vick.photoprint.model

/** Zoom 1 = the photo just fills its frame. The centre is a 0..1 position in the rotated photo. */
data class Crop(val zoom: Float = 1f, val cx: Float = 0.5f, val cy: Float = 0.5f)

const val DEFAULT_FONT = "asset:Itim-Regular.ttf"

/** FILM is the orange date inside the photo, INK a black stamp in the white border below it. */
enum class DateStyle { OFF, FILM, INK }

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
) {
    val rotatedWidth get() = if (quarterTurns % 2 == 0) width else height
    val rotatedHeight get() = if (quarterTurns % 2 == 0) height else width
}

data class Collage(
    val count: Int = 2,
    val portrait: Boolean = true,
    /** Always [MAX_PHOTOS] long, so hidden photos survive a switch to a template with fewer cards. */
    val slots: List<PhotoItem?> = List(MAX_PHOTOS) { null },
    /** Given to newly added photos: the style chosen last. */
    val newDateStyle: DateStyle = DateStyle.FILM,
) {
    val template get() = Template.of(count, portrait)
    val visibleSlots get() = slots.take(count)

    companion object {
        const val MAX_PHOTOS = 4
    }
}
