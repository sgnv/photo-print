package com.vick.photoprint.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vick.photoprint.data.FontStore
import com.vick.photoprint.data.Page
import com.vick.photoprint.data.PhotoApp
import com.vick.photoprint.data.PhotoApps
import com.vick.photoprint.data.PhotoStore
import com.vick.photoprint.data.ProjectStore
import com.vick.photoprint.export.Exporter
import com.vick.photoprint.lut.LutStore
import com.vick.photoprint.lut.applyLut
import com.vick.photoprint.model.Background
import com.vick.photoprint.model.Collage
import com.vick.photoprint.model.Crop
import com.vick.photoprint.model.DateStyle
import com.vick.photoprint.model.Paper
import com.vick.photoprint.model.PhotoItem
import com.vick.photoprint.render.SheetRenderer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CollageViewModel(app: Application) : AndroidViewModel(app) {
    private val photos = PhotoStore(app)
    private val luts = LutStore(app)
    private val fonts = FontStore(app)
    private val project = ProjectStore(app.filesDir)
    val photoApps = PhotoApps(app)
    val renderer = SheetRenderer(fonts.stampFace, fonts.inkFace, fonts::face)
    private val exporter = Exporter(app, photos, luts, renderer)

    /** The open page. Every change to it is saved by itself. */
    var page by mutableStateOf(project.start())
        private set
    val collage get() = page.collage

    /** The kept pages, last edited first. Filled by [refreshPages]. */
    var pages by mutableStateOf(emptyList<Page>())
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

    /** Border images by file name. */
    val backgrounds = mutableStateMapOf<String, Bitmap>()

    private val bases = LruCache<String, Bitmap>(Collage.MAX_PHOTOS)
    private val thumbs = LruCache<String, Bitmap>(300)
    private val previewJobs = mutableMapOf<String, Job>()
    private var saveJob: Job? = null
    private var listJob: Job? = null

    init {
        // Listed now, so that photos added while this runs are safe.
        val stored = photos.names()
        viewModelScope.launch(Dispatchers.IO) {
            val used = runCatching { project.usedFiles() }.getOrNull() ?: return@launch
            photos.delete(stored - used)
        }
        show(page)
    }

    fun refreshPages() {
        listJob?.cancel()
        listJob = viewModelScope.launch {
            try {
                saveJob?.cancelAndJoin()
                val current = page
                saveThumbnail()
                val (found, damaged) = withContext(Dispatchers.IO) { project.save(current); project.list() }
                pages = found
                if (damaged > 0) message = "$damaged page(s) could not be read."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = "The pages could not be read: ${e.message}"
            }
        }
    }

    /** Leaves the open page as it is and starts an empty one with the same layout and styles. */
    fun newPage() = work("Opening page") {
        leavePage()
        show(emptyPage())
    }

    fun openPage(id: String) = work("Opening page") {
        if (id == page.id) return@work
        val next = withContext(Dispatchers.IO) { project.read(id) }
        leavePage()
        show(next)
    }

    /** An empty [name] goes back to the date. */
    fun renamePage(id: String, name: String) = work("Renaming page") {
        val clean = name.trim()
        if (id == page.id) {
            finishSaving()
            page = page.copy(name = clean)
        }
        withContext(Dispatchers.IO) { project.save(if (id == page.id) page else project.read(id).copy(name = clean)) }
        refreshPages()
    }

    /** The photos themselves are cleaned up at the next start. */
    fun deletePage(id: String) = work("Deleting page") {
        if (id == page.id) {
            finishSaving()
            // First, so that nothing can save the deleted page again.
            show(emptyPage())
        }
        withContext(Dispatchers.IO) { project.delete(id) }
        refreshPages()
    }

    private fun emptyPage() = Page(collage = collage.copy(slots = List(Collage.MAX_PHOTOS) { null }))

    /** Waits for a save that has already started, so that it cannot finish after what comes next. */
    private suspend fun finishSaving() {
        saveJob?.cancelAndJoin()
        listJob?.cancelAndJoin()
    }

    private suspend fun leavePage() {
        finishSaving()
        saveThumbnail()
        val old = page
        withContext(Dispatchers.IO) { if (old.isEmpty) project.delete(old.id) else project.save(old) }
    }

    private fun show(new: Page) {
        previewJobs.values.forEach { it.cancel() }
        previewJobs.clear()
        previews.clear()
        backgrounds.clear()
        bases.evictAll()
        // Filters may have been deleted since this page was last open.
        val c = new.collage
        page = new.copy(
            collage = c.copy(slots = c.slots.map { if (it?.lutId != null && it.lutId !in lutIds) it.copy(lutId = null) else it }),
        )
        viewModelScope.launch(Dispatchers.IO) { runCatching { project.setOpen(new.id) } }
        collage.slots.filterNotNull().forEach { refreshPreview(it); loadBackground(it) }
    }

    /** Draws the open page for the list of pages, unless its photos are still being loaded. */
    private fun saveThumbnail() {
        val c = collage
        if (page.isEmpty || previewJobs.values.any { it.isActive }) return
        val t = c.template
        val ppi = 320 / maxOf(t.sheetWidth, t.sheetHeight)
        runCatching {
            val small = Bitmap.createBitmap((t.sheetWidth * ppi).toInt(), (t.sheetHeight * ppi).toInt(), Bitmap.Config.ARGB_8888)
            renderer.drawSheet(Canvas(small), c, ppi, true, { backgrounds[it.file] }) { previews[it.id] }
            @Suppress("DEPRECATION") // Its replacement needs Android 11.
            project.thumbnail(page.id).outputStream().use { small.compress(Bitmap.CompressFormat.WEBP, 85, it) }
        }
    }

    suspend fun pageThumbnail(id: String): Bitmap? = withContext(Dispatchers.IO) {
        runCatching { BitmapFactory.decodeFile(project.thumbnail(id).path) }.getOrNull()
    }

    fun fontFace(id: String) = fonts.face(id)

    fun choosePhotoApp(app: PhotoApp?) {
        photoApps.choose(app)
        photoApp = app
    }

    fun setPaper(paper: Paper) = change(collage.on(paper))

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
        if (new.background?.file != old.background?.file) loadBackground(new)
    }

    /** Puts a picture behind the photo in [slot], faded like the one it replaces. */
    fun setBackground(slot: Int, uri: Uri) = work("Opening picture") {
        val p = withContext(Dispatchers.IO) { photos.import(uri) }
        edit(slot) {
            it.copy(background = (it.background ?: Background(p.file, p.width, p.height)).copy(file = p.file, width = p.width, height = p.height))
        }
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

    /** Gives every photo in the current layout the border of [photo], with its image. */
    fun applyBorderToAll(photo: PhotoItem) {
        collage.visibleSlots.indices.forEach { i -> edit(i) { it.copy(borderStyle = photo.borderStyle, background = photo.background) } }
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
            borderStyle = old.borderStyle, background = old.background,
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
        runCatching { project.save(page) }
        saveThumbnail()
    }

    private fun PhotoItem.withNewStyles() = copy(dateStyle = collage.newDateStyle, borderStyle = collage.newBorderStyle)

    private fun put(slot: Int, photo: PhotoItem?) =
        change(collage.copy(slots = collage.slots.toMutableList().also { it[slot] = photo }))

    private fun change(new: Collage) {
        if (new == collage) return
        page = page.copy(collage = new, edited = System.currentTimeMillis())
        val changed = page
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(400)
            withContext(Dispatchers.IO) { runCatching { project.save(changed) } }
        }
    }

    private fun loadBackground(photo: PhotoItem) {
        val file = photo.background?.file ?: return
        if (file in backgrounds || previewJobs[file]?.isActive == true) return
        previewJobs[file] = viewModelScope.launch {
            try {
                backgrounds[file] = withContext(Dispatchers.IO) { photos.load(file, SMALL_PREVIEW_PX) }.also { it.setHasMipMap(true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = "A border image could not be shown: ${e.message}"
            }
        }
    }

    private fun refreshPreview(photo: PhotoItem) {
        previewJobs[photo.id]?.cancel()
        // Many large pictures at once would need too much memory.
        val longSide = if (collage.slots.count { it != null } > 6) SMALL_PREVIEW_PX else PREVIEW_PX
        previewJobs[photo.id] = viewModelScope.launch {
            try {
                val base = bases.get(photo.file) ?: withContext(Dispatchers.IO) { photos.load(photo.file, longSide) }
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
        const val SMALL_PREVIEW_PX = 1000
    }
}
