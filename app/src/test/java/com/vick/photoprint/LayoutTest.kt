package com.vick.photoprint

import com.vick.photoprint.data.PhotoDate
import com.vick.photoprint.export.JpegDpi
import com.vick.photoprint.model.Background
import com.vick.photoprint.model.BorderStyle
import com.vick.photoprint.model.CardPart
import com.vick.photoprint.model.Collage
import com.vick.photoprint.model.Crop
import com.vick.photoprint.model.DateStyle
import com.vick.photoprint.model.Paper
import com.vick.photoprint.model.PhotoItem
import com.vick.photoprint.model.Template
import com.vick.photoprint.render.CropMath
import com.vick.photoprint.render.FilmDate
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.random.Random

class LayoutTest {
    private val e = 0.001f

    @Test fun cardsFillTheSheetAndFramesMatchThePlan() {
        assertEquals(listOf(1, 2, 4), Template.counts(Paper.PHOTO_4X6))
        assertEquals(listOf(2, 6, 12), Template.counts(Paper.A4))
        val frames = mapOf(
            Template.ONE_PORTRAIT to (3.6f to 5.1f), Template.ONE_LANDSCAPE to (5.6f to 3.2f),
            Template.TWO_PORTRAIT to (2.6f to 3.1f), Template.TWO_LANDSCAPE to (3.6f to 2.2f),
            Template.FOUR_PORTRAIT to (1.74f to 2.37f), Template.FOUR_LANDSCAPE to (2.74f to 1.47f),
        )
        for (t in Template.entries.filter { it.paper == Paper.PHOTO_4X6 }) {
            val cards = List(t.count, t::card)
            assertEquals(24f, cards.map { it.width * it.height }.sum(), e)
            assertEquals(t.sheetWidth, cards.maxOf { it.right }, e)
            assertEquals(t.sheetHeight, cards.maxOf { it.bottom }, e)
            cards.forEachIndexed { i, c -> assertEquals(i, t.cardAt(c.left + c.width / 2, c.top + c.height / 2)) }
            assertEquals(frames.getValue(t).first, t.frame.width, e)
            assertEquals(frames.getValue(t).second, t.frame.height, e)
            assertTrue(t.bottomBorder > t.border)
        }
    }

    @Test fun a4HoldsMoreCardsOfTheSameSize() {
        for (portrait in listOf(true, false)) Template.counts(Paper.PHOTO_4X6).zip(Template.counts(Paper.A4)).forEach { (few, many) ->
            val small = Template.of(Paper.PHOTO_4X6, few, portrait)
            val a4 = Template.of(Paper.A4, many, portrait)
            assertEquals(listOf(210f, 297f), listOf(a4.sheetWidth * 25.4f, a4.sheetHeight * 25.4f).sorted())
            assertEquals(small.cardWidth to small.cardHeight, a4.cardWidth to a4.cardHeight)
            for (b in BorderStyle.entries) assertEquals(small.frame(b), a4.frame(b))
            val cards = List(many, a4::card)
            assertEquals(cards.minOf { it.left }, a4.sheetWidth - cards.maxOf { it.right }, e)
            assertEquals(cards.minOf { it.top }, a4.sheetHeight - cards.maxOf { it.bottom }, e)
            assertTrue(cards.minOf { it.left } > 0.13f && cards.minOf { it.top } > 0.13f)
            cards.forEachIndexed { i, c -> assertEquals(i, a4.cardAt(c.left + c.width / 2, c.top + c.height / 2)) }
            assertEquals(null, a4.cardAt(0.05f, 0.05f))
        }
    }

    @Test fun changingPaperKeepsTheCardSizeAndAllPhotos() {
        val all = Collage(12, true, List(Collage.MAX_PHOTOS) { photo(it % 2 == 0) }, paper = Paper.A4)
        val small = all.on(Paper.PHOTO_4X6)
        assertEquals(4, small.count)
        assertEquals(all.slots, small.slots)
        assertEquals(all, small.on(Paper.A4))
        assertEquals(listOf(2, 6, 12), listOf(1, 2, 4).map { Collage(it).on(Paper.A4).count })
        assertEquals(Collage(6, paper = Paper.A4), Collage(6, paper = Paper.A4).on(Paper.A4))
    }

