package com.vick.photoprint.data

import android.content.Context
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.net.Uri
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class FontChoice(val id: String, val name: String)

class FontStore(private val context: Context) {
    private val dir = File(context.filesDir, "fonts").apply { mkdirs() }
    private val faces = ConcurrentHashMap<String, Typeface>()

    val stampFace: Typeface = Typeface.createFromAsset(context.assets, "fonts/DSEG7Classic-BoldItalic.ttf")
    val inkFace: Typeface = Typeface.createFromAsset(context.assets, "fonts/SpecialElite-Regular.ttf")

    fun list(): List<FontChoice> =
        BUNDLED.map { FontChoice("asset:$it-Regular.ttf", it) } +
            dir.list().orEmpty().filterNot { it.endsWith(".tmp") }.sortedBy { it.lowercase() }
                .map { FontChoice("file:$it", it.substringBeforeLast('.')) }

    fun face(id: String): Typeface = faces.getOrPut(id) {
        runCatching {
            if (id.startsWith("asset:")) Typeface.createFromAsset(context.assets, "fonts/" + id.removePrefix("asset:"))
            else Typeface.createFromFile(File(dir, id.removePrefix("file:")))
        }.getOrDefault(Typeface.DEFAULT)
    }

    fun import(uri: Uri): FontChoice {
        val name = context.displayName(uri).replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").takeLast(80)
        val tmp = File(dir, "${UUID.randomUUID()}.tmp")
        try {
            context.copyToFile(uri, tmp, maxBytes = 60L shl 20)
            try {
                Font.Builder(tmp).build()
            } catch (e: Exception) {
                throw IOException("$name is not a TTF or OTF font")
            }
            val target = File(dir, name)
            if (!tmp.renameTo(target)) throw IOException("$name could not be saved")
            faces.remove("file:$name")
            return FontChoice("file:$name", name.substringBeforeLast('.'))
        } finally {
            tmp.delete()
        }
    }

    private companion object {
        val BUNDLED = listOf("Itim", "Mali", "Sriracha", "Charm", "Charmonman", "Sarabun", "Kanit", "Pridi")
    }
}
