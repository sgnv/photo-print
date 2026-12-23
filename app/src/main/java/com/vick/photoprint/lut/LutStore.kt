package com.vick.photoprint.lut

import android.content.Context
import android.net.Uri
import android.os.Build
import android.util.LruCache
import com.vick.photoprint.data.copyToFile
import com.vick.photoprint.data.displayName
import dalvik.system.ZipPathValidator
import java.io.File

/** The filters whose name contains every word of [query], in any order and letter case. */
fun searchFilters(ids: List<String>, query: String): List<String> {
    val words = query.split(' ').filter { it.isNotEmpty() }
    return ids.filter { id -> words.all { id.removeSuffix(".cube").contains(it, ignoreCase = true) } }
}

/** Imported filters. A filter's id is its file name. */
class LutStore(private val context: Context) {
    private val dir = File(context.filesDir, "luts").apply { mkdirs() }
    private val cache = LruCache<String, CubeLut>(6)

    fun list(): List<String> = dir.list().orEmpty().filter { it.endsWith(".cube") }.sortedBy { it.lowercase() }

    fun import(uri: Uri): ImportReport {
        val tmp = File.createTempFile("lut", null, context.cacheDir)
        try {
            context.copyToFile(uri, tmp, maxBytes = 1L shl 30)
            // Android 14+ rejects a whole zip if any path looks odd. Paths are ignored here anyway.
            if (Build.VERSION.SDK_INT >= 34) ZipPathValidator.clearCallback()
            return LutImporter(dir).import(tmp, context.displayName(uri))
        } finally {
            tmp.delete()
        }
    }

    /** Null if the filter was deleted or cannot be read. */
    fun load(id: String): CubeLut? = cache.get(id) ?: runCatching {
        File(dir, id).reader(Charsets.ISO_8859_1).use { CubeParser.parse(it) }.also { cache.put(id, it) }
    }.getOrNull()

    fun delete(id: String) {
        File(dir, id).delete()
        cache.remove(id)
    }
}