    @Test fun aPageNeedsItsPhotosAndBorderImages() {
        val c = sheet(1, photo(true), photo(true).copy(file = "hidden", background = Background("image", 1, 1), borderStyle = BorderStyle.NONE))
        assertEquals(setOf("p", "hidden", "image"), c.files)
    }

    @Test fun captionAreaIsBelowThePhotoAndInsideTheCard() {
        for (t in Template.entries) {
            assertTrue(t.captionArea.top > t.frame.bottom)
            assertTrue(t.captionArea.bottom < t.cardHeight)
        }
    }

    @Test fun cutsRunBetweenCardsAndMissPhotosAndCaptions() {
        for (t in Template.entries) {
            val cards = List(t.count, t::card)
            fun check(edges: List<Float>, sheet: Float, cuts: List<Float>) {
                val inside = edges.filter { it > e && it < sheet - e }
                assertTrue(inside.all { x -> cuts.any { abs(it - x) < e } })
                assertTrue(cuts.all { x -> inside.any { abs(it - x) < e } })
                assertTrue(cuts.zipWithNext().all { (a, b) -> b - a > 1f })
            }
            check(cards.flatMap { listOf(it.left, it.right) }, t.sheetWidth, t.verticalCuts)
            check(cards.flatMap { listOf(it.top, it.bottom) }, t.sheetHeight, t.horizontalCuts)
            for (c in cards) for (b in listOf(t.frame, t.captionArea)) {
                assertTrue(t.verticalCuts.none { it > c.left + b.left - 0.05f && it < c.left + b.right + 0.05f })
                assertTrue(t.horizontalCuts.none { it > c.top + b.top - 0.05f && it < c.top + b.bottom + 0.05f })
            }
        }
    }

    private fun photo(portrait: Boolean, style: DateStyle = DateStyle.FILM) =
        PhotoItem("p", "p", 400, 300, date = 0, fileDate = 0, dateStyle = style, portrait = portrait)

    private fun sheet(count: Int, vararg photos: PhotoItem?, portrait: Boolean = true) =
        Collage(count, portrait, List(Collage.MAX_PHOTOS) { photos.getOrNull(it) })

    @Test fun newPhotosMatchTheirOwnShape() {
        fun p(w: Int, h: Int) = PhotoItem("p", "p", w, h, date = 0, fileDate = 0).portrait
        assertEquals(listOf(false, true, true), listOf(p(400, 300), p(300, 400), p(300, 300)))
    }

    @Test fun photosDecideTheSheetShape() {
        val tall = photo(true)
        val wide = photo(false)
        assertEquals(Template.TWO_PORTRAIT, sheet(2, tall, tall, portrait = false).template)
        assertEquals(Template.TWO_LANDSCAPE, sheet(2, wide, wide).template)
        assertEquals(Template.TWO_LANDSCAPE, sheet(2, wide, null).template)
        assertEquals(Template.TWO_LANDSCAPE, sheet(2, portrait = false).template)
        // The third photo is hidden, so it has no say.
        assertEquals(Template.TWO_LANDSCAPE, sheet(2, wide, wide, tall).template)
        val mixed = sheet(2, tall, wide)
        assertEquals(null, mixed.commonPortrait)
        assertEquals(Template.TWO_PORTRAIT, mixed.template)
        assertEquals(Template.TWO_LANDSCAPE, mixed.cardTemplate(wide))
        assertEquals(listOf(false, true), mixed.visibleSlots.map(mixed::isSideways))
    }

    @Test fun landscapeCardsTurnedSidewaysFitPortraitCells() {
        for (paper in Paper.entries) for (n in Template.counts(paper)) {
            val p = Template.of(paper, n, true)
            val l = Template.of(paper, n, false)
            assertEquals(p.cardWidth, l.cardHeight, e)
            assertEquals(p.cardHeight, l.cardWidth, e)
        }
    }

