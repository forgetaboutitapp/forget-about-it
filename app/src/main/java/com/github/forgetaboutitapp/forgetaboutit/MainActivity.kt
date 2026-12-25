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
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.github.forgetaboutitapp.forgetaboutit.ui.theme.ForgetAboutItTheme

@OptIn(ExperimentalMaterial3Api::class)
class MainActivity : ComponentActivity() {
    private var themeMode by mutableStateOf(ThemeMode.SYSTEM)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        themeMode = readThemeMode()

        setContent {
            var menuExpanded by remember { mutableStateOf(false) }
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
                                                startActivity(Intent(this@MainActivity, SettingsActivity::class.java))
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
            }
        }
    }

    override fun onResume() {
        super.onResume()
        themeMode = readThemeMode()
    }

    private fun readThemeMode(): ThemeMode = getSharedPreferences(
        SETTINGS_PREFERENCES,
        MODE_PRIVATE
    ).getString(THEME_MODE_KEY, ThemeMode.SYSTEM.name)
        ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
        ?: ThemeMode.SYSTEM
}

internal enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

internal const val SETTINGS_PREFERENCES = "app_settings"
internal const val THEME_MODE_KEY = "theme_mode"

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
