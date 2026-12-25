package com.github.forgetaboutitapp.forgetaboutit

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.github.forgetaboutitapp.forgetaboutit.ui.theme.ForgetAboutItTheme
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URL

@OptIn(ExperimentalMaterial3Api::class)
class SettingsActivity : ComponentActivity() {
    private val database by lazy { QuestionDatabase.getInstance(applicationContext) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val preferences = getSharedPreferences(SETTINGS_PREFERENCES, MODE_PRIVATE)
            var themeMode by remember { mutableStateOf(readThemeMode()) }
            var includeDebug by remember {
                mutableStateOf(preferences.getBoolean(INCLUDE_DEBUG_EDITIONS_KEY, false))
            }
            var schedulers by remember { mutableStateOf<List<SchedulerInfo>>(emptyList()) }
            LaunchedEffect(Unit) {
                schedulers = withContext(Dispatchers.IO) { database.getSchedulerInfos() }
            }

            ForgetAboutItTheme(
                darkTheme = when (themeMode) {
                    ThemeMode.SYSTEM -> androidx.compose.foundation.isSystemInDarkTheme()
                    ThemeMode.LIGHT -> false
                    ThemeMode.DARK -> true
                },
                dynamicColor = themeMode == ThemeMode.SYSTEM
            ) {
                SettingsScreen(
                    themeMode = themeMode,
                    onThemeModeChange = {
                        themeMode = it
                        preferences.edit().putString(THEME_MODE_KEY, it.name).apply()
                    },
                    includeDebugEditions = includeDebug,
                    onIncludeDebugEditionsChange = {
                        includeDebug = it
                        preferences.edit().putBoolean(INCLUDE_DEBUG_EDITIONS_KEY, it).apply()
                    },
                    schedulers = schedulers,
                    onAddScheduler = { enteredUrl ->
                        installScheduler(enteredUrl, includeDebug) { indexUrl, downloaded ->
                            withContext(Dispatchers.IO) {
                                database.saveScheduler(indexUrl, downloaded)
                            }
                        }
                        schedulers = withContext(Dispatchers.IO) { database.getSchedulerInfos() }
                    },
                    onLoadVersions = { indexUrl ->
                        val url = URL(indexUrl)
                        withContext(Dispatchers.IO) {
                            schedulerEditions(downloadScheduler(url), includeDebug)
                        }.also { require(it.isNotEmpty()) { "No matching versions found." } }
                    },
                    onChangeVersion = { indexUrl, versionId ->
                        installScheduler(indexUrl, includeDebug, versionId) { canonicalUrl, downloaded ->
                            withContext(Dispatchers.IO) {
                                database.saveScheduler(canonicalUrl, downloaded)
                            }
                        }
                        schedulers = withContext(Dispatchers.IO) { database.getSchedulerInfos() }
                    },
                    onSelectScheduler = { sourceId ->
                        withContext(Dispatchers.IO) { database.selectScheduler(sourceId) }
                        schedulers = withContext(Dispatchers.IO) { database.getSchedulerInfos() }
                    },
                    onDeleteScheduler = { sourceId ->
                        withContext(Dispatchers.IO) { database.deleteScheduler(sourceId) }
                        schedulers = withContext(Dispatchers.IO) { database.getSchedulerInfos() }
                    }
                )
            }
        }
    }

    private fun readThemeMode(): ThemeMode = getSharedPreferences(
        SETTINGS_PREFERENCES,
        MODE_PRIVATE
    ).getString(THEME_MODE_KEY, ThemeMode.SYSTEM.name)
        ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
        ?: ThemeMode.SYSTEM

    companion object {
        private const val INCLUDE_DEBUG_EDITIONS_KEY = "include_debug_editions"
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun SettingsScreen(
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    includeDebugEditions: Boolean,
    onIncludeDebugEditionsChange: (Boolean) -> Unit,
    schedulers: List<SchedulerInfo>,
    onAddScheduler: suspend (String) -> Unit,
    onLoadVersions: suspend (String) -> List<SchedulerEdition>,
    onChangeVersion: suspend (String, Long) -> Unit,
    onSelectScheduler: suspend (Long) -> Unit,
    onDeleteScheduler: suspend (Long) -> Unit
) {
    var url by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<SchedulerInfo?>(null) }
    var choosingVersionFor by remember { mutableStateOf<SchedulerInfo?>(null) }
    var versionOptions by remember { mutableStateOf<List<SchedulerEdition>>(emptyList()) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val qrScanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        val contents = result.contents
        if (contents.isNullOrBlank()) {
            message = "QR scan cancelled or contained no text."
        } else {
            url = contents
            message = null
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Theme", style = MaterialTheme.typography.titleMedium)
            ThemeMode.entries.forEach { option ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = themeMode == option,
                        onClick = { onThemeModeChange(option) }
                    )
                    Text(option.label)
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Include non-release editions", modifier = Modifier.weight(1f))
                Switch(
                    checked = includeDebugEditions,
                    onCheckedChange = onIncludeDebugEditionsChange
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Text("Scheduler", style = MaterialTheme.typography.titleLarge)
            Text("Installed schedulers (choose one to use)")
            if (schedulers.isEmpty()) {
                Text("No scheduler installed")
            } else {
                schedulers.forEach { scheduler ->
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = scheduler.isActive,
                                onClick = {
                                    scope.launch {
                                        try {
                                            onSelectScheduler(scheduler.sourceId)
                                        } catch (error: Exception) {
                                            message = error.localizedMessage ?: "Unable to select scheduler."
                                        }
                                    }
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(scheduler.name, style = MaterialTheme.typography.titleMedium)
                                Text("Version ${scheduler.version}")
                                Text(scheduler.indexUrl, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        busy = true
                                        try {
                                            versionOptions = onLoadVersions(scheduler.indexUrl)
                                            choosingVersionFor = scheduler
                                        } catch (error: Exception) {
                                            message = error.localizedMessage ?: "Unable to load versions."
                                        } finally {
                                            busy = false
                                        }
                                    }
                                },
                                enabled = !busy
                            ) { Text("Choose version") }
                            TextButton(
                                onClick = { confirmDelete = scheduler },
                                enabled = !busy
                            ) { Text("Delete") }
                        }
                    }
                    HorizontalDivider()
                }
            }

            OutlinedTextField(
                value = url,
                onValueChange = { url = it; message = null },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Scheduler index URL") },
                placeholder = { Text("https://example.com/index.json") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                singleLine = true,
                enabled = !busy
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        scope.launch {
                            busy = true
                            message = null
                            try {
                                onAddScheduler(url)
                                url = ""
                                message = "Scheduler added."
                            } catch (error: Exception) {
                                message = error.localizedMessage ?: "Unable to add scheduler."
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled = !busy && url.isNotBlank()
                ) { Text(if (busy) "Downloading…" else "Add scheduler") }
                OutlinedButton(
                    onClick = {
                        qrScanner.launch(
                            ScanOptions().apply {
                                setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                setPrompt("Scan the scheduler URL QR code")
                                setBeepEnabled(false)
                                setBarcodeImageEnabled(false)
                            }
                        )
                    },
                    enabled = !busy
                ) { Text("Scan QR code") }
            }
            message?.let {
                Text(
                    it,
                    color = if (it.contains("added") || it.contains("deleted") || it.contains("updated")) {
                        MaterialTheme.colorScheme.primary
                    }
                    else MaterialTheme.colorScheme.error
                )
            }
        }
    }

    confirmDelete?.let { scheduler ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete scheduler?") },
            text = { Text("${scheduler.name} will be removed from this device.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = null
                        scope.launch {
                            busy = true
                            try {
                                onDeleteScheduler(scheduler.sourceId)
                                message = "Scheduler deleted."
                            } catch (error: Exception) {
                                message = error.localizedMessage ?: "Unable to delete scheduler."
                            } finally {
                                busy = false
                            }
                        }
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text("Cancel") }
            }
        )
    }

    choosingVersionFor?.let { scheduler ->
        AlertDialog(
            onDismissRequest = { choosingVersionFor = null },
            title = { Text("Choose a version") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    versionOptions.forEach { edition ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "${edition.version}${if (edition.release) " (release)" else " (non-release)"}" +
                                        if (edition.id == scheduler.versionId) " — selected" else ""
                                )
                            },
                            onClick = {
                                choosingVersionFor = null
                                scope.launch {
                                    busy = true
                                    try {
                                        onChangeVersion(scheduler.indexUrl, edition.id)
                                        message = "Scheduler version updated."
                                    } catch (error: Exception) {
                                        message = error.localizedMessage ?: "Unable to change version."
                                    } finally {
                                        busy = false
                                    }
                                }
                            }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { choosingVersionFor = null }) { Text("Cancel") }
            }
        )
    }
}

private suspend fun SettingsActivity.installScheduler(
    enteredUrl: String,
    includeDebugEditions: Boolean,
    versionId: Long? = null,
    save: suspend (String, Scheduler) -> Unit
) {
    val indexUrl = URL(enteredUrl.trim())
    require(indexUrl.protocol == "https" || indexUrl.protocol == "http") {
        "Enter a valid HTTP or HTTPS URL."
    }
    val downloaded = withContext(Dispatchers.IO) {
        val index = downloadScheduler(indexUrl)
        val parsed = parseScheduler(index, includeDebugEditions, versionId)
        parsed.copy(data = downloadSchedulerFile(parsed.filename, indexUrl))
    }
    save(indexUrl.toExternalForm(), downloaded)
}

private val ThemeMode.label: String
    get() = when (this) {
        ThemeMode.SYSTEM -> "System default"
        ThemeMode.LIGHT -> "Light"
        ThemeMode.DARK -> "Dark"
    }