    @Test fun tappingACardFindsItsPart() {
        for (t in Template.entries) for (style in DateStyle.entries) {
            val f = t.frame
            fun at(x: Float, y: Float) = t.partAt(x, y, style, BorderStyle.TEXT)
            assertEquals(CardPart.PHOTO, at(f.left + f.width / 2, f.top + f.height / 2))
            assertEquals(CardPart.TEXT, at(f.left + 0.1f, t.captionArea.top))
            val ink = t.inkDateArea
            assertEquals(if (style == DateStyle.INK) CardPart.DATE else CardPart.TEXT, at(ink.left + ink.width / 2, ink.top + ink.height / 2))
            val s = t.filmDateSize
            assertEquals(if (style == DateStyle.FILM) CardPart.DATE else CardPart.PHOTO, at(f.right - 3 * s, f.bottom - 1.5f * s))
        }
    }

    @Test fun tappingTheSheetFindsUprightAndSidewaysCards() {
        // 6x4 sheet, cells 3x4. The second card is sideways: its text runs up the right edge, its date is top right.
        val c = sheet(2, photo(true), photo(false))
        assertEquals(Collage.Hit(0, CardPart.TEXT), c.hit(1.5f, 3.7f))
        assertEquals(Collage.Hit(0, CardPart.DATE), c.hit(2.5f, 3.1f))
        assertEquals(Collage.Hit(0, CardPart.PHOTO), c.hit(1.5f, 1.5f))
        assertEquals(Collage.Hit(1, CardPart.TEXT), c.hit(5.7f, 2f))
        assertEquals(Collage.Hit(1, CardPart.DATE), c.hit(5.2f, 0.5f))
        assertEquals(Collage.Hit(1, CardPart.PHOTO), c.hit(4.5f, 3.7f))
        assertEquals(Collage.Hit(1, CardPart.DATE), sheet(2, photo(true), photo(false, DateStyle.INK)).hit(5.7f, 0.5f))
        assertEquals(Collage.Hit(1, CardPart.PHOTO), sheet(2, photo(true)).hit(4.5f, 3.7f))
        assertEquals(null, c.hit(6.5f, 1f))
    }

    @Test fun borderStylesSetThePhotoArea() {
        for (t in Template.entries) {
            assertEquals(t.frame, t.frame(BorderStyle.TEXT))
            val even = t.frame(BorderStyle.EVEN)
            for (gap in listOf(even.left, even.top, t.cardWidth - even.right, t.cardHeight - even.bottom)) assertEquals(t.border, gap, e)
            val none = t.frame(BorderStyle.NONE)
            assertEquals(listOf(0f, 0f, t.cardWidth, t.cardHeight), listOf(none.left, none.top, none.right, none.bottom))
        }
    }

    @Test fun cardsWithoutATextBorderHaveNoTextToTap() {
        for (t in Template.entries) for (border in listOf(BorderStyle.EVEN, BorderStyle.NONE)) for (style in DateStyle.entries) {
            fun at(x: Float, y: Float) = t.partAt(x, y, style, border)
            assertEquals(CardPart.PHOTO, at(t.cardWidth * 0.1f, t.cardHeight - 0.05f))
            val f = t.filmDateFrame(border)
            val s = t.filmDateSize
            assertTrue(f.right < t.cardWidth && f.bottom < t.cardHeight)
            assertEquals(if (style == DateStyle.FILM) CardPart.DATE else CardPart.PHOTO, at(f.right - 3 * s, f.bottom - 1.5f * s))
        }
        // The sideways second card's right edge is its bottom.
        val c = sheet(2, photo(true), photo(false).copy(borderStyle = BorderStyle.NONE))
        assertEquals(Collage.Hit(1, CardPart.PHOTO), c.hit(5.7f, 3f))
        assertEquals(Collage.Hit(1, CardPart.DATE), c.hit(5.6f, 0.6f))
    }

    @Test fun cropNeverLeavesThePhoto() {
        val r = Random(1)
        repeat(20_000) {
            val w = r.nextInt(50, 9000).toFloat()
            val h = r.nextInt(50, 9000).toFloat()
            val aspect = Template.entries.random(r).frame(BorderStyle.entries.random(r)).aspect
            var c = Crop(r.nextFloat() * 9, r.nextFloat() * 3 - 1, r.nextFloat() * 3 - 1)
            c = CropMath.transform(
                c, w, h, aspect, r.nextFloat() * 4 - 2, r.nextFloat() * 4 - 2, r.nextFloat() * 3, r.nextFloat(), r.nextFloat(),
            )
            val s = CropMath.source(w, h, aspect, c)
            assertTrue(s.left >= 0 && s.top >= 0 && s.right <= w * 1.0001f && s.bottom <= h * 1.0001f)
            assertEquals(aspect, s.aspect, aspect * 0.001f)
        }
    }

