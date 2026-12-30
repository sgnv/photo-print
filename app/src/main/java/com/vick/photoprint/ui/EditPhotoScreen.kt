package com.vick.photoprint.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vick.photoprint.lut.searchFilters
import com.vick.photoprint.model.BorderStyle
import com.vick.photoprint.model.CardPart
import com.vick.photoprint.model.Crop
import com.vick.photoprint.model.DateStyle
import com.vick.photoprint.model.PhotoItem
import com.vick.photoprint.render.CropMath
import com.vick.photoprint.render.FilmDate

private const val DAY_MS = 86_400_000L

private val TABS = listOf("Crop" to Accent.Blue, "Filter" to Accent.Green, "Date" to Accent.Amber, "Text" to Accent.Red, "Border" to Accent.Blue)

private fun tabOf(part: CardPart) = when (part) { CardPart.PHOTO -> 0; CardPart.DATE -> 2; CardPart.TEXT -> 3 }

/** @param part what was tapped on the sheet: decides the tab to start on. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditPhotoScreen(
    vm: CollageViewModel, slot: Int, photo: PhotoItem, part: CardPart, snackbar: SnackbarHostState, onDone: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(tabOf(part)) }
    // Set by tapping the text itself, not by choosing its tab, and used once.
    var focusText by rememberSaveable { mutableStateOf(part == CardPart.TEXT) }
    BackHandler(onBack = onDone)
    val edit: ((PhotoItem) -> PhotoItem) -> Unit = { vm.edit(slot, it) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Photo ${slot + 1}") },
                actions = { TextButton(onDone) { Text("Done") } },
                expandedHeight = 48.dp,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { insets ->
        Column(
            // White continues behind the navigation bar, below the controls.
            Modifier.background(MaterialTheme.colorScheme.surface)
                .padding(insets).consumeWindowInsets(insets).imePadding().fillMaxSize(),
        ) {
            CardPreview(
                vm, photo, tab == 0, edit,
                onTap = {
                    if (it != CardPart.PHOTO) tab = tabOf(it)
                    focusText = it == CardPart.TEXT
                },
                Modifier.weight(1f).fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(16.dp),
            )
            AccentTheme(TABS[tab].second) {
                PrimaryTabRow(tab) {
                    TABS.forEachIndexed { i, (label, accent) ->
                        Tab(
                            tab == i, { tab = i },
                            text = { Text(label, fontWeight = if (tab == i) FontWeight.Bold else FontWeight.Medium) },
                            selectedContentColor = accent.strong, unselectedContentColor = accent.strong,
                        )
                    }
                }
                Column(
                    Modifier.fillMaxWidth().height(
                        when {
                            tab == 0 -> 260.dp
                            tab == 1 && vm.lutIds.isNotEmpty() -> 308.dp
                            tab == 2 -> 236.dp
                            tab == 4 && photo.background != null -> 308.dp
                            else -> 204.dp
                        },
                    )
                        .verticalScroll(rememberScrollState()).padding(vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    when (tab) {
                        0 -> CropTab(vm, slot, photo, edit, onDone)
                        1 -> FilterTab(vm, photo, edit)
                        2 -> DateTab(vm, photo, edit)
                        3 -> TextTab(vm, slot, photo, edit, focusText) { focusText = false }
                        4 -> BorderTab(vm, slot, photo, edit)
                    }
                }
            }
        }
    }
}

/** One card, drawn by the same renderer as the export. */
@Composable
private fun CardPreview(
    vm: CollageViewModel, photo: PhotoItem, canCrop: Boolean, edit: ((PhotoItem) -> PhotoItem) -> Unit,
    onTap: (CardPart) -> Unit, modifier: Modifier,
) {
    val t = vm.collage.cardTemplate(photo)
    val aspect = t.cardWidth / t.cardHeight
    Box(modifier, Alignment.Center) {
        Canvas(
            Modifier.aspectRatio(aspect, matchHeightConstraintsFirst = aspect < 1f)
                .shadow(2.dp)
                .semantics { contentDescription = "Card preview" }
                .pointerInput(photo.id, t, photo.dateStyle, photo.borderStyle) {
                    detectTapGestures { p ->
                        val ppi = size.width / t.cardWidth
                        onTap(t.partAt(p.x / ppi, p.y / ppi, photo.dateStyle, photo.borderStyle))
                    }
                }
                .pointerInput(photo.id, t, canCrop, photo.borderStyle) {
                    if (!canCrop) return@pointerInput
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        val ppi = size.width / t.cardWidth
                        val f = t.frame(photo.borderStyle)
                        edit {
                            it.copy(
                                crop = CropMath.transform(
                                    it.crop, it.rotatedWidth.toFloat(), it.rotatedHeight.toFloat(), f.aspect,
                                    pan.x / (f.width * ppi), pan.y / (f.height * ppi), zoom,
                                    (centroid.x / ppi - f.left) / f.width, (centroid.y / ppi - f.top) / f.height,
                                ),
                            )
                        }
                    }
                },
        ) {
            drawIntoCanvas {
                vm.renderer.drawCard(it.nativeCanvas, t, photo, size.width / t.cardWidth, true, vm.previews[photo.id], background = photo.background?.let { b -> vm.backgrounds[b.file] })
            }
        }
    }
}

