package com.vick.photoprint

import com.vick.photoprint.data.PhotoApp
import com.vick.photoprint.data.modifiedMillis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhotoAppsTest {
    private fun app(pkg: String, label: String, activity: String = "Main") = PhotoApp(PhotoApp.Kind.APP, pkg, activity, label)

    @Test fun systemEntriesAreMergedAndAppsListedOnce() {
        val merged = PhotoApp.merge(
            listOf(
                app("docs", "Files by system", "A"), app("picker1", "Media"), app("picker2", "Media storage"),
                app("docs", "Files by system", "B"), app("gallery", "aves"), app("gallery", "aves", "Other"), app("zoo", "Zoo"),
            ),
            filePackages = setOf("docs"), pickerPackages = setOf("picker1", "picker2"),
        )
        assertEquals(listOf("aves", "Files", "Photo picker", "Zoo"), merged.map { it.label })
        assertEquals(listOf("gallery", "FILES", "PICKER", "zoo"), merged.map { it.id })
        assertEquals("Main", merged.first().activity)
    }

    @Test fun modifiedDateComesFromTheColumnTheSourceHas() {
        fun read(vararg columns: Pair<String, Long>) = modifiedMillis(columns.toMap()::get)
        assertEquals(5_000L, read("last_modified" to 5_000L, "date_modified" to 9L))
        assertEquals(9_000L, read("last_modified" to 0L, "date_modified" to 9L, "datetaken" to 7L))
        assertEquals(7L, read("datetaken" to 7L))
        assertNull(read())
    }
}
