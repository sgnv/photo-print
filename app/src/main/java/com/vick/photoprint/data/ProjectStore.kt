package com.vick.photoprint.data

import android.content.Context
import android.util.AtomicFile
import com.vick.photoprint.model.BorderStyle
import com.vick.photoprint.model.Collage
import com.vick.photoprint.model.Crop
import com.vick.photoprint.model.DateStyle
import com.vick.photoprint.model.PhotoItem
import com.vick.photoprint.model.Template
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Saves the current collage so it is still there after the app is closed. */
class ProjectStore(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "collage.json"))

    @Synchronized
    fun save(collage: Collage) {
        val out = file.startWrite()
        try {
            out.write(toJson(collage).toString().toByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }

    fun load(): Collage = runCatching { fromJson(JSONObject(String(file.readFully()))) }.getOrDefault(Collage())

    companion object {
        fun toJson(c: Collage) = JSONObject()
            .put("count", c.count)
            .put("portrait", c.portrait)
            .put("newDateStyle", c.newDateStyle.name)
            .put("newBorderStyle", c.newBorderStyle.name)
            .put("slots", JSONArray().apply { c.slots.forEach { put(it?.let(::photo) ?: JSONObject.NULL) } })

        private fun photo(p: PhotoItem) = JSONObject()
            .put("id", p.id).put("file", p.file).put("width", p.width).put("height", p.height)
            .put("quarterTurns", p.quarterTurns)
            .put("zoom", p.crop.zoom.toDouble()).put("cx", p.crop.cx.toDouble()).put("cy", p.crop.cy.toDouble())
            .put("lutId", p.lutId ?: JSONObject.NULL).put("lutStrength", p.lutStrength.toDouble())
            .put("dateStyle", p.dateStyle.name).put("date", p.date).put("fileDate", p.fileDate)
            .put("caption", p.caption).put("fontId", p.fontId).put("textScale", p.textScale.toDouble())
            .put("portrait", p.portrait).put("borderStyle", p.borderStyle.name)

        fun fromJson(o: JSONObject): Collage {
            val a = o.getJSONArray("slots")
            val portrait = o.getBoolean("portrait")
            return Collage(
                count = o.getInt("count").takeIf { it in Template.counts } ?: 2,
                portrait = portrait,
                slots = List(Collage.MAX_PHOTOS) { a.optJSONObject(it)?.let { p -> photo(p, portrait) } },
                newDateStyle = o.dateStyle("newDateStyle") ?: DateStyle.FILM,
                newBorderStyle = o.borderStyle("newBorderStyle"),
            )
        }

        private fun photo(o: JSONObject, sheetPortrait: Boolean) = PhotoItem(
            id = o.getString("id"), file = o.getString("file"),
            width = o.getInt("width"), height = o.getInt("height"),
            quarterTurns = o.getInt("quarterTurns"),
            crop = Crop(o.float("zoom"), o.float("cx"), o.float("cy")),
            lutId = if (o.isNull("lutId")) null else o.getString("lutId"),
            lutStrength = o.float("lutStrength"),
            // Collages saved by older versions only have showDate.
            dateStyle = o.dateStyle("dateStyle") ?: if (o.optBoolean("showDate", true)) DateStyle.FILM else DateStyle.OFF,
            date = o.getLong("date"), fileDate = o.getLong("fileDate"),
            caption = o.getString("caption"), fontId = o.getString("fontId"), textScale = o.float("textScale"),
            // Older versions had one setting for the whole sheet.
            portrait = o.optBoolean("portrait", sheetPortrait),
            borderStyle = o.borderStyle("borderStyle"),
        )

        private fun JSONObject.dateStyle(key: String) = DateStyle.entries.find { it.name == optString(key) }

        /** Older versions only had cards with a text border. */
        private fun JSONObject.borderStyle(key: String) =
            BorderStyle.entries.find { it.name == optString(key) } ?: BorderStyle.TEXT

        private fun JSONObject.float(key: String) = getDouble(key).toFloat()
    }
}
