package com.vick.photoprint.lut

import java.io.File
import java.io.InputStream
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

data class ImportReport(val added: List<String>, val alreadyThere: Int, val problems: List<String>) {
    fun summary(): String = buildList {
        if (added.isNotEmpty()) add("Added ${added.size} filter${if (added.size == 1) "" else "s"}.")
        if (alreadyThere > 0) add("$alreadyThere already imported.")
        if (problems.isNotEmpty()) add("Skipped ${problems.size}: " + problems.take(3).joinToString("; ") +
            if (problems.size > 3) "; and ${problems.size - 3} more." else ".")
        if (isEmpty()) add("No .cube files found.")
    }.joinToString(" ")
}

/** Imports .cube files, alone or zipped, into [dir]. Plain java.io so it can be unit tested. */
class LutImporter(
    private val dir: File,
    private val maxEntryBytes: Long = 60L shl 20,
    private val maxTotalBytes: Long = 1L shl 30,
    private val maxFiles: Int = 1000,
) {
    private val added = mutableListOf<String>()
    private val problems = mutableListOf<String>()
    private var alreadyThere = 0
    private var total = 0L

    /** @param source a local copy of the picked file; [name] is the name the user saw. */
    fun import(source: File, name: String): ImportReport {
        dir.mkdirs()
        val isZip = source.inputStream().use { it.read() == 'P'.code && it.read() == 'K'.code }
        when {
            isZip -> importZip(source)
            name.endsWith(".cube", ignoreCase = true) -> source.inputStream().use { addCube(name, it) }
            else -> problems += "$name is not a .cube or .zip file"
        }
        return ImportReport(added, alreadyThere, problems)
    }

    private fun importZip(source: File) {
        openZip(source).use { zip ->
            var files = 0
            for (entry in zip.entries()) {
                // Only the last path part is ever used, so an entry cannot escape the LUT folder.
                val base = entry.name.replace('\\', '/').substringAfterLast('/')
                if (entry.isDirectory || base.isEmpty() || base.startsWith(".") || "__MACOSX" in entry.name) continue
                if (!base.endsWith(".cube", ignoreCase = true)) {
                    if (base.substringAfterLast('.', "").lowercase() in OTHER_LUTS) problems += "$base (only .cube is supported)"
                    continue
                }
                if (++files > maxFiles) {
                    problems += "more than $maxFiles filters in one zip"
                    return
                }
                if (total > maxTotalBytes) {
                    problems += "the zip is too large"
                    return
                }
                addEntry(zip, entry, base)
            }
        }
    }

    private fun addEntry(zip: ZipFile, entry: ZipEntry, base: String) = try {
        zip.getInputStream(entry).use { addCube(base, it) }
    } catch (e: java.io.IOException) {
        problems += "$base (damaged)"
    }

    private fun openZip(source: File): ZipFile {
        // Zips made on older Windows tools often have names that are not UTF-8.
        var last: Exception? = null
        for (cs in listOf(Charsets.UTF_8, Charset.forName("ISO-8859-1"))) {
            try {
                val zip = ZipFile(source, cs)
                try {
                    zip.entries().asSequence().forEach { it.name }
                    return zip
                } catch (e: Exception) {
                    zip.close()
                    throw e
                }
            } catch (e: Exception) {
                last = e
            }
        }
        throw LutFormatException("the zip file is damaged (${last?.message})")
    }

    private fun addCube(name: String, input: InputStream) {
        val tmp = File(dir, "import.tmp")
        try {
            var size = 0L
            tmp.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    size += n
                    total += n
                    if (size > maxEntryBytes) throw LutFormatException("too large")
                    out.write(buf, 0, n)
                }
            }
            tmp.reader(Charsets.ISO_8859_1).use { CubeParser.parse(it) }
            val target = target(name.dropLast(".cube".length), tmp)
            if (target == null) alreadyThere++
            else if (tmp.renameTo(target)) added += target.nameWithoutExtension
            else problems += "$name (could not be saved)"
        } catch (e: LutFormatException) {
            problems += "$name (${e.message})"
        } finally {
            tmp.delete()
        }
    }

    /** A free file name, or null if this exact LUT is already stored under that name. */
    private fun target(rawName: String, content: File): File? {
        val clean = rawName.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim(' ', '.').take(60).ifEmpty { "LUT" }
        var i = 1
        while (true) {
            val f = File(dir, if (i == 1) "$clean.cube" else "$clean ($i).cube")
            if (!f.exists()) return f
            if (f.length() == content.length() && f.readBytes().contentEquals(content.readBytes())) return null
            i++
        }
    }

    private companion object {
        val OTHER_LUTS = setOf("3dl", "look", "lut", "csp", "mga", "m3d", "vlt", "dat", "icc", "xmp", "zip", "rar", "7z")
    }
}