    @Test fun pinchKeepsThePointUnderTheFingers() {
        val before = Crop(2f, 0.5f, 0.5f)
        val a = CropMath.source(4000f, 3000f, 1f, before)
        val b = CropMath.source(4000f, 3000f, 1f, CropMath.transform(before, 4000f, 3000f, 1f, 0f, 0f, 1.5f, 0.3f, 0.6f))
        assertEquals(a.left + 0.3f * a.width, b.left + 0.3f * b.width, 0.5f)
        assertEquals(a.top + 0.6f * a.height, b.top + 0.6f * b.height, 0.5f)
        // Dragging right reveals what was to the left.
        assertTrue(CropMath.transform(before, 4000f, 3000f, 1f, 0.1f, 0f, 1f).cx < 0.5f)
    }

    @Test fun filmDate() {
        assertEquals("'26 12 23", FilmDate.text(LocalDate.of(2026, 12, 23).toEpochDay()))
        assertEquals("'05 01 09", FilmDate.text(LocalDate.of(2005, 1, 9).toEpochDay()))
    }

    @Test fun inkDate() {
        assertEquals("15 OCT 2025", FilmDate.inkText(LocalDate.of(2025, 10, 15).toEpochDay()))
        assertEquals("05 SEP 2005", FilmDate.inkText(LocalDate.of(2005, 9, 5).toEpochDay()))
    }

    @Test fun inkDateIsBelowThePhotoAndClearOfTheCaption() {
        for (t in Template.entries) {
            val d = t.inkDateArea
            assertEquals(t.frame.right, d.right, e)
            assertTrue(d.top > t.frame.bottom && d.bottom < t.cardHeight)
            assertTrue(t.captionAreaBesideDate.right < d.left)
            assertTrue(t.captionAreaBesideDate.width > t.frame.width * 0.4f)
        }
    }

    @Test fun datesAreRealLifeSizeAndSmallerOnSmallCards() {
        for (t in Template.entries) {
            val filmMm = t.filmDateSize * 25.4f
            val inkWidthMm = t.inkDateSize * 25.4f * 5.78f // "15 OCT 2025" is 5.78 em wide in the ink font
            if (t.cardWidth * t.cardHeight > 6.1f) {
                assertEquals(3f, filmMm, 0.05f)
                assertEquals(20f, inkWidthMm, 0.1f)
            } else {
                assertTrue(filmMm in 2.4f..3f)
                assertTrue(inkWidthMm in 14f..20f)
            }
        }
    }

    @Test fun dateFallsBackFromCameraToFileToToday() {
        val zone = ZoneId.of("Asia/Bangkok")
        val today = LocalDate.of(2026, 12, 23)
        val modified = 1_700_000_000_000L // 2023-11-15 in Bangkok, still the 14th in UTC
        fun d(vararg exif: String?, m: Long? = modified) = PhotoDate.resolve(exif.toList(), m, zone, today)
        assertEquals(LocalDate.of(2024, 7, 15), d("2024:07:15 10:20:30"))
        assertEquals(LocalDate.of(2022, 1, 2), d("0000:00:00 00:00:00", "2022:01:02 00:00:00"))
        assertEquals(LocalDate.of(2023, 11, 15), d(null, "", "rubbish", "2024:13:40 00:00:00"))
        assertEquals(today, d(null, m = null))
    }

    @Test fun jpegDpi() {
        fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
        val jfif = b(0xFF, 0xD8, 0xFF, 0xE0, 0, 16, 0x4A, 0x46, 0x49, 0x46, 0, 1, 1, 0, 0, 1, 0, 1, 0, 0, 0xFF, 0xD9)
        val expected = b(0xFF, 0xD8, 0xFF, 0xE0, 0, 16, 0x4A, 0x46, 0x49, 0x46, 0, 1, 1, 1, 2, 0x58, 2, 0x58, 0, 0, 0xFF, 0xD9)
        assertArrayEquals(expected, JpegDpi.set(jfif, 600))
        assertArrayEquals(expected, JpegDpi.set(b(0xFF, 0xD8, 0xFF, 0xD9), 600))
    }
}
