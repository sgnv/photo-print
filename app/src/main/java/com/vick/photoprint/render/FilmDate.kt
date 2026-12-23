package com.vick.photoprint.render

import java.time.LocalDate
import java.util.Locale

object FilmDate {
    /** Fixed, so the phone's language and Android version cannot change the stamp. */
    private val MONTHS = listOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")

    /** Year, month, day as printed after the apostrophe: `26 12 23`. */
    fun parts(epochDay: Long): List<String> {
        val d = LocalDate.ofEpochDay(epochDay)
        return listOf(Math.floorMod(d.year, 100), d.monthValue, d.dayOfMonth)
            .map { String.format(Locale.US, "%02d", it) }
    }

    fun text(epochDay: Long) = "'" + parts(epochDay).joinToString(" ")

    /** As on the ink stamp: `15 OCT 2025`. */
    fun inkText(epochDay: Long): String {
        val d = LocalDate.ofEpochDay(epochDay)
        return String.format(Locale.US, "%02d %s %04d", d.dayOfMonth, MONTHS[d.monthValue - 1], d.year)
    }
}
