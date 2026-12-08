package com.lotus.gitmobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lotus.gitmobile.AppModel
import com.lotus.gitmobile.BuildConfig

private enum class Tab(val label: String, val icon: String) {
    HOME("仓库", "⌂"),
    BROWSE("在线", "⑂"),
    ACCOUNTS("账号", "☺"),
    SETTINGS("设置", "⚙")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LotusApp(model: AppModel) {
    var tab by remember { mutableStateOf(Tab.HOME) }
    var openKey by remember { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(model.notice) {
        val message = model.notice
        if (message.isNotBlank()) {
            snackbar.showSnackbar(message)
            model.notice = ""
        }
    }

    val openProject = model.projects.firstOrNull { it.key == openKey }
    BackHandler(enabled = openProject != null && tab == Tab.HOME) { openKey = null }

    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("LotusGit", fontWeight = FontWeight.Bold)
                            Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                )
            },
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                NavigationBar {
                    Tab.entries.forEach { item ->
                        NavigationBarItem(
                            selected = tab == item,
                            onClick = { tab = item },
                            icon = { Text(item.icon) },
                            label = { Text(item.label) }
                        )
                    }
                }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                if (model.busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(
                        model.busyText,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                when (tab) {
                    Tab.HOME -> {
                        if (openProject != null) {
                            ProjectScreen(model, openProject, onClose = { openKey = null })
                        } else {
                            HomeTab(model, onOpen = { openKey = it.key }, onGoBrowse = { tab = Tab.BROWSE })
                        }
                    }
                    Tab.BROWSE -> BrowseTab(model, onOpenProject = { openKey = it.key; tab = Tab.HOME })
                    Tab.ACCOUNTS -> AccountsTab(model)
                    Tab.SETTINGS -> SettingsTab(model)
                }
            }
        }
    }
}
