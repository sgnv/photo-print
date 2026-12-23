package com.vick.photoprint

import com.vick.photoprint.data.PhotoDate
import com.vick.photoprint.export.JpegDpi
import com.vick.photoprint.model.Crop
import com.vick.photoprint.model.Template
import com.vick.photoprint.render.CropMath
import com.vick.photoprint.render.FilmDate
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random

class LayoutTest {
    private val e = 0.001f

    @Test fun cardsFillTheSheetAndFramesMatchThePlan() {
        assertEquals(listOf(1, 2, 4), Template.counts)
        val frames = mapOf(
            Template.ONE_PORTRAIT to (3.6f to 5.1f), Template.ONE_LANDSCAPE to (5.6f to 3.2f),
            Template.TWO_PORTRAIT to (2.6f to 3.1f), Template.TWO_LANDSCAPE to (3.6f to 2.2f),
            Template.FOUR_PORTRAIT to (1.74f to 2.37f), Template.FOUR_LANDSCAPE to (2.74f to 1.47f),
        )
        for (t in Template.entries) {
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

    @Test fun captionAreaIsBelowThePhotoAndInsideTheCard() {
        for (t in Template.entries) {
            assertTrue(t.captionArea.top > t.frame.bottom)
            assertTrue(t.captionArea.bottom < t.cardHeight)
        }
    }

    @Test fun cutsRunBetweenCardsAndMissPhotosAndCaptions() {
        for (t in Template.entries) {
            val cards = List(t.count, t::card)
            assertEquals(cards.map { it.left }.filter { it > 0f }.distinct(), t.verticalCuts)
            assertEquals(cards.map { it.top }.filter { it > 0f }.distinct(), t.horizontalCuts)
            for (c in cards) for (b in listOf(t.frame, t.captionArea)) {
                assertTrue(t.verticalCuts.none { it > c.left + b.left - 0.05f && it < c.left + b.right + 0.05f })
                assertTrue(t.horizontalCuts.none { it > c.top + b.top - 0.05f && it < c.top + b.bottom + 0.05f })
            }
        }
    }

    @Test fun cropNeverLeavesThePhoto() {
        val r = Random(1)
        repeat(20_000) {
            val w = r.nextInt(50, 9000).toFloat()
            val h = r.nextInt(50, 9000).toFloat()
            val aspect = Template.entries.random(r).frame.aspect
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
            if (t.count < 4) {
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
