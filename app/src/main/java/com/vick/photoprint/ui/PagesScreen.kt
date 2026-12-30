package com.vick.photoprint.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vick.photoprint.data.Page

/** All kept pages, to open one again or to start a new one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PagesScreen(vm: CollageViewModel, snackbar: SnackbarHostState, onDone: () -> Unit) {
    var renaming by remember { mutableStateOf<Page?>(null) }
    var deleting by remember { mutableStateOf<Page?>(null) }
    BackHandler(onBack = onDone)
    LaunchedEffect(Unit) { vm.refreshPages() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Pages") },
                actions = { TextButton(onDone) { Text("Done") } },
                expandedHeight = 48.dp,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { insets ->
        LazyColumn(
            Modifier.background(MaterialTheme.colorScheme.surface).padding(insets).fillMaxSize(),
            contentPadding = PaddingValues(vertical = 8.dp),
        ) {
            item(key = "new") {
                Button({ onDone(); vm.newPage() }, Modifier.fillMaxWidth().padding(16.dp, 4.dp)) { Text("New page") }
                Text(
                    "Pages are kept by themselves. Tap one to edit it.", Modifier.padding(16.dp, 4.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(vm.pages, key = { it.id }) { page ->
                PageRow(
                    vm, page, page.id == vm.page.id,
                    onOpen = { onDone(); vm.openPage(page.id) }, onRename = { renaming = page }, onDelete = { deleting = page },
                )
            }
        }
    }

    renaming?.let { page ->
        var name by remember(page.id) { mutableStateOf(page.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename page") },
            text = {
                OutlinedTextField(
                    name, { name = it.replace('\n', ' ').take(60) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Name") }, placeholder = { Text(Page.titleOf(page.created)) },
                )
            },
            confirmButton = { TextButton({ renaming = null; vm.renamePage(page.id, name) }) { Text("Rename") } },
            dismissButton = { TextButton({ renaming = null }) { Text("Cancel") } },
        )
    }
    deleting?.let { page ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete this page?") },
            text = { Text("\"${page.title}\" will be deleted. Exported pictures and the photos in your gallery stay.") },
            confirmButton = {
                TextButton(
                    { deleting = null; vm.deletePage(page.id) },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Delete") }
            },
            dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun PageRow(
    vm: CollageViewModel, page: Page, open: Boolean, onOpen: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit,
) {
    val picture by produceState<Bitmap?>(null, page.id, page.edited) { value = vm.pageThumbnail(page.id) }
    var menu by remember { mutableStateOf(false) }
    val photos = page.collage.visibleSlots.count { it != null }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(72.dp).background(MaterialTheme.colorScheme.background).padding(4.dp), Alignment.Center) {
            picture?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize()) }
        }
        Column(Modifier.weight(1f)) {
            Text(page.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(page.collage.paper.label, if (photos == 1) "1 photo" else "$photos photos", if (open) "open now" else null)
                    .joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box {
            IconButton({ menu = true }, Modifier.semantics { contentDescription = "More for ${page.title}" }) { Text("⋮") }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text("Rename") }, { menu = false; onRename() })
                DropdownMenuItem({ Text("Delete") }, { menu = false; onDelete() })
            }
        }
    }
}
