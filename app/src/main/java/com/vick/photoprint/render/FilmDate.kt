package com.vick.photoprint.render

import java.time.LocalDate
import java.util.Locale

object FilmDate {
    /** Year, month, day as printed after the apostrophe: `26 12 23`. */
    fun parts(epochDay: Long): List<String> {
        val d = LocalDate.ofEpochDay(epochDay)
        return listOf(Math.floorMod(d.year, 100), d.monthValue, d.dayOfMonth)
            .map { String.format(Locale.US, "%02d", it) }
    }

    fun text(epochDay: Long) = "'" + parts(epochDay).joinToString(" ")
}
