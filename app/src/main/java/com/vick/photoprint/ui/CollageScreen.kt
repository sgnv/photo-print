package com.vick.photoprint.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.print.PrintHelper
import com.vick.photoprint.R
import com.vick.photoprint.export.printA4
import com.vick.photoprint.model.CardPart
import com.vick.photoprint.model.Paper
import com.vick.photoprint.model.Template

@Composable
fun CollageScreen(vm: CollageViewModel) {
    val snackbar = remember { SnackbarHostState() }
    var editing by rememberSaveable { mutableIntStateOf(-1) }
    var editingPart by rememberSaveable { mutableStateOf(CardPart.PHOTO) }

    var settings by rememberSaveable { mutableStateOf(false) }

    var pages by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(vm.message) {
        val text = vm.message ?: return@LaunchedEffect
        snackbar.showSnackbar(text, withDismissAction = true)
        vm.message = null
    }

    Box(Modifier.fillMaxSize()) {
        val photo = vm.collage.visibleSlots.getOrNull(editing)
        if (photo != null) {
            EditPhotoScreen(vm, editing, photo, editingPart, snackbar) { editing = -1 }
        } else if (settings) {
            SettingsScreen(vm) { settings = false }
        } else if (pages) {
            PagesScreen(vm, snackbar) { pages = false }
        } else {
            SheetScreen(vm, snackbar, { settings = true }, { pages = true }) { slot, part -> editingPart = part; editing = slot }
        }
        vm.busy?.let { BusyOverlay(it) }
    }
    vm.exported?.let { ExportedDialog(it, vm.collage.template) { vm.exported = null } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SheetScreen(
    vm: CollageViewModel, snackbar: SnackbarHostState, onSettings: () -> Unit, onPages: () -> Unit, onEdit: (Int, CardPart) -> Unit,
) {
    val collage = vm.collage
    val template = collage.template
    val counts = Template.counts(collage.paper)
    val emptyCount = collage.visibleSlots.count { it == null }
    var targetSlot by rememberSaveable { mutableIntStateOf(0) }
    var confirmEmpty by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    val pickOne = rememberPhotoPicker(vm, multiple = false) { vm.setPhoto(targetSlot, it.first()) }
    val pickMany = rememberPhotoPicker(vm, multiple = true, vm::addPhotos)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Photo Print") },
                actions = {
                    TextButton(
                        { confirmClear = true }, enabled = collage.slots.any { it != null },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text("Clear all") }
                    IconButton(onPages) { Icon(painterResource(R.drawable.ic_pages), "Pages") }
                    IconButton(onSettings) { Icon(painterResource(R.drawable.ic_settings), "Settings") }
                },
                expandedHeight = 48.dp,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { insets ->
        Column(
            // White continues behind the navigation bar, below the controls.
            Modifier.background(MaterialTheme.colorScheme.surface).padding(insets).fillMaxSize(),
        ) {
            Box(
                Modifier.weight(1f).fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(16.dp),
                Alignment.Center,
            ) {
                Canvas(
                    Modifier
                        .aspectRatio(
                            template.sheetWidth / template.sheetHeight,
                            matchHeightConstraintsFirst = template.sheetHeight > template.sheetWidth,
                        )
                        .shadow(2.dp)
                        .semantics { contentDescription = "Sheet preview. Tap a card to add a photo, or to edit its photo, date or text." }
                        .pointerInput(template) {
                            detectTapGestures { p ->
                                val ppi = size.width / template.sheetWidth
                                val (slot, part) = vm.collage.hit(p.x / ppi, p.y / ppi) ?: return@detectTapGestures
                                if (vm.collage.slots[slot] != null) onEdit(slot, part)
                                else {
                                    targetSlot = slot
                                    pickOne()
                                }
                            }
                        },
                ) {
                    drawIntoCanvas {
                        vm.renderer.drawSheet(it.nativeCanvas, collage, size.width / template.sheetWidth, true, { b -> vm.backgrounds[b.file] }) { p -> vm.previews[p.id] }
                    }
                }
            }
            Column(Modifier.padding(16.dp, 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    AccentTheme(Accent.Amber) {
                        Choice(
                            Paper.entries.map { it.label }, collage.paper.ordinal, Modifier.weight(4f),
                            spoken = Paper.entries.map { "${it.label} paper" },
                        ) { vm.setPaper(Paper.entries[it]) }
                    }
                    Text(
                        if (emptyCount > 0) "Tap + to add a photo" else "Tap a photo, its date or its text to edit it",
                        Modifier.weight(7f), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Choice(
                        counts.map(Int::toString), counts.indexOf(collage.count), Modifier.weight(4f),
                        spoken = counts.map { if (it == 1) "1 photo" else "$it photos" },
                    ) { vm.setCount(counts[it]) }
                    AccentTheme(Accent.Green) {
                        Choice(
                            ORIENTATIONS, orientationIndex(collage.commonPortrait), Modifier.weight(7f),
                            spoken = ORIENTATIONS.map { "All photos ${it.lowercase()}" },
                        ) { vm.setAllPortrait(it == 0) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(pickMany, Modifier.weight(1f), enabled = emptyCount > 0) { Text("Add photos") }
                    Button(
                        { if (emptyCount > 0) confirmEmpty = true else vm.export() },
                        Modifier.weight(1f), enabled = emptyCount < collage.count,
                    ) { Text("Export") }
                }
            }
        }
    }

    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Clear everything?") },
        text = { Text("All photos, with their text, dates and filter settings, will be removed from this page, also in your kept pages. To keep them, choose New page in Pages instead.") },
        confirmButton = {
            TextButton(
                { confirmClear = false; vm.clearAll() },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text("Clear all") }
        },
        dismissButton = { TextButton({ confirmClear = false }) { Text("Cancel") } },
    )
    if (confirmEmpty) AlertDialog(
        onDismissRequest = { confirmEmpty = false },
        title = { Text("Export with empty spaces?") },
        text = { Text("$emptyCount of ${collage.count} cards have no photo and will print blank.") },
        confirmButton = { TextButton({ confirmEmpty = false; vm.export() }) { Text("Export anyway") } },
        dismissButton = { TextButton({ confirmEmpty = false }) { Text("Cancel") } },
    )
}

internal val ORIENTATIONS = listOf("Portrait", "Landscape")

/** Position in [ORIENTATIONS], or -1 for a mix of both. */
internal fun orientationIndex(portrait: Boolean?) = when (portrait) { true -> 0; false -> 1; null -> -1 }

@Composable
internal fun Choice(
    options: List<String>, selected: Int, modifier: Modifier, spoken: List<String> = options, onSelect: (Int) -> Unit,
) {
    SingleChoiceSegmentedButtonRow(modifier) {
        options.forEachIndexed { i, label ->
            SegmentedButton(
                i == selected, { onSelect(i) }, SegmentedButtonDefaults.itemShape(i, options.size),
                Modifier.semantics { contentDescription = spoken[i] }, icon = {},
            ) { Text(label, maxLines = 1) }
        }
    }
}

@Composable
private fun BusyOverlay(label: String) {
    Box(
        Modifier.fillMaxSize().background(Color(0x66000000))
            .clickable(remember { MutableInteractionSource() }, indication = null) {},
        Alignment.Center,
    ) {
        Surface(shape = MaterialTheme.shapes.large, shadowElevation = 6.dp) {
            Column(
                Modifier.padding(24.dp, 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator()
                Text(label)
            }
        }
    }
}

@Composable
private fun ExportedDialog(uri: Uri, sheet: Template, onClose: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Picture saved") },
        text = { Text("It is in your gallery, in Pictures/PhotoPrint, sized for ${sheet.paper.label} paper.") },
        confirmButton = { TextButton({ onClose(); context.print(uri, sheet) }) { Text("Print") } },
        dismissButton = {
            Row {
                TextButton(onClose) { Text("Done") }
                TextButton({ onClose(); context.share(uri) }) { Text("Share") }
            }
        },
    )
}

private fun Context.share(uri: Uri) {
    val send = Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        startActivity(Intent.createChooser(send, null))
    } catch (_: ActivityNotFoundException) {
    }
}

private fun Context.print(uri: Uri, sheet: Template) {
    val landscape = sheet.sheetWidth > sheet.sheetHeight
    if (sheet.paper == Paper.A4) return printA4(uri, landscape)
    PrintHelper(this).apply {
        scaleMode = PrintHelper.SCALE_MODE_FILL
        orientation = if (landscape) PrintHelper.ORIENTATION_LANDSCAPE else PrintHelper.ORIENTATION_PORTRAIT
    }.printBitmap("Photo Print 4x6", uri)
}
