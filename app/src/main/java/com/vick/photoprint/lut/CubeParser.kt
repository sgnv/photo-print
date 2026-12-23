package com.vick.photoprint.lut

import java.io.BufferedReader
import java.io.Reader

class LutFormatException(message: String) : Exception(message)

/** Table of RGB triples. In 3D tables red changes fastest. */
class LutTable(val size: Int, val rgb: FloatArray, val min: FloatArray, val max: FloatArray)

/** A .cube file: a 1D table, a 3D table, or a 1D shaper followed by a 3D table. */
class CubeLut(val oneD: LutTable?, val threeD: LutTable?)

object CubeParser {
    private const val MAX_3D = 129
    private const val MAX_1D = 65536
    private val space = Regex("\\s+")

    fun parse(reader: Reader): CubeLut {
        var size1 = 0
        var size3 = 0
        val min = floatArrayOf(0f, 0f, 0f)
        val max = floatArrayOf(1f, 1f, 1f)
        var range1: FloatArray? = null
        var range3: FloatArray? = null
        var data: FloatArray? = null
        var n = 0

        BufferedReader(reader).forEachLine { raw ->
            val line = raw.trim().removePrefix("\uFEFF")
            if (line.isEmpty() || line[0] == '#') return@forEachLine
            val c = line[0]
            if (c.isLetter() && !line.startsWith("nan", true) && !line.startsWith("inf", true)) {
                val p = line.split(space)
                when (p[0].uppercase()) {
                    "LUT_1D_SIZE" -> size1 = size(p, MAX_1D)
                    "LUT_3D_SIZE" -> size3 = size(p, MAX_3D)
                    "DOMAIN_MIN" -> numbers(p.drop(1), 3).copyInto(min)
                    "DOMAIN_MAX" -> numbers(p.drop(1), 3).copyInto(max)
                    "LUT_1D_INPUT_RANGE" -> range1 = numbers(p.drop(1), 2)
                    "LUT_3D_INPUT_RANGE" -> range3 = numbers(p.drop(1), 2)
                }
                return@forEachLine
            }
            val d = data ?: run {
                if (size1 == 0 && size3 == 0) throw LutFormatException("no LUT size found")
                FloatArray(3 * (size1 + size3 * size3 * size3)).also { data = it }
            }
            if (n + 3 > d.size) throw LutFormatException("too many colour rows")
            row(line, d, n)
            n += 3
        }

        val d = data ?: throw LutFormatException("no colour rows found")
        if (n != d.size) throw LutFormatException("file is incomplete")
        fun table(size: Int, from: Int, to: Int, range: FloatArray?): LutTable? {
            if (size == 0) return null
            val lo = range?.let { r -> FloatArray(3) { r[0] } } ?: min
            val hi = range?.let { r -> FloatArray(3) { r[1] } } ?: max
            if ((0..2).any { !(hi[it] > lo[it]) }) throw LutFormatException("invalid input range")
            return LutTable(size, d.copyOfRange(from, to), lo, hi)
        }
        return CubeLut(table(size1, 0, size1 * 3, range1), table(size3, size1 * 3, d.size, range3))
    }

    private fun size(p: List<String>, limit: Int): Int {
        val v = p.getOrNull(1)?.toIntOrNull() ?: throw LutFormatException("invalid LUT size")
        if (v !in 2..limit) throw LutFormatException("unsupported LUT size $v")
        return v
    }

    /** Reads one colour row. Big LUTs have 100,000s of these, so this avoids regex and lists. */
    private fun row(line: String, out: FloatArray, at: Int) {
        var i = 0
        for (k in 0..2) {
            while (i < line.length && line[i] <= ' ') i++
            val start = i
            while (i < line.length && line[i] > ' ') i++
            if (start == i) throw LutFormatException("a row has too few numbers")
            out[at + k] = number(line.substring(start, i))
        }
    }

    private fun number(s: String): Float =
        (try { s.toFloat() } catch (e: NumberFormatException) { Float.NaN }).also {
            if (!it.isFinite()) throw LutFormatException("invalid number \"${s.take(20)}\"")
        }

    private fun numbers(p: List<String>, count: Int): FloatArray {
        if (p.size < count) throw LutFormatException("a row has too few numbers")
        return FloatArray(count) { number(p[it]) }
    }
}
