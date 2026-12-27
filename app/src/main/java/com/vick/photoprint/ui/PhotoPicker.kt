package com.vick.photoprint.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts.GetMultipleContents
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import com.vick.photoprint.data.PhotoApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class PickRequest(val app: PhotoApp, val multiple: Boolean)

/** Asks one particular app for photos. The result is empty if the user cancels. */
private class PickPhotos : ActivityResultContract<PickRequest, List<Uri>>() {
    override fun createIntent(context: Context, input: PickRequest): Intent = when (input.app.kind) {
        PhotoApp.Kind.FILES -> arrayOf("image/*").let {
            if (input.multiple) OpenMultipleDocuments().createIntent(context, it) else OpenDocument().createIntent(context, it)
        }
        PhotoApp.Kind.PICKER -> PickVisualMediaRequest(PickVisualMedia.ImageOnly).let {
            if (input.multiple) PickMultipleVisualMedia().createIntent(context, it) else PickVisualMedia().createIntent(context, it)
        }
        PhotoApp.Kind.APP -> Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, input.multiple)
            .setClassName(input.app.packageName, input.app.activity)
    }

    override fun parseResult(resultCode: Int, intent: Intent?): List<Uri> =
        GetMultipleContents().parseResult(resultCode, intent)
}

/**
 * Returns what starts picking: it opens the remembered app, or asks for one first.
 *
 * @param onPicked gets at least one photo, and more only if [multiple].
 */
@Composable
fun rememberPhotoPicker(vm: CollageViewModel, multiple: Boolean, onPicked: (List<Uri>) -> Unit): () -> Unit {
    var asking by rememberSaveable { mutableStateOf(false) }
    var failedApp by rememberSaveable { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(PickPhotos()) { if (it.isNotEmpty()) onPicked(it) }

    fun failed(app: PhotoApp) {
        vm.choosePhotoApp(null)
        failedApp = app.label
        asking = true
    }

    fun open(app: PhotoApp) {
        try {
            launcher.launch(PickRequest(app, multiple))
        } catch (_: ActivityNotFoundException) {
            failed(app)
        } catch (_: SecurityException) {
            failed(app)
        }
    }

    if (asking) PhotoAppSheet(vm, failedApp, onDismiss = { asking = false; failedApp = null }) { app ->
        asking = false
        failedApp = null
        vm.choosePhotoApp(app)
        open(app)
    }
    return { vm.photoApp?.let(::open) ?: run { asking = true } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PhotoAppSheet(vm: CollageViewModel, failedApp: String?, onDismiss: () -> Unit, onChoose: (PhotoApp) -> Unit) {
    val apps by produceState(emptyList<PhotoApp>()) { value = withContext(Dispatchers.IO) { vm.photoApps.list() } }
    ModalBottomSheet(onDismiss) {
        Text(
            "Choose photos from", Modifier.padding(horizontal = 24.dp).padding(bottom = 8.dp),
            style = MaterialTheme.typography.titleMedium,
        )
        if (failedApp != null) Text(
            "$failedApp could not be opened. Choose another app.", Modifier.padding(horizontal = 24.dp).padding(bottom = 8.dp),
            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
        )
        LazyColumn {
            items(apps, key = { it.id }) { app ->
                val icon by produceState<android.graphics.Bitmap?>(null, app) {
                    value = withContext(Dispatchers.IO) { vm.photoApps.icon(app, 144) }
                }
                Row(
                    Modifier.fillMaxWidth().clickable { onChoose(app) }.padding(24.dp, 10.dp),
                    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(40.dp)) { icon?.let { Image(it.asImageBitmap(), null, Modifier.size(40.dp)) } }
                    Text(app.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    if (app.id == vm.photoApp?.id) Text("In use", color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}