private val side = Modifier.padding(horizontal = 16.dp)

@Composable
private fun CropTab(
    vm: CollageViewModel, slot: Int, photo: PhotoItem, edit: ((PhotoItem) -> PhotoItem) -> Unit, onDone: () -> Unit,
) {
    val aspect = vm.collage.cardTemplate(photo).frame(photo.borderStyle).aspect
    val replace = rememberPhotoPicker(vm, multiple = false) { vm.setPhoto(slot, it.first()) }
    AccentTheme(Accent.Green) {
        Choice(ORIENTATIONS, orientationIndex(photo.portrait), side.fillMaxWidth()) { i -> edit { it.copy(portrait = i == 0) } }
    }
    Hint("Pinch to zoom, drag to move")
    LabeledSlider("Zoom", photo.crop.zoom, 1f..CropMath.MAX_ZOOM, "%.1f×".format(photo.crop.zoom)) { z ->
        edit {
            it.copy(
                crop = CropMath.transform(
                    it.crop, it.rotatedWidth.toFloat(), it.rotatedHeight.toFloat(), aspect, 0f, 0f, z / it.crop.zoom,
                ),
            )
        }
    }
    Row(side.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        FilledTonalButton({ edit { it.copy(quarterTurns = (it.quarterTurns + 1) % 4, crop = Crop()) } }, Modifier.weight(1f)) { Text("Rotate") }
        FilledTonalButton({ edit { it.copy(quarterTurns = 0, crop = Crop()) } }, Modifier.weight(1f)) { Text("Reset") }
    }
    Row(side.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        TextButton(replace, Modifier.weight(1f)) { Text("Replace photo") }
        TextButton({ onDone(); vm.remove(slot) }, Modifier.weight(1f), colors = dangerColors()) { Text("Remove photo") }
    }
}

