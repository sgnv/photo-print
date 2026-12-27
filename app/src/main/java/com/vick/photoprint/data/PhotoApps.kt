package com.vick.photoprint.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.provider.MediaStore
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.core.content.edit
import androidx.core.graphics.drawable.toBitmap

/** An app that photos can be picked from. [activity] is only used for [Kind.APP]. */
data class PhotoApp(val kind: Kind, val packageName: String, val activity: String, val label: String) {
    enum class Kind { FILES, PICKER, APP }

    /** Identifies the choice between runs. The system ones may change package with an Android update. */
    val id get() = if (kind == Kind.APP) packageName else kind.name

    companion object {
        /**
         * One entry per app. [found] holds every activity that offers pictures, and may list an app more than once.
         * The system's file browser and its photo picker each become a single entry.
         */
        fun merge(found: List<PhotoApp>, filePackages: Set<String>, pickerPackages: Set<String>): List<PhotoApp> =
            found.map {
                when (it.packageName) {
                    in filePackages -> it.copy(kind = Kind.FILES, label = "Files")
                    in pickerPackages -> it.copy(kind = Kind.PICKER, label = "Photo picker")
                    else -> it
                }
            }.distinctBy { it.id }.sortedBy { it.label.lowercase() }
    }
}

/** Finds the apps that photos can be picked from, and remembers the chosen one. */
class PhotoApps(private val context: Context) {
    private val pm = context.packageManager
    private val prefs = context.getSharedPreferences("photo_app", Context.MODE_PRIVATE)

    fun list(): List<PhotoApp> {
        val found = activities(images(Intent.ACTION_GET_CONTENT)).filter { it.activityInfo.exported }.map {
            PhotoApp(PhotoApp.Kind.APP, it.activityInfo.packageName, it.activityInfo.name, it.activityInfo.applicationInfo.loadLabel(pm).toString())
        }
        val files = activities(images(Intent.ACTION_OPEN_DOCUMENT)).map { it.activityInfo.packageName }.toSet()
        // Gallery apps may offer this too, but only the system can have a priority above 0.
        val pickers = if (!PickVisualMedia.isPhotoPickerAvailable(context)) emptySet() else
            activities(Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*"))
                .filter { it.priority > 0 }.map { it.activityInfo.packageName }.toSet()
        return PhotoApp.merge(found, files, pickers)
    }

    fun icon(app: PhotoApp, px: Int): Bitmap? =
        runCatching { pm.getApplicationIcon(app.packageName).toBitmap(px, px) }.getOrNull()

    /** The remembered app, or null if none was chosen or it is no longer installed. */
    fun chosen(): PhotoApp? = prefs.getString(KEY, null)?.let { id -> list().find { it.id == id } }

    fun choose(app: PhotoApp?) = prefs.edit { putString(KEY, app?.id) }

    private fun images(action: String) = Intent(action).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")

    private fun activities(intent: Intent): List<ResolveInfo> =
        pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)

    private companion object {
        const val KEY = "id"
    }
}
