package com.chrisclark.plexbook

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import com.chrisclark.plexbook.domain.model.LocalImportType
import com.chrisclark.plexbook.domain.util.DownloadCoordinator
import com.chrisclark.plexbook.platform.AudioPlayerController
import com.chrisclark.plexbook.ui.PlexBookApp
import com.chrisclark.plexbook.ui.adaptive.AdaptiveLayoutInfo
import com.chrisclark.plexbook.ui.adaptive.FoldPosture
import com.chrisclark.plexbook.ui.library.LibraryViewModel
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.compose.viewmodel.koinViewModel

class MainActivity : ComponentActivity() {

    private val audioPlayerController: AudioPlayerController by inject()
    private val downloadCoordinator: DownloadCoordinator by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val libraryViewModel: LibraryViewModel = koinViewModel()
            var pendingLocalImportType by remember { mutableStateOf(LocalImportType.AUDIOBOOK) }

            val filePickerLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenMultipleDocuments()
            ) { uris ->
                if (uris.isNotEmpty()) {
                    libraryViewModel.importLocalFiles(
                        uris = uris.map { it.toString() },
                        importType = pendingLocalImportType
                    )
                }
            }

            val folderPickerLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree()
            ) { treeUri ->
                if (treeUri != null) {
                    libraryViewModel.importLocalFolder(
                        treeUri = treeUri.toString(),
                        importType = pendingLocalImportType
                    )
                }
            }

            val opmlPickerLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri != null) {
                    libraryViewModel.importPodcastOpmlFromUri(uri.toString())
                }
            }

            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { _ -> }

            fun requestNotificationPermissionIfNeeded() {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val granted = ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!granted) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }

            LaunchedEffect(Unit) {
                if (downloadCoordinator.isBackgroundDownloadsEnabled) {
                    requestNotificationPermissionIfNeeded()
                }
            }

            FoldableLayoutHost { layoutInfo ->
                PlexBookApp(
                    layoutInfo = layoutInfo,
                    onPickLocalFiles = { importType ->
                        pendingLocalImportType = importType
                        filePickerLauncher.launch(arrayOf("audio/*"))
                    },
                    onPickLocalFolder = { importType ->
                        pendingLocalImportType = importType
                        folderPickerLauncher.launch(null)
                    },
                    onPickOpmlFile = {
                        opmlPickerLauncher.launch(
                            arrayOf(
                                "text/xml",
                                "application/xml",
                                "text/x-opml",
                                "application/octet-stream",
                                "text/plain",
                                "*/*"
                            )
                        )
                    },
                    onThemeChanged = { isDark ->
                        val style = if (isDark) {
                            SystemBarStyle.dark(Color.TRANSPARENT)
                        } else {
                            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                        }
                        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                    },
                    onRequestNotificationPermission = { requestNotificationPermissionIfNeeded() },
                    backHandler = { enabled, onBack ->
                        BackHandler(enabled = enabled, onBack = onBack)
                    }
                )
            }
        }
    }

    @Composable
    private fun FoldableLayoutHost(
        content: @Composable (AdaptiveLayoutInfo) -> Unit
    ) {
        var foldingFeature by remember { mutableStateOf<FoldingFeature?>(null) }
        LaunchedEffect(this) {
            WindowInfoTracker.getOrCreate(this@MainActivity)
                .windowLayoutInfo(this@MainActivity)
                .collect { info ->
                    foldingFeature = info.displayFeatures
                        .filterIsInstance<FoldingFeature>()
                        .firstOrNull()
                }
        }

        val density = LocalDensity.current
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val widthDp = maxWidth.value.toInt()
            val heightDp = maxHeight.value.toInt()
            val feature = foldingFeature
            val posture = when {
                feature == null -> FoldPosture.FLAT
                feature.state == FoldingFeature.State.HALF_OPENED &&
                    feature.orientation == FoldingFeature.Orientation.HORIZONTAL -> FoldPosture.TABLETOP
                feature.state == FoldingFeature.State.HALF_OPENED &&
                    feature.orientation == FoldingFeature.Orientation.VERTICAL -> FoldPosture.BOOK
                feature.isSeparating &&
                    feature.orientation == FoldingFeature.Orientation.VERTICAL -> FoldPosture.BOOK
                feature.isSeparating &&
                    feature.orientation == FoldingFeature.Orientation.HORIZONTAL -> FoldPosture.TABLETOP
                else -> FoldPosture.FLAT
            }
            val hingePx = feature?.bounds?.let { b ->
                if (feature.orientation == FoldingFeature.Orientation.HORIZONTAL) b.height() else b.width()
            } ?: 0
            val hingeDp = with(density) { hingePx.toDp().value.toInt() }

            val layoutInfo = AdaptiveLayoutInfo(
                widthDp = widthDp,
                heightDp = heightDp,
                posture = posture,
                hingeSizeDp = hingeDp
            )
            content(layoutInfo)
        }
    }

    override fun onStart() {
        super.onStart()
        lifecycleScope.launch {
            downloadCoordinator.setAppInForeground(true)
        }
    }

    override fun onPause() {
        audioPlayerController.persistCurrentPositionNow()
        super.onPause()
    }

    override fun onStop() {
        lifecycleScope.launch {
            downloadCoordinator.setAppInForeground(false)
        }
        super.onStop()
    }
}