@Composable
private fun FilterTab(vm: CollageViewModel, photo: PhotoItem, edit: ((PhotoItem) -> PhotoItem) -> Unit) {
    // Phones label .cube files inconsistently, so any file can be picked; the importer checks it.
    val import = rememberLauncherForActivityResult(OpenDocument()) { uri -> uri?.let(vm::importLuts) }
    var confirmDelete by remember { mutableStateOf<String?>(null) }

    var query by rememberSaveable { mutableStateOf("") }

    if (vm.lutIds.isEmpty()) {
        Hint("No filters yet. Import a .cube file, or a .zip of them.")
        OutlinedButton({ import.launch(arrayOf("*/*")) }, side.fillMaxWidth()) { Text("Import filters") }
    } else {
        val found = remember(vm.lutIds, query) { searchFilters(vm.lutIds, query) }
        val list = rememberLazyListState()
        LaunchedEffect(query) { list.scrollToItem(0) }
        Row(side.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            OutlinedTextField(
                query, { query = it }, Modifier.weight(1f), placeholder = { Text("Search filters") }, singleLine = true,
                trailingIcon = if (query.isEmpty()) null else {
                    { IconButton({ query = "" }, Modifier.semantics { contentDescription = "Clear search" }) { Text("✕") } }
                },
            )
            OutlinedButton({ import.launch(arrayOf("*/*")) }) { Text("Import") }
        }
        LazyRow(
            state = list,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "") { FilterTile(vm, photo, null, photo.lutId == null) { edit { it.copy(lutId = null) } } }
            items(found, key = { it }) { id ->
                FilterTile(vm, photo, id, photo.lutId == id) { edit { it.copy(lutId = id) } }
            }
        }
        if (found.isEmpty()) Hint("No filter matches \"${query.trim()}\".")
        if (photo.lutId != null) LabeledSlider(
            "Strength", photo.lutStrength, 0f..1f, "${(photo.lutStrength * 100).toInt()}%",
        ) { v -> edit { it.copy(lutStrength = v) } }
    }
    val all = vm.collage.visibleSlots.filterNotNull()
    Row(side.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        if (all.size > 1 && (vm.lutIds.isNotEmpty() || photo.lutId != null)) OutlinedButton(
            { vm.applyFilterToAll(photo) }, Modifier.weight(1f),
            enabled = all.any { it.lutId != photo.lutId || (it.lutId != null && it.lutStrength != photo.lutStrength) },
        ) { Text("Apply to all") }
        photo.lutId?.let { id -> TextButton({ confirmDelete = id }, Modifier.weight(1f), colors = dangerColors()) { Text("Delete filter") } }
    }
    confirmDelete?.let { id ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete this filter?") },
            text = { Text("\"${id.removeSuffix(".cube")}\" will be removed from the app and from every photo using it.") },
            confirmButton = { TextButton({ confirmDelete = null; vm.deleteLut(id) }, colors = dangerColors()) { Text("Delete") } },
            dismissButton = { TextButton({ confirmDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun FilterTile(vm: CollageViewModel, photo: PhotoItem, lutId: String?, selected: Boolean, onClick: () -> Unit) {
    val image by produceState<Bitmap?>(null, photo.file, lutId) { value = vm.thumbnail(photo, lutId) }
    Tile(selected, onClick) {
        Column(Modifier.width(96.dp)) {
            Box(Modifier.size(96.dp, 76.dp).clipToBounds(), Alignment.Center) {
                image?.let {
                    Image(
                        it.asImageBitmap(), null,
                        // Square and centred, so it still covers the box after a quarter turn.
                        Modifier.requiredSize(96.dp).rotate(90f * photo.quarterTurns), contentScale = ContentScale.Crop,
                    )
                }
            }
            Text(
                lutId?.removeSuffix(".cube") ?: "None", Modifier.padding(6.dp, 4.dp),
                style = MaterialTheme.typography.labelSmall, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateTab(vm: CollageViewModel, photo: PhotoItem, edit: ((PhotoItem) -> PhotoItem) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    val dateText: (Long) -> String = if (photo.dateStyle == DateStyle.INK) FilmDate::inkText else FilmDate::text
    Choice(
        listOf("Off", "Film", "Ink"), photo.dateStyle.ordinal, side.fillMaxWidth(),
        spoken = listOf("No date", "Orange film date on the photo", "Black ink date below the photo"),
    ) { i -> edit { it.copy(dateStyle = DateStyle.entries[i]) } }
    if (photo.dateStyle == DateStyle.INK && photo.borderStyle != BorderStyle.TEXT) Hint("Hidden: the ink date needs the Text border")
    Row(side.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(
            dateText(photo.date), style = MaterialTheme.typography.headlineSmall,
            color = when (photo.dateStyle) {
                DateStyle.OFF -> MaterialTheme.colorScheme.outline
                DateStyle.FILM -> MaterialTheme.colorScheme.primary
                DateStyle.INK -> MaterialTheme.colorScheme.onSurface
            },
        )
        OutlinedButton({ picking = true }) { Text("Change date") }
    }
    if (photo.date != photo.fileDate) TextButton({ edit { it.copy(date = it.fileDate) } }, Modifier.padding(horizontal = 8.dp)) {
        Text("Use the photo's own date, ${dateText(photo.fileDate)}")
    }
    val all = vm.collage.visibleSlots.filterNotNull()
    if (all.size > 1) OutlinedButton(
        { vm.applyDateStyleToAll(photo) }, side.fillMaxWidth(), enabled = all.any { it.dateStyle != photo.dateStyle },
    ) { Text("Apply style to all") }
    if (picking) {
        val state = rememberDatePickerState(initialSelectedDateMillis = photo.date * DAY_MS)
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton({
                    picking = false
                    state.selectedDateMillis?.let { ms ->
                        edit {
                            it.copy(
                                date = Math.floorDiv(ms, DAY_MS),
                                dateStyle = if (it.dateStyle == DateStyle.OFF) DateStyle.FILM else it.dateStyle,
                            )
                        }
                    }
                }) { Text("Set date") }
            },
            dismissButton = { TextButton({ picking = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
}

@Composable
private fun TextTab(
    vm: CollageViewModel, slot: Int, photo: PhotoItem, edit: ((PhotoItem) -> PhotoItem) -> Unit,
    focus: Boolean, onFocused: () -> Unit,
) {
    val field = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(focus) {
        if (!focus) return@LaunchedEffect
        field.requestFocus()
        keyboard?.show()
        onFocused()
    }
    val import = rememberLauncherForActivityResult(OpenDocument()) { uri -> uri?.let { vm.importFont(slot, it) } }
    if (photo.borderStyle != BorderStyle.TEXT) Hint("Hidden: text needs the Text border")
    OutlinedTextField(
        photo.caption, { v -> edit { it.copy(caption = v.replace('\n', ' ').take(120)) } },
        side.fillMaxWidth().focusRequester(field), label = { Text("Caption under the photo") }, singleLine = true,
        trailingIcon = if (photo.caption.isEmpty()) null else {
            { IconButton({ edit { it.copy(caption = "") } }, Modifier.semantics { contentDescription = "Clear text" }) { Text("✕") } }
        },
    )
    LazyRow(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(vm.fontChoices, key = { it.id }) { font ->
            val family = remember(font.id) { FontFamily(vm.fontFace(font.id)) }
            Tile(photo.fontId == font.id, { edit { it.copy(fontId = font.id) } }) {
                Column(Modifier.padding(12.dp, 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Aa กขค", fontFamily = family, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    Text(font.name, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }
        item(key = "import") { Tile(false, { import.launch(arrayOf("*/*")) }) { Text("Import font", Modifier.padding(12.dp, 18.dp)) } }
    }
    LabeledSlider("Size", photo.textScale, 0.5f..1.5f, "${(photo.textScale * 100).toInt()}%") { v -> edit { it.copy(textScale = v) } }
}

@Composable
private fun BorderTab(vm: CollageViewModel, slot: Int, photo: PhotoItem, edit: ((PhotoItem) -> PhotoItem) -> Unit) {
    Choice(
        listOf("Text", "Even", "None"), photo.borderStyle.ordinal, side.fillMaxWidth(),
        spoken = listOf("Border with room for text", "Even border without text", "No border"),
    ) { i -> edit { it.copy(borderStyle = BorderStyle.entries[i]) } }
    Hint(
        when (photo.borderStyle) {
            BorderStyle.TEXT -> "Border with room for text below the photo"
            BorderStyle.EVEN -> "Same border on all sides. Text and ink date are hidden, not deleted."
            BorderStyle.NONE -> "The photo fills the card. Text, ink date and border image are hidden, not deleted."
        },
    )
    val pick = rememberPhotoPicker(vm, multiple = false) { vm.setBackground(slot, it.first()) }
    val image = photo.background
    if (photo.borderStyle != BorderStyle.NONE) {
        if (image != null) {
            Choice(
                listOf("Light", "Dark"), if (image.dark) 1 else 0, side.fillMaxWidth(),
                spoken = listOf("Fade the image to white, with dark text", "Fade the image to black, with white text"),
            ) { i -> edit { it.copy(background = it.background?.copy(dark = i == 1)) } }
            LabeledSlider("Dim", image.dim, 0f..1f, "${(image.dim * 100).toInt()}%") { v ->
                edit { it.copy(background = it.background?.copy(dim = v)) }
            }
        }
        Row(side.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(pick, Modifier.weight(1f)) { Text(if (image == null) "Border image" else "Change image") }
            if (image != null) TextButton({ edit { it.copy(background = null) } }, Modifier.weight(1f), colors = dangerColors()) { Text("Remove image") }
        }
    }
    val all = vm.collage.visibleSlots.filterNotNull()
    if (all.size > 1) OutlinedButton(
        { vm.applyBorderToAll(photo) }, side.fillMaxWidth(), enabled = all.any { it.borderStyle != photo.borderStyle || it.background != photo.background },
    ) { Text("Apply to all") }
}

@Composable
private fun Tile(selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) = Surface(
    selected, onClick, Modifier, shape = MaterialTheme.shapes.small,
    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
    border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    content = content,
)

/** For buttons that remove something. */
@Composable
private fun dangerColors() = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)

@Composable
private fun Hint(text: String) =
    Text(text, side, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, shown: String, onChange: (Float) -> Unit) {
    Row(side.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Text(label, Modifier.width(66.dp), style = MaterialTheme.typography.labelLarge)
        Slider(
            value, onChange, Modifier.weight(1f).semantics { contentDescription = label }, valueRange = range,
            // The pale accent alone is too faint for a track on white.
            colors = SliderDefaults.colors(inactiveTrackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)),
        )
        Text(shown, Modifier.width(44.dp), style = MaterialTheme.typography.labelMedium)
    }
}
