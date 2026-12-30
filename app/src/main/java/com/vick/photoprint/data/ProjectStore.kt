package com.vick.photoprint.data

import android.util.AtomicFile
import com.vick.photoprint.model.Background
import com.vick.photoprint.model.BorderStyle
import com.vick.photoprint.model.Collage
import com.vick.photoprint.model.Crop
import com.vick.photoprint.model.DateStyle
import com.vick.photoprint.model.Paper
import com.vick.photoprint.model.PhotoItem
import com.vick.photoprint.model.Template
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID

/**
 * A sheet that is kept, to be opened again later.
 *
 * @param name given by the user, or empty: then it is known by the day it was made.
 * @param created milliseconds since 1970, like [edited].
 */
data class Page(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val created: Long = System.currentTimeMillis(),
    val edited: Long = created,
    val collage: Collage = Collage(),
) {
    val title get() = name.ifEmpty { titleOf(created) }
    val isEmpty get() = collage.slots.all { it == null }

    companion object {
        fun titleOf(millis: Long): String = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))
    }
}

/** Keeps every page in its own file in [root], and remembers which one is open. */
class ProjectStore(private val root: File) {
    private val dir = File(root, "pages").apply { mkdirs() }
    private val openFile = AtomicFile(File(root, "open-page"))

    /** Where versions up to 1.1.1 kept their only page. */
    private val oldFile = File(root, "collage.json")

    /** The page that was open last. A new one if there is none, or if it cannot be read. */
    @Synchronized
    fun start(): Page {
        moveOldPage()
        return runCatching { read(String(openFile.readFully())) }.getOrNull() ?: Page()
    }

    @Synchronized
    fun setOpen(id: String) = openFile.write(id.toByteArray())

    @Synchronized
    fun save(page: Page) = file(page.id).write(toJson(page).toString().toByteArray())

    /** @throws Exception if the page is missing or damaged */
    @Synchronized
    fun read(id: String): Page = pageFromJson(id, JSONObject(String(file(id).readFully())))

    @Synchronized
    fun delete(id: String) {
        file(id).delete()
        thumbnail(id).delete()
    }

    /** All pages that can be read and are not empty, last edited first, and how many cannot be read. */
    @Synchronized
    fun list(): Pair<List<Page>, Int> {
        val pages = ids().map { runCatching { read(it) }.getOrNull() }
        return pages.filterNotNull().filterNot { it.isEmpty }.sortedByDescending { it.edited } to pages.count { it == null }
    }

    /** The picture files of all pages, or null if that is not known because a page cannot be read. */
    @Synchronized
    fun usedFiles(): Set<String>? {
        if (oldFile.exists()) return null
        return ids().flatMap { id -> (runCatching { read(id) }.getOrNull() ?: return null).collage.files }.toSet()
    }

    /** A small picture of the page. May be missing. */
    fun thumbnail(id: String) = File(dir, "$id.webp")

    private fun file(id: String) = AtomicFile(File(dir, "$id.json"))

    /** Includes pages of which only [AtomicFile]'s backup is left after a crash. */
    private fun ids() = dir.list().orEmpty().filter { it.endsWith(".json") || it.endsWith(".json.bak") }
        .map { it.removeSuffix(".bak").removeSuffix(".json") }.distinct()

    private fun moveOldPage() {
        if (!oldFile.exists()) return
        runCatching {
            val time = oldFile.lastModified()
            val page = Page(created = time, collage = fromJson(JSONObject(String(AtomicFile(oldFile).readFully()))))
            save(page)
            check(read(page.id) == page)
            setOpen(page.id)
            AtomicFile(oldFile).delete()
        }
    }

    private fun AtomicFile.write(bytes: ByteArray) {
        val out = startWrite()
        try {
            out.write(bytes)
            finishWrite(out)
        } catch (e: Exception) {
            failWrite(out)
            throw e
        }
    }

    companion object {
        fun toJson(p: Page): JSONObject =
            toJson(p.collage).put("name", p.name).put("created", p.created).put("edited", p.edited)

        fun pageFromJson(id: String, o: JSONObject) =
            Page(id, o.getString("name"), o.getLong("created"), o.getLong("edited"), fromJson(o))

        fun toJson(c: Collage) = JSONObject()
            .put("paper", c.paper.name)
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
            .put("background", p.background?.let(::background) ?: JSONObject.NULL)

        private fun background(b: Background) = JSONObject()
            .put("file", b.file).put("width", b.width).put("height", b.height).put("dark", b.dark).put("dim", b.dim.toDouble())

        fun fromJson(o: JSONObject): Collage {
            val a = o.getJSONArray("slots")
            val portrait = o.getBoolean("portrait")
            // Older versions only had 4x6 paper.
            val paper = Paper.entries.find { it.name == o.optString("paper") } ?: Paper.PHOTO_4X6
            return Collage(
                count = o.getInt("count").takeIf { it in Template.counts(paper) } ?: 2,
                portrait = portrait,
                slots = List(Collage.MAX_PHOTOS) { a.optJSONObject(it)?.let { p -> photo(p, portrait) } },
                newDateStyle = o.dateStyle("newDateStyle") ?: DateStyle.FILM,
                newBorderStyle = o.borderStyle("newBorderStyle"),
                paper = paper,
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
            background = o.optJSONObject("background")?.let {
                Background(it.getString("file"), it.getInt("width"), it.getInt("height"), it.getBoolean("dark"), it.float("dim"))
            },
        )

        private fun JSONObject.dateStyle(key: String) = DateStyle.entries.find { it.name == optString(key) }

        /** Older versions only had cards with a text border. */
        private fun JSONObject.borderStyle(key: String) =
            BorderStyle.entries.find { it.name == optString(key) } ?: BorderStyle.TEXT

        private fun JSONObject.float(key: String) = getDouble(key).toFloat()
    }
}
