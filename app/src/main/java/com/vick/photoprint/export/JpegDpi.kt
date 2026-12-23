package com.vick.photoprint.export

/** Writes the print resolution into a JPEG's JFIF header, so software sees a 4x6 inch picture. */
object JpegDpi {
    fun set(jpeg: ByteArray, dpi: Int): ByteArray {
        require(jpeg.size >= 4 && jpeg[0] == 0xFF.toByte() && jpeg[1] == 0xD8.toByte()) { "Not a JPEG" }
        val hi = (dpi shr 8).toByte()
        val lo = dpi.toByte()
        val hasJfif = jpeg.size > 18 && jpeg[2] == 0xFF.toByte() && jpeg[3] == 0xE0.toByte() &&
            String(jpeg, 6, 4, Charsets.ISO_8859_1) == "JFIF"
        if (hasJfif) return jpeg.copyOf().also {
            it[13] = 1 // dots per inch
            it[14] = hi; it[15] = lo; it[16] = hi; it[17] = lo
        }
        val header = byteArrayOf(
            0xFF.toByte(), 0xE0.toByte(), 0, 16, 'J'.code.toByte(), 'F'.code.toByte(), 'I'.code.toByte(),
            'F'.code.toByte(), 0, 1, 1, 1, hi, lo, hi, lo, 0, 0,
        )
        return jpeg.copyOfRange(0, 2) + header + jpeg.copyOfRange(2, jpeg.size)
    }
}
