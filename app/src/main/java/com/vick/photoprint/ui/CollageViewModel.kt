package com.vick.photoprint.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vick.photoprint.data.FontStore
import com.vick.photoprint.data.PhotoApp
import com.vick.photoprint.data.PhotoApps
import com.vick.photoprint.data.PhotoStore
import com.vick.photoprint.data.ProjectStore
import com.vick.photoprint.export.Exporter
import com.vick.photoprint.lut.LutStore
import com.vick.photoprint.lut.applyLut
import com.vick.photoprint.model.BorderStyle
import com.vick.photoprint.model.Collage
import com.vick.photoprint.model.Crop
import com.vick.photoprint.model.DateStyle
import com.vick.photoprint.model.PhotoItem
import com.vick.photoprint.render.SheetRenderer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CollageViewModel(app: Application) : AndroidViewModel(app) {
    private val photos = PhotoStore(app)
    private val luts = LutStore(app)
    private val fonts = FontStore(app)
    private val project = ProjectStore(app)
    val photoApps = PhotoApps(app)
    val renderer = SheetRenderer(fonts.stampFace, fonts.inkFace, fonts::face)
    private val exporter = Exporter(app, photos, luts, renderer)

    var collage by mutableStateOf(project.load())
        private set
    var lutIds by mutableStateOf(luts.list())
        private set
    var fontChoices by mutableStateOf(fonts.list())
        private set

    /** The app photos are picked from, or null to ask. */
    var photoApp by mutableStateOf(photoApps.chosen())
        private set

    /** What the app is busy doing, or null. */
    var busy by mutableStateOf<String?>(null)
        private set
    var message by mutableStateOf<String?>(null)
    var exported by mutableStateOf<Uri?>(null)

    /** Filtered preview pictures by photo id. */
    val previews = mutableStateMapOf<String, Bitmap>()

    private val bases = LruCache<String, Bitmap>(Collage.MAX_PHOTOS)
    private val thumbs = LruCache<String, Bitmap>(300)
    private val previewJobs = mutableMapOf<String, Job>()
    private var saveJob: Job? = null

    init {
        val used = collage.slots.mapNotNull { it?.file }.toSet()
        viewModelScope.launch(Dispatchers.IO) { photos.deleteAllExcept(used) }
        collage.slots.filterNotNull().forEach(::refreshPreview)
    }

    fun fontFace(id: String) = fonts.face(id)

    fun choosePhotoApp(app: PhotoApp?) {
        photoApps.choose(app)
        photoApp = app
    }

    fun setCount(count: Int) = change(collage.copy(count = count))

    /** Gives every photo in the current layout the same card shape. */
    fun setAllPortrait(portrait: Boolean) = change(
        collage.copy(
            portrait = portrait,
            slots = collage.slots.mapIndexed { i, p -> if (i < collage.count) p?.copy(portrait = portrait) else p },
        ),
    )

    fun edit(slot: Int, block: (PhotoItem) -> PhotoItem) {
        val old = collage.slots[slot] ?: return
        val new = block(old)
        if (new == old) return
        put(slot, new)
        if (new.dateStyle != old.dateStyle) change(collage.copy(newDateStyle = new.dateStyle))
        if (new.borderStyle != old.borderStyle) change(collage.copy(newBorderStyle = new.borderStyle))
        if (new.lutId != old.lutId || new.lutStrength != old.lutStrength) refreshPreview(new)
    }

    /** Gives every photo in the current layout the filter and strength of [photo]. */
    fun applyFilterToAll(photo: PhotoItem) {
        collage.visibleSlots.indices.forEach { i ->
            edit(i) { it.copy(lutId = photo.lutId, lutStrength = photo.lutStrength) }
        }
        message = if (photo.lutId == null) "Filter removed from all photos." else "Filter applied to all photos."
    }

    /** Gives every photo in the current layout the date style of [photo]. Each keeps its own date. */
    fun applyDateStyleToAll(photo: PhotoItem) {
        collage.visibleSlots.indices.forEach { i -> edit(i) { it.copy(dateStyle = photo.dateStyle) } }
        message = if (photo.dateStyle == DateStyle.OFF) "Date turned off on all photos." else "Date style applied to all photos."
    }

    /** Gives every photo in the current layout the border of [photo]. */
    fun applyBorderToAll(photo: PhotoItem) {
        collage.visibleSlots.indices.forEach { i -> edit(i) { it.copy(borderStyle = photo.borderStyle) } }
        message = "Border applied to all photos."
    }

    fun remove(slot: Int) {
        val old = collage.slots[slot] ?: return
        put(slot, null)
        previewJobs.remove(old.id)?.cancel()
        previews.remove(old.id)
        bases.remove(old.file)
        // The file itself is cleaned up at the next start.
    }

    /** Empties the sheet, including photos hidden by a layout with fewer cards. */
    fun clearAll() = collage.slots.indices.forEach(::remove)

    /** Puts one photo in [slot], keeping the caption and style if it replaces another. */
    fun setPhoto(slot: Int, uri: Uri) = work("Opening photo") {
        val new = withContext(Dispatchers.IO) { photos.import(uri) }
        val old = collage.slots[slot]
        remove(slot)
        val styled = if (old == null) new.withNewStyles() else new.copy(
            lutId = old.lutId, lutStrength = old.lutStrength, dateStyle = old.dateStyle,
            caption = old.caption, fontId = old.fontId, textScale = old.textScale, crop = Crop(),
            borderStyle = old.borderStyle,
        )
        put(slot, styled)
        refreshPreview(styled)
    }

    /** Fills the empty slots of the current template in order. */
    fun addPhotos(uris: List<Uri>) = work("Opening photos") {
        val empty = collage.visibleSlots.indices.filter { collage.slots[it] == null }
        var failed = 0
        val pending = uris.iterator()
        for (slot in empty) {
            var added: PhotoItem? = null
            while (added == null && pending.hasNext()) {
                val uri = pending.next()
                added = withContext(Dispatchers.IO) { runCatching { photos.import(uri) }.getOrNull() }
                if (added == null) failed++
            }
            added ?: break
            val styled = added.withNewStyles()
            put(slot, styled)
            refreshPreview(styled)
        }
        val unused = pending.asSequence().count()
        message = listOfNotNull(
            if (failed > 0) "$failed photo(s) could not be opened." else null,
            if (unused > 0) "No room for $unused more photo(s) in this layout." else null,
        ).joinToString(" ").ifEmpty { null }
    }

    fun importLuts(uri: Uri) = work("Importing filters") {
        try {
            message = withContext(Dispatchers.IO) { luts.import(uri) }.summary()
        } finally {
            lutIds = luts.list()
        }
    }

    fun deleteLut(id: String) {
        luts.delete(id)
        lutIds = luts.list()
        collage.slots.forEachIndexed { i, p -> if (p?.lutId == id) edit(i) { it.copy(lutId = null) } }
        thumbs.snapshot().keys.filter { it.endsWith("|$id") }.forEach { thumbs.remove(it) }
    }

    fun importFont(slot: Int, uri: Uri) = work("Importing font") {
        val font = withContext(Dispatchers.IO) { fonts.import(uri) }
        fontChoices = fonts.list()
        edit(slot) { it.copy(fontId = font.id) }
    }

    /** Small picture of [photo] with a filter, for the filter strip. Null if the filter is unreadable. */
    suspend fun thumbnail(photo: PhotoItem, lutId: String?): Bitmap? {
        val key = "${photo.file}|${lutId.orEmpty()}"
        thumbs.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            try {
                val small = photos.load(photo.file, 200)
                val lut = lutId?.let { luts.load(it) ?: return@withContext null }
                (if (lut == null) small else applyLut(small, lut, 1f)).also { thumbs.put(key, it) }
            } catch (e: java.io.IOException) {
                null
            }
        }
    }

    fun export() = work("Saving picture") { exported = exporter.export(collage) }

    fun saveNow() {
        saveJob?.cancel()
        runCatching { project.save(collage) }
    }

    private fun PhotoItem.withNewStyles() = copy(dateStyle = collage.newDateStyle, borderStyle = collage.newBorderStyle)

    private fun put(slot: Int, photo: PhotoItem?) =
        change(collage.copy(slots = collage.slots.toMutableList().also { it[slot] = photo }))

    private fun change(new: Collage) {
        collage = new
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(400)
            withContext(Dispatchers.IO) { runCatching { project.save(new) } }
        }
    }

    private fun refreshPreview(photo: PhotoItem) {
        previewJobs[photo.id]?.cancel()
        previewJobs[photo.id] = viewModelScope.launch {
            try {
                val base = bases.get(photo.file) ?: withContext(Dispatchers.IO) { photos.load(photo.file, PREVIEW_PX) }
                    .also { it.setHasMipMap(true); bases.put(photo.file, it) }
                // Show the plain photo at once; the filtered one replaces it when ready.
                if (photo.id !in previews) previews[photo.id] = base
                val lut = photo.lutId?.let { id -> withContext(Dispatchers.IO) { luts.load(id) } }
                previews[photo.id] = if (lut == null) base
                else applyLut(base, lut, photo.lutStrength).also { it.setHasMipMap(true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = "A photo could not be shown: ${e.message}"
            }
        }
    }

    private fun work(label: String, block: suspend () -> Unit) {
        if (busy != null) return
        busy = label
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: OutOfMemoryError) {
                message = "Not enough memory. Close other apps and try again."
            } catch (e: Exception) {
                message = "$label failed: ${e.message ?: "unknown problem"}"
            } finally {
                busy = null
            }
        }
    }

    private companion object {
        const val PREVIEW_PX = 1600
    }
}
