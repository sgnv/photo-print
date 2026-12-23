package com.vick.photoprint.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

object PhotoDate {
    /** Camera date if there is one, else the file's modified date, else [today]. */
    fun resolve(exifDates: List<String?>, modified: Long?, zone: ZoneId, today: LocalDate): LocalDate =
        exifDates.firstNotNullOfOrNull(::parseExif)
            ?: modified?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
            ?: today

    /** EXIF dates look like `2024:07:15 10:20:30`; cameras with no clock set write zeros. */
    private fun parseExif(s: String?): LocalDate? = runCatching {
        val (y, m, d) = s!!.trim().substring(0, 10).split(':', '-').map { it.toInt() }
        LocalDate.of(y, m, d).takeIf { y >= 1900 }
    }.getOrNull()
}
