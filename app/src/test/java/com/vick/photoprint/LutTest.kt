package com.vick.photoprint

import com.vick.photoprint.lut.CubeParser
import com.vick.photoprint.lut.LutEngine
import com.vick.photoprint.lut.LutFormatException
import com.vick.photoprint.lut.LutImporter
import com.vick.photoprint.lut.searchFilters
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random

class LutTest {
    @Test fun searchMatchesEveryWordInTheName() {
        val ids = listOf("Fuji Superia 400.cube", "Kodak_Gold_200.cube", "Kodak Portra 400.cube")
        assertEquals(ids, searchFilters(ids, "  "))
        assertEquals(listOf(ids[1], ids[2]), searchFilters(ids, "kodak"))
        assertEquals(listOf(ids[2]), searchFilters(ids, "400  KOD"))
        assertEquals(emptyList<String>(), searchFilters(ids, "agfa"))
        assertEquals(emptyList<String>(), searchFilters(ids, "cube"))
    }

    @get:Rule val tmp = TemporaryFolder()

    private fun cube3d(n: Int, header: String = "", f: (Float, Float, Float) -> String = { r, g, b -> "$r $g $b" }) = buildString {
        append("# comment\nTITLE \"t\"\n$header\nLUT_3D_SIZE $n\n\n")
        val m = (n - 1).toFloat()
        for (b in 0 until n) for (g in 0 until n) for (r in 0 until n) append(f(r / m, g / m, b / m)).append('\n')
    }

    private fun run(cube: String, px: IntArray, strength: Float = 1f) =
        px.copyOf().also { LutEngine(CubeParser.parse(cube.reader()), strength).process(it) }

    private val noise = Random(2).let { r -> IntArray(5000) { r.nextInt() } }

    @Test fun identityLeavesEveryPixelUnchanged() {
        assertArrayEquals(noise, run(cube3d(17), noise))
        assertArrayEquals(noise, run("LUT_1D_SIZE 2\n0 0 0\n1 1 1", noise))
        assertArrayEquals(noise, run("LUT_1D_SIZE 2\nLUT_3D_SIZE 2\n0 0 0\n1 1 1\n" + cube3d(2).lines().drop(5).joinToString("\n"), noise))
    }

    @Test fun channelOrderAndStrength() {
        val swap = cube3d(3) { r, g, b -> "$b $r $g" }
        assertArrayEquals(intArrayOf(0xFF1E0A14.toInt()), run(swap, intArrayOf(0xFF0A141E.toInt())))
        val invert = cube3d(2) { r, g, b -> "${1 - r} ${1 - g} ${1 - b}" }
        assertArrayEquals(intArrayOf(0x80FFFFFF.toInt()), run(invert, intArrayOf(0x80000000.toInt())))
        assertArrayEquals(noise, run(invert, noise, 0f))
        assertArrayEquals(intArrayOf(0xFF808080.toInt()), run(invert, intArrayOf(0xFF000000.toInt()), 0.5f))
    }

    @Test fun customDomainAndOutOfRangeValues() {
        // Domain 0..2: full white sits halfway up the table.
        val half = cube3d(3, "DOMAIN_MIN 0 0 0\nDOMAIN_MAX 2 2 2")
        assertArrayEquals(intArrayOf(0xFF808080.toInt()), run(half, intArrayOf(0xFFFFFFFF.toInt())))
        val hot = cube3d(2) { _, _, _ -> "1.5 -0.5 1e0" }
        assertArrayEquals(intArrayOf(0xFFFF00FF.toInt()), run(hot, intArrayOf(0xFF123456.toInt())))
    }

    @Test fun badFilesAreRejected() {
        for (bad in listOf(
            "", "hello", "LUT_3D_SIZE 2\n0 0 0", "LUT_3D_SIZE 999\n0 0 0", "LUT_3D_SIZE x", "LUT_1D_SIZE 2\n0 0\n1 1",
            "LUT_1D_SIZE 2\n0 0 0\n1 1 nan", "LUT_1D_SIZE 2\n0 0 0\n1 1 1\n1 1 1", "0 0 0", "DOMAIN_MAX 0 0 0\nLUT_1D_SIZE 2\n0 0 0\n1 1 1",
        )) assertThrows(bad, LutFormatException::class.java) { CubeParser.parse(bad.reader()) }
    }

    private fun zip(vararg entries: Pair<String, String>): File = tmp.newFile().also { f ->
        ZipOutputStream(f.outputStream()).use { z ->
            entries.forEach { (n, body) -> z.putNextEntry(ZipEntry(n)); z.write(body.toByteArray()); z.closeEntry() }
        }
    }

    @Test fun zipImport() {
        val root = tmp.newFolder()
        val dir = File(root, "luts")
        val a = cube3d(2)
        val b = cube3d(3)
        val report = LutImporter(dir).import(
            zip(
                "Pack/Warm.cube" to a, "Pack/B/Warm.CUBE" to b, "Pack/C/Warm.cube" to a,
                "../../evil.cube" to a, "..\\..\\evil2.cube" to b, "/abs/..cube" to a,
                "__MACOSX/Pack/._Warm.cube" to "x", "Pack/broken.cube" to "nope", "Pack/readme.txt" to "hi", "Pack/old.3dl" to "x",
            ),
            "pack.zip",
        )
        assertEquals(listOf("Warm", "Warm (2)", "evil", "evil2"), report.added)
        assertEquals(1, report.alreadyThere)
        assertEquals(2, report.problems.size)
        assertEquals(setOf("Warm.cube", "Warm (2).cube", "evil.cube", "evil2.cube"), dir.list()!!.toSet())
        assertEquals(listOf("luts"), root.list()!!.toList())
    }

    @Test fun limitsAndSingleFiles() {
        val dir = tmp.newFolder()
        val a = cube3d(2)
        assertTrue(LutImporter(dir, maxEntryBytes = 20).import(zip("a.cube" to a), "z.zip").problems.single().contains("too large"))
        assertEquals(2, LutImporter(dir, maxFiles = 2).import(zip("a.cube" to a, "b.cube" to a, "c.cube" to a), "z.zip").added.size)
        val single = tmp.newFile().apply { writeText(a) }
        assertEquals(listOf("solo"), LutImporter(dir).import(single, "solo.cube").added)
        assertEquals(1, LutImporter(dir).import(single, "photo.jpg").problems.size)
        val damaged = tmp.newFile().apply { writeText("PK garbage") }
        assertThrows(LutFormatException::class.java) { LutImporter(dir).import(damaged, "z.zip") }
    }
}
