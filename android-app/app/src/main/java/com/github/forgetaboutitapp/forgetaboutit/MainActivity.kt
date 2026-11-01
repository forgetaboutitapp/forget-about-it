package com.github.forgetaboutitapp.forgetaboutit

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.forgetaboutitapp.forgetaboutit.ui.theme.ForgetAboutItTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
class MainActivity : ComponentActivity() {
    private val database by lazy { QuestionDatabase.getInstance(applicationContext) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            var menuExpanded by rememberSaveable { mutableStateOf(false) }
            var settingsOpen by rememberSaveable { mutableStateOf(false) }
            var themeMode by rememberSaveable { mutableStateOf(ThemeMode.SYSTEM) }
            val snackbarHostState = remember { SnackbarHostState() }
            val darkTheme = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            ForgetAboutItTheme(
                darkTheme = darkTheme,
                dynamicColor = themeMode == ThemeMode.SYSTEM
            ) {
                    Scaffold(
                        modifier = Modifier.fillMaxSize(),
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        topBar = {
                            TopAppBar(
                                title = { Text("Forget About It") },
                                actions = {
                                    IconButton(onClick = { menuExpanded = true }) {
                                        Icon(
                                            imageVector = Icons.Default.MoreVert,
                                            contentDescription = "More options"
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = menuExpanded,
                                        onDismissRequest = { menuExpanded = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Settings") },
                                            onClick = {
                                                menuExpanded = false
                                                settingsOpen = true
                                            }
                                        )
                                    }
                                }
                            )
                        }
                    ) { innerPadding ->
                        MainScreen(
                            onOpenQuestions = {
                                startActivity(Intent(this, QuestionListActivity::class.java))
                            },
                            modifier = Modifier.padding(innerPadding)
                        )
                    }
                    LaunchedEffect(Unit) {
                        val schedulerAvailable = withContext(Dispatchers.IO) { database.hasScheduler() }
                        if (!schedulerAvailable) {
                            val result = snackbarHostState.showSnackbar(
                                message = "No scheduler available",
                                actionLabel = "Download default"
                            )
                            if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) {
                                try {
                                    val scheduler = withContext(Dispatchers.IO) {
                                        parseScheduler(downloadScheduler())
                                    }
                                    withContext(Dispatchers.IO) { database.insertScheduler(scheduler) }
                                } catch (_: Exception) {
                                    snackbarHostState.showSnackbar("Unable to download scheduler")
                                }
                            }
                        }
                    }
            }

            if (settingsOpen) {
                SettingsDialog(
                    themeMode = themeMode,
                    onThemeModeChange = { themeMode = it },
                    onDismiss = { settingsOpen = false }
                )
            }
        }
    }
}

private enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

@Composable
private fun SettingsDialog(
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Settings") },
        text = {
            Column {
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
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done")
            }
        }
    )
}

private val ThemeMode.label: String
    get() = when (this) {
        ThemeMode.SYSTEM -> "System default"
        ThemeMode.LIGHT -> "Light"
        ThemeMode.DARK -> "Dark"
    }

@Composable
internal fun MainScreen(
    onOpenQuestions: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Main screen", style = MaterialTheme.typography.headlineMedium)
        Text(
            text = "This app runs locally.",
            modifier = Modifier.padding(top = 8.dp)
        )
        androidx.compose.material3.Button(
            onClick = onOpenQuestions,
            modifier = Modifier.padding(top = 16.dp)
        ) {
            Text("Questions")
        }
    }
}
