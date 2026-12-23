package com.vick.photoprint.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException

fun Context.copyToFile(uri: Uri, target: File, maxBytes: Long) {
    val input = contentResolver.openInputStream(uri) ?: throw IOException("The file could not be opened")
    input.use {
        target.outputStream().use { out ->
            val buf = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val n = it.read(buf)
                if (n < 0) break
                total += n
                if (total > maxBytes) throw IOException("The file is too large")
                out.write(buf, 0, n)
            }
        }
    }
}

fun Context.displayName(uri: Uri): String =
    query(uri, OpenableColumns.DISPLAY_NAME) { it.getString(0) } ?: uri.lastPathSegment ?: "file"

/** Milliseconds since 1970, or null if the source does not say. */
fun Context.lastModified(uri: Uri): Long? =
    query(uri, DocumentsContract.Document.COLUMN_LAST_MODIFIED) { it.getLong(0) }?.takeIf { it > 0 }

private fun <T> Context.query(uri: Uri, column: String, read: (android.database.Cursor) -> T): T? = runCatching {
    contentResolver.query(uri, arrayOf(column), null, null, null)?.use {
        if (it.moveToFirst() && !it.isNull(0)) read(it) else null
    }
}.getOrNull()
