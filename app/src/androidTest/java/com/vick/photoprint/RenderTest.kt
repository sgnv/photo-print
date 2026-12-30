package com.vick.photoprint

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vick.photoprint.data.FontStore
import com.vick.photoprint.data.Page
import com.vick.photoprint.data.PhotoStore
import com.vick.photoprint.data.ProjectStore
import com.vick.photoprint.model.Background
import com.vick.photoprint.model.BorderStyle
import com.vick.photoprint.model.Collage
import com.vick.photoprint.model.Crop
import com.vick.photoprint.model.DateStyle
import com.vick.photoprint.model.Paper
import com.vick.photoprint.model.PhotoItem
import com.vick.photoprint.model.Template
import com.vick.photoprint.render.SheetRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class RenderTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val fonts = FontStore(context)
    private val renderer = SheetRenderer(fonts.stampFace, fonts.inkFace, fonts::face)
    private val photo = PhotoItem("t", "t", 400, 300, date = 20000, fileDate = 20000)

    @Test fun captionInkStaysInTheBottomBorder() {
        val texts = listOf("ที่นี่ ปู่ กี่ปี ฎุฏู น้ำแข็ง", "กั๊กกั้น", "Ágjpqy|", "x", "long ".repeat(23), "ผู้ใหญ่บ้าน".repeat(10))
        for (t in Template.entries) for (f in fonts.list()) for (s in texts) for (scale in listOf(0.5f, 1f, 1.5f)) {
            val a = t.captionArea
            val area = RectF(a.left * 300, a.top * 300, a.right * 300, a.bottom * 300)
            val l = renderer.layoutCaption(photo.copy(caption = s, fontId = f.id, textScale = scale), area)!!
            assertTrue("$t ${f.name} \"$s\" ink ${l.ink} area $area", area.contains(l.ink))
        }
    }

    private fun pixels(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }

    /** With a plain photo and no date, every caption pixel must be below the photo. */
    @Test fun captionNeverTouchesThePhoto() {
        val black = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        for (t in Template.entries) {
            val ppi = 200f
            fun draw(caption: String) = Bitmap.createBitmap((t.cardWidth * ppi).toInt(), (t.cardHeight * ppi).toInt(), Bitmap.Config.ARGB_8888)
                .also { renderer.drawCard(Canvas(it), t, photo.copy(dateStyle = DateStyle.OFF, caption = caption), ppi, false, black) }
            val with = pixels(draw("ผู้ใหญ่ที่นี่ Hello"))
            val without = pixels(draw(""))
            val width = (t.cardWidth * ppi).toInt()
            val changed = with.indices.filter { with[it] != without[it] }.map { it / width }
            assertTrue(changed.isNotEmpty())
            assertTrue(changed.min() > t.frame.bottom * ppi)
        }
    }

    /** The ink date must stay in its own area, off the photo and clear of the caption. */
    @Test fun inkDateStaysInItsArea() {
        for (t in Template.entries) {
            val ppi = 200f
            val width = (t.cardWidth * ppi).toInt()
            fun draw(style: DateStyle) = Bitmap.createBitmap(width, (t.cardHeight * ppi).toInt(), Bitmap.Config.ARGB_8888)
                .also { renderer.drawCard(Canvas(it), t, photo.copy(dateStyle = style), ppi, false, null) }
            val plain = pixels(draw(DateStyle.OFF))
            assertTrue(plain.all { it == Color.WHITE })
            val inked = pixels(draw(DateStyle.INK))
            val changed = inked.indices.filter { inked[it] != Color.WHITE }
            assertTrue(changed.isNotEmpty())
            val a = t.inkDateArea
            assertTrue(changed.all { a.contains((it % width + 0.5f) / ppi, (it / width + 0.5f) / ppi) })
        }
    }

    /** Every pixel outside the photo area is white, every one inside is photo: no caption, no ink date, no gaps. */
    @Test fun cardsWithoutATextBorderShowOnlyThePhoto() {
        val blue = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        val ppi = 200f
        for (t in Template.entries) for (border in listOf(BorderStyle.EVEN, BorderStyle.NONE)) {
            val width = (t.cardWidth * ppi).toInt()
            val out = Bitmap.createBitmap(width, (t.cardHeight * ppi).toInt(), Bitmap.Config.ARGB_8888)
            val p = photo.copy(caption = "Hello", dateStyle = DateStyle.INK, borderStyle = border)
            renderer.drawCard(Canvas(out), t, p, ppi, false, blue)
            val f = t.frame(border)
            pixels(out).forEachIndexed { i, c ->
                val inside = f.contains((i % width + 0.5f) / ppi, (i / width + 0.5f) / ppi)
                assertEquals("$t $border ${i % width},${i / width}", if (inside) Color.BLUE else Color.WHITE, c)
            }
        }
    }

    @Test fun olderSavedCollagesKeepTheirTextBorder() {
        val even = photo.copy(borderStyle = BorderStyle.EVEN)
        val json = ProjectStore.toJson(Collage(2, true, listOf(even, null, null, null), newBorderStyle = BorderStyle.NONE))
        json.remove("newBorderStyle")
        json.getJSONArray("slots").getJSONObject(0).remove("borderStyle")
        val c = ProjectStore.fromJson(json)
        assertEquals(BorderStyle.TEXT, c.slots[0]!!.borderStyle)
        assertEquals(BorderStyle.TEXT, c.newBorderStyle)
    }

    @Test fun olderSavedCollagesKeepTheirDates() {
        val json = ProjectStore.toJson(Collage(2, true, listOf(photo, photo, null, null)))
        json.remove("newDateStyle")
        val slots = json.getJSONArray("slots")
        for (i in 0..1) slots.getJSONObject(i).apply { remove("dateStyle"); put("showDate", i == 0) }
        val c = ProjectStore.fromJson(json)
        assertEquals(listOf(DateStyle.FILM, DateStyle.OFF), c.visibleSlots.map { it!!.dateStyle })
        assertEquals(DateStyle.FILM, c.newDateStyle)
    }

    @Test fun olderSavedCollagesKeepTheirOrientation() {
        for (portrait in listOf(true, false)) {
            val json = ProjectStore.toJson(Collage(2, portrait, listOf(photo, null, null, null)))
            json.getJSONArray("slots").getJSONObject(0).remove("portrait")
            assertEquals(portrait, ProjectStore.fromJson(json).slots[0]!!.portrait)
        }
    }

    /** A landscape card on a mixed sheet is turned anticlockwise: photo top to the left, white text border to the right. */
    @Test fun landscapeCardOnAMixedSheetIsSideways() {
        val b = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
        b.setPixels(IntArray(400 * 300) { if (it / 400 < 150) Color.RED else Color.GREEN }, 0, 400, 0, 0, 400, 300)
        val plain = photo.copy(dateStyle = DateStyle.OFF)
        val c = Collage(2, true, listOf(plain.copy(portrait = true), plain.copy(portrait = false), null, null))
        val out = Bitmap.createBitmap(600, 400, Bitmap.Config.ARGB_8888)
        renderer.drawSheet(Canvas(out), c, 100f, false) { b }
        assertEquals(Color.RED, out.getPixel(150, 60))
        assertEquals(Color.GREEN, out.getPixel(150, 300))
        assertEquals(Color.RED, out.getPixel(330, 200))
        assertEquals(Color.GREEN, out.getPixel(530, 200))
        assertEquals(Color.WHITE, out.getPixel(570, 200))
    }

    @Test fun rotationTurnsClockwiseAndFillsTheFrame() {
        // Left half red, right half green. A quarter turn clockwise puts red on top.
        val b = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
        b.setPixels(IntArray(400 * 300) { if (it % 400 < 200) Color.RED else Color.GREEN }, 0, 400, 0, 0, 400, 300)
        val t = Template.TWO_PORTRAIT
        val out = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888)
        renderer.drawCard(Canvas(out), t, photo.copy(quarterTurns = 1, dateStyle = DateStyle.OFF), 100f, false, b)
        assertEquals(Color.RED, out.getPixel(150, 60))
        assertEquals(Color.GREEN, out.getPixel(150, 300))
        assertEquals(Color.RED, out.getPixel(21, 21))
        assertEquals(Color.WHITE, out.getPixel(10, 200))
        assertEquals(Color.WHITE, out.getPixel(150, 380))
    }

    @Test fun importReadsCameraDateAndOrientation() {
        val f = File(context.cacheDir, "exif.jpg")
        Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
            .let { b -> f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
        ExifInterface(f).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2019:03:04 05:06:07")
            saveAttributes()
        }
        val store = PhotoStore(context)
        val p = store.import(Uri.fromFile(f))
        assertEquals(300 to 400, p.width to p.height)
        assertEquals(LocalDate.of(2019, 3, 4).toEpochDay(), p.date)
        store.load(p.file, 200).let { assertEquals(150 to 200, it.width to it.height) }
        store.load(p.file, 9999).let { assertEquals(300 to 400, it.width to it.height) }
        File(context.filesDir, "photos/${p.file}").delete()
        f.delete()
    }

    @Test fun collageSurvivesSaving() {
        val c = Collage(
            4, false,
            listOf(photo.copy(caption = "สวัสดี \"x\"", crop = Crop(2.5f, 0.3f, 0.7f), lutId = "Warm.cube", lutStrength = 0.4f, quarterTurns = 3, dateStyle = DateStyle.INK), null, photo.copy(portrait = true, borderStyle = BorderStyle.EVEN, background = Background("b", 30, 40, true, 0.25f)), null) + List(8) { null },
            DateStyle.OFF, BorderStyle.NONE,
        )
        for (paper in Paper.entries) for (n in Template.counts(paper)) c.copy(count = n, paper = paper)
            .let { assertEquals(it, ProjectStore.fromJson(ProjectStore.toJson(it))) }
    }

    private fun plain(color: Int) = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    @Test fun borderImageFillsOnlyTheBorderAndIsDimmed() {
        val ppi = 100f
        for (t in Template.entries) for (border in BorderStyle.entries) for (dark in listOf(false, true)) {
            val width = (t.cardWidth * ppi).toInt()
            val out = Bitmap.createBitmap(width, (t.cardHeight * ppi).toInt(), Bitmap.Config.ARGB_8888)
            val p = photo.copy(dateStyle = DateStyle.OFF, borderStyle = border, background = Background("b", 400, 300, dark, 0.5f))
            renderer.drawCard(Canvas(out), t, p, ppi, false, plain(Color.BLUE), background = plain(Color.GREEN))
            val f = t.frame(border)
            pixels(out).forEachIndexed { i, c ->
                if (f.contains((i % width + 0.5f) / ppi, (i / width + 0.5f) / ppi)) assertEquals(Color.BLUE, c)
                else {
                    assertEquals(if (dark) 0f else 128f, Color.red(c).toFloat(), 2f)
                    assertEquals(if (dark) 127f else 255f, Color.green(c).toFloat(), 2f)
                }
            }
        }
    }

    @Test fun textIsWhiteOnADarkBorderImageOnly() {
        val t = Template.ONE_PORTRAIT
        fun shades(background: Background?, border: BorderStyle = BorderStyle.TEXT) =
            Bitmap.createBitmap(800, 1200, Bitmap.Config.ARGB_8888).let {
                val p = photo.copy(caption = "Hello", dateStyle = DateStyle.INK, background = background, borderStyle = border)
                renderer.drawCard(Canvas(it), t, p, 200f, false, plain(Color.BLUE), background = plain(Color.GRAY))
                pixels(it).filter { c -> c != Color.BLUE }.map(Color::red)
            }
        shades(Background("b", 400, 300, true, 1f)).let { assertEquals(0, it.min()); assertEquals(255, it.max()) }
        shades(Background("b", 400, 300, false, 1f)).let { assertEquals(255, it.max()); assertTrue(it.min() < 50) }
        assertTrue(shades(null).min() < 50)
        assertTrue(shades(Background("b", 400, 300, true, 1f), BorderStyle.NONE).isEmpty())
    }

    private fun <T> inTemporaryFolder(block: (File) -> T): T {
        val root = File(context.cacheDir, "pages-test").apply { deleteRecursively(); mkdirs() }
        return try { block(root) } finally { root.deleteRecursively() }
    }

    private fun sheet(vararg photos: PhotoItem) = Collage(slots = List(Collage.MAX_PHOTOS) { photos.getOrNull(it) })

    @Test fun pagesAreKeptListedAndDeleted() = inTemporaryFolder { root ->
        val store = ProjectStore(root)
        assertTrue(store.start().isEmpty)
        val a = Page(name = "Trip", created = 1, edited = 5, collage = sheet(photo.copy(file = "a", background = Background("bg", 1, 1))))
        val b = Page(created = 2, edited = 9, collage = sheet(photo.copy(file = "b")))
        val empty = Page(created = 3, edited = 99)
        listOf(a, b, empty).forEach(store::save)
        assertEquals(listOf(b, a) to 0, store.list())
        store.setOpen(a.id)
        assertEquals(a, ProjectStore(root).start())
        assertEquals(setOf("a", "bg", "b"), store.usedFiles())
        store.delete(a.id)
        assertEquals(listOf(b), store.list().first)
        assertEquals(setOf("b"), store.usedFiles())
        assertTrue(ProjectStore(root).start().isEmpty)
    }

    @Test fun aDamagedPageIsLeftAloneAndKeepsAllPhotos() = inTemporaryFolder { root ->
        val store = ProjectStore(root)
        store.save(Page(collage = sheet(photo)))
        val damaged = File(root, "pages/x.json").apply { writeText("{ not a page") }
        store.setOpen("x")
        assertEquals(1 to 1, store.list().let { it.first.size to it.second })
        assertEquals(null, store.usedFiles())
        assertTrue(store.start().isEmpty)
        assertEquals("{ not a page", damaged.readText())
    }

    @Test fun theOnlyPageOfOlderVersionsIsMoved() = inTemporaryFolder { root ->
        val old = File(root, "collage.json")
        val json = ProjectStore.toJson(sheet(photo.copy(caption = "Hi")))
        json.remove("paper")
        json.getJSONArray("slots").let { a ->
            a.getJSONObject(0).remove("background")
            while (a.length() > 4) a.remove(4)
        }
        old.writeText(json.toString())
        val page = ProjectStore(root).start()
        assertEquals(sheet(photo.copy(caption = "Hi")), page.collage)
        assertTrue(!old.exists())
        assertEquals(page, ProjectStore(root).start())

        old.writeText("damaged")
        assertEquals(page, ProjectStore(root).start())
        assertTrue(old.exists())
        assertEquals(null, ProjectStore(root).usedFiles())
    }
}
