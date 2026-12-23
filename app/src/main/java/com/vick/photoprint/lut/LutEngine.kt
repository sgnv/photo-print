package com.vick.photoprint.lut

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Applies a LUT to ARGB pixels with trilinear interpolation. Safe to share between threads. */
class LutEngine(lut: CubeLut, private val strength: Float) {
    private val cube = lut.threeD
    private val n = cube?.size ?: 0

    // Input is 8-bit, so everything that depends on one channel only is worked out up front.
    private val value = Array(3) { c -> FloatArray(256) { lookup1d(lut.oneD, c, it / 255f) } }
    private val index = Array(3) { IntArray(256) }
    private val fraction = Array(3) { FloatArray(256) }

    init {
        if (cube != null) for (c in 0..2) for (v in 0..255) {
            val pos = position(value[c][v], cube, c)
            val i = pos.toInt().coerceAtMost(n - 2)
            index[c][v] = i
            fraction[c][v] = pos - i
        }
    }

    /** Works out the eight surrounding table entries once per pixel, then blends each channel. */
    fun process(px: IntArray, count: Int = px.size) {
        if (cube == null) return processCurves(px, count)
        val t = cube.rgb
        val (ir, ig, ib) = index
        val (fr, fg, fb) = fraction
        val dg = 3 * n
        val db = dg * n
        val s = strength
        for (i in 0 until count) {
            val p = px[i]
            val r = p shr 16 and 255
            val g = p shr 8 and 255
            val b = p and 255
            val x = fr[r]
            val y = fg[g]
            val z = fb[b]
            val o = 3 * ir[r] + dg * ig[g] + db * ib[b]
            val w11 = y * z
            val w10 = y - w11
            val w01 = z - w11
            val w00 = 1f - y - w01
            val x0 = 1f - x
            val a000 = w00 * x0; val a100 = w00 * x
            val a010 = w10 * x0; val a110 = w10 * x
            val a001 = w01 * x0; val a101 = w01 * x
            val a011 = w11 * x0; val a111 = w11 * x
            val o1 = o + dg
            val o2 = o + db
            val o3 = o2 + dg
            val nr = t[o] * a000 + t[o + 3] * a100 + t[o1] * a010 + t[o1 + 3] * a110 +
                t[o2] * a001 + t[o2 + 3] * a101 + t[o3] * a011 + t[o3 + 3] * a111
            val ng = t[o + 1] * a000 + t[o + 4] * a100 + t[o1 + 1] * a010 + t[o1 + 4] * a110 +
                t[o2 + 1] * a001 + t[o2 + 4] * a101 + t[o3 + 1] * a011 + t[o3 + 4] * a111
            val nb = t[o + 2] * a000 + t[o + 5] * a100 + t[o1 + 2] * a010 + t[o1 + 5] * a110 +
                t[o2 + 2] * a001 + t[o2 + 5] * a101 + t[o3 + 2] * a011 + t[o3 + 5] * a111
            px[i] = (p and -0x1000000) or
                (clamp(r + (nr * 255f - r) * s) shl 16) or
                (clamp(g + (ng * 255f - g) * s) shl 8) or
                clamp(b + (nb * 255f - b) * s)
        }
    }

    private fun processCurves(px: IntArray, count: Int) {
        val curves = Array(3) { c -> IntArray(256) { clamp(it + (value[c][it] * 255f - it) * strength) } }
        for (i in 0 until count) {
            val p = px[i]
            px[i] = (p and -0x1000000) or (curves[0][p shr 16 and 255] shl 16) or
                (curves[1][p shr 8 and 255] shl 8) or curves[2][p and 255]
        }
    }

    private fun clamp(v: Float): Int {
        val i = (v + 0.5f).toInt()
        return if (i < 0) 0 else if (i > 255) 255 else i
    }

    private fun lookup1d(t: LutTable?, c: Int, v: Float): Float {
        if (t == null) return v
        val pos = position(v, t, c)
        val i = pos.toInt().coerceAtMost(t.size - 2)
        val a = t.rgb[i * 3 + c]
        return a + (t.rgb[i * 3 + 3 + c] - a) * (pos - i)
    }

    private fun position(v: Float, t: LutTable, c: Int) =
        ((v - t.min[c]) / (t.max[c] - t.min[c])).coerceIn(0f, 1f) * (t.size - 1)
}

/** Returns a filtered copy, or [src] itself if the filter has no effect. Stops early if cancelled. */
suspend fun applyLut(src: Bitmap, lut: CubeLut, strength: Float): Bitmap {
    if (strength <= 0f) return src
    return withContext(Dispatchers.Default) {
        val engine = LutEngine(lut, strength)
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val workers = Runtime.getRuntime().availableProcessors().coerceIn(1, 8)
        val rows = 32
        coroutineScope {
            repeat(workers) { w ->
                launch {
                    val buf = IntArray(src.width * rows)
                    var y = w * rows
                    while (y < src.height) {
                        ensureActive()
                        val h = minOf(rows, src.height - y)
                        src.getPixels(buf, 0, src.width, 0, y, src.width, h)
                        engine.process(buf, src.width * h)
                        out.setPixels(buf, 0, src.width, 0, y, src.width, h)
                        y += rows * workers
                    }
                }
            }
        }
        out
    }
}
