package com.vick.photoprint.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: CollageViewModel, onDone: () -> Unit) {
    var choosingApp by rememberSaveable { mutableStateOf(false) }
    BackHandler(onBack = onDone)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                actions = { TextButton(onDone) { Text("Done") } },
                expandedHeight = 48.dp,
            )
        },
    ) { insets ->
        Column(
            Modifier.background(MaterialTheme.colorScheme.surface).padding(insets).fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            Setting("Choose photos from", vm.photoApp?.label ?: "Ask the next time") { choosingApp = true }
        }
    }
    if (choosingApp) PhotoAppSheet(vm, null, onDismiss = { choosingApp = false }) {
        choosingApp = false
        vm.choosePhotoApp(it)
    }
}

/** One line of the settings page: a name with its current value below. */
@Composable
private fun Setting(name: String, value: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp, 12.dp)) {
        Text(name, style = MaterialTheme.typography.bodyLarge)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
