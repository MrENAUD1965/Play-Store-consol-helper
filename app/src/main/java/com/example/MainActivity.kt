package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesomeMosaic
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.AutoAwesomeMosaic
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.screens.BatchStudioScreen
import com.example.ui.screens.IconLabScreen
import com.example.ui.screens.PhotoEditorScreen
import com.example.ui.screens.StudioHomeScreen
import com.example.ui.theme.PlayCanvasTheme
import com.example.viewmodel.StudioViewModel

enum class StudioDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    STUDIO("studio", "Studio", Icons.Filled.AutoAwesomeMosaic, Icons.Outlined.AutoAwesomeMosaic),
    EDITOR("editor", "Editor", Icons.Filled.Edit, Icons.Outlined.Edit),
    ICON_LAB("icon_lab", "Icon Lab", Icons.Filled.Apps, Icons.Outlined.Apps),
    BATCH("batch", "Batch", Icons.Filled.Collections, Icons.Outlined.Collections)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: StudioViewModel = viewModel()
            val darkTheme by viewModel.darkTheme.collectAsStateWithLifecycle()
            PlayCanvasTheme(darkTheme = darkTheme) {
                PlayCanvasApp(viewModel = viewModel)
            }
        }
    }
}

@Composable
fun PlayCanvasApp(viewModel: StudioViewModel) {
    var currentDestination by rememberSaveable { mutableStateOf(StudioDestination.STUDIO) }
    val editorState by viewModel.editor.collectAsStateWithLifecycle()
    val iconLabState by viewModel.iconLab.collectAsStateWithLifecycle()
    val iconSource by viewModel.iconSourceBitmap.collectAsStateWithLifecycle()
    val iconPreview by viewModel.iconPreviewBitmap.collectAsStateWithLifecycle()
    val batchItems by viewModel.batchItems.collectAsStateWithLifecycle()
    val batchConfig by viewModel.batchConfig.collectAsStateWithLifecycle()
    val isBatchRunning by viewModel.isBatchRunning.collectAsStateWithLifecycle()
    val batchProgress by viewModel.batchProgress.collectAsStateWithLifecycle()
    val saveFolder by viewModel.saveFolder.collectAsStateWithLifecycle()
    val iconCompliance by viewModel.iconComplianceReport.collectAsStateWithLifecycle()
    val recentExports by viewModel.recentExports.collectAsStateWithLifecycle()
    val darkTheme by viewModel.darkTheme.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    if (currentDestination != StudioDestination.STUDIO) {
        BackHandler {
            currentDestination = StudioDestination.STUDIO
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useNavigationRail) {
                    NavigationBar {
                        StudioDestination.entries.forEach { dest ->
                            val selected = currentDestination == dest
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentDestination = dest },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag("nav_${dest.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavigationRail) {
                    NavigationRail {
                        StudioDestination.entries.forEach { dest ->
                            val selected = currentDestination == dest
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentDestination = dest },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag("nav_${dest.route}")
                            )
                        }
                    }
                }

                when (currentDestination) {
                    StudioDestination.STUDIO -> StudioHomeScreen(
                        darkTheme = darkTheme,
                        saveFolder = saveFolder,
                        recentExports = recentExports,
                        onToggleTheme = { viewModel.toggleTheme() },
                        onFolderSelected = { viewModel.setSaveFolder(it) },
                        onResetFolder = { viewModel.resetSaveFolder() },
                        onPickPhotoForPreset = { uri, preset ->
                            viewModel.loadUriSource(uri, preset)
                            currentDestination = StudioDestination.EDITOR
                        },
                        onOpenSampleInEditor = { resId, label, preset ->
                            viewModel.loadSampleSource(resId, label, preset)
                            currentDestination = StudioDestination.EDITOR
                        },
                        onOpenEditorPreset = { preset ->
                            viewModel.selectPreset(preset)
                            currentDestination = StudioDestination.EDITOR
                        },
                        onOpenIconLab = { currentDestination = StudioDestination.ICON_LAB },
                        onOpenBatchStudio = { currentDestination = StudioDestination.BATCH },
                        modifier = Modifier.fillMaxSize()
                    )

                    StudioDestination.EDITOR -> PhotoEditorScreen(
                        uiState = editorState,
                        saveFolder = saveFolder,
                        viewModel = viewModel,
                        onNavigateToIconLab = { currentDestination = StudioDestination.ICON_LAB },
                        modifier = Modifier.fillMaxSize()
                    )

                    StudioDestination.ICON_LAB -> IconLabScreen(
                        state = iconLabState,
                        sourceBitmap = iconSource,
                        previewBitmap = iconPreview,
                        complianceReport = iconCompliance,
                        saveFolder = saveFolder,
                        viewModel = viewModel,
                        modifier = Modifier.fillMaxSize()
                    )

                    StudioDestination.BATCH -> BatchStudioScreen(
                        items = batchItems,
                        config = batchConfig,
                        saveFolder = saveFolder,
                        isRunning = isBatchRunning,
                        progress = batchProgress,
                        viewModel = viewModel,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}
