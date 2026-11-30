package io.github.qwertyklave.readmc.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.qwertyklave.readmc.R
import io.github.qwertyklave.readmc.ReadMcApplication
import io.github.qwertyklave.readmc.core.designsystem.NocturneColors
import io.github.qwertyklave.readmc.core.designsystem.NocturneShapes
import io.github.qwertyklave.readmc.ui.audiobooks.AudiobooksHomeScreen
import io.github.qwertyklave.readmc.ui.audiobooks.AudiobooksViewModel
import io.github.qwertyklave.readmc.ui.audiobooks.FolderDetailScreen
import io.github.qwertyklave.readmc.ui.ebooks.EbookLibraryScreen
import io.github.qwertyklave.readmc.ui.ebooks.EbookReaderScreen
import io.github.qwertyklave.readmc.ui.ebooks.EbooksViewModel
import io.github.qwertyklave.readmc.ui.player.FullPlayerScreen
import io.github.qwertyklave.readmc.ui.player.MiniPlayerBar
import io.github.qwertyklave.readmc.ui.settings.NotificationPermissionSheet
import io.github.qwertyklave.readmc.ui.settings.PrivacySecurityScreen
import io.github.qwertyklave.readmc.ui.settings.SettingsScreen
import io.github.qwertyklave.readmc.ui.settings.SettingsViewModel

enum class TopLevelTab(
    val route: String,
    val labelResId: Int,
    val icon: ImageVector
) {
    Audiobooks("audiobooks", R.string.nav_audiobooks, Icons.Outlined.Headphones),
    Ebooks("ebooks", R.string.nav_ebooks, Icons.AutoMirrored.Outlined.MenuBook),
    Settings("settings", R.string.nav_settings, Icons.Outlined.Settings)
}

@Composable
fun ReadMcAppShell() {
    val context = LocalContext.current
    val container = (context.applicationContext as ReadMcApplication).container

    val audiobooksVm: AudiobooksViewModel = viewModel(
        factory = AudiobooksViewModel.Factory(
            audiobookRepository = container.audiobookRepository,
            preferencesRepository = container.userPreferencesRepository,
            uriManager = container.uriManager,
            coverCache = container.coverCache,
            playerController = container.playerController
        )
    )
    val ebooksVm: EbooksViewModel = viewModel(
        factory = EbooksViewModel.Factory(
            ebookRepository = container.ebookRepository,
            preferencesRepository = container.userPreferencesRepository,
            coverCache = container.coverCache
        )
    )
    val settingsVm: SettingsViewModel = viewModel(
        factory = SettingsViewModel.Factory(
            database = container.database,
            preferencesRepository = container.userPreferencesRepository,
            audiobookRepository = container.audiobookRepository,
            ebookRepository = container.ebookRepository,
            backupManager = container.libraryBackupManager,
            uriManager = container.uriManager,
            fileImporter = container.fileImporter,
            coverCache = container.coverCache
        )
    )

    val playerState by container.playerController.uiState.collectAsState()
    val prefs by audiobooksVm.userPreferences.collectAsState()
    val audioStatusMessage by audiobooksVm.statusMessage.collectAsState()
    val ebookStatusMessage by ebooksVm.statusMessage.collectAsState()
    val settingsStatusMessage by settingsVm.statusMessage.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    var showFullPlayer by remember { mutableStateOf(false) }
    var activeReaderEbookId by remember { mutableStateOf<Long?>(null) }
    var showRecoveryAlert by remember { mutableStateOf(container.migrationRecoveryNotice) }
    var showNotificationExplanation by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        audiobooksVm.markNotificationPromptShown()
    }

    LaunchedEffect(playerState.hasActiveMedia, prefs.notificationPromptShown) {
        if (playerState.hasActiveMedia &&
            !prefs.notificationPromptShown &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        ) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                showNotificationExplanation = true
            } else {
                audiobooksVm.markNotificationPromptShown()
            }
        }
    }

    LaunchedEffect(audioStatusMessage) {
        val msg = audioStatusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        audiobooksVm.clearStatusMessage()
    }
    LaunchedEffect(ebookStatusMessage) {
        val msg = ebookStatusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        ebooksVm.clearStatusMessage()
    }
    LaunchedEffect(settingsStatusMessage) {
        val msg = settingsStatusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        settingsVm.clearStatusMessage()
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val isAudiobooksSection = currentDestination?.hierarchy?.any {
        it.route == TopLevelTab.Audiobooks.route || it.route?.startsWith("folder/") == true
    } == true
    val isSettingsSection = currentDestination?.hierarchy?.any {
        it.route == TopLevelTab.Settings.route || it.route == "privacy"
    } == true

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .background(NocturneColors.Background),
            containerColor = NocturneColors.Background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(NocturneColors.Surface)
                        .navigationBarsPadding()
                ) {
                    MiniPlayerBar(
                        state = playerState,
                        coverCache = container.coverCache,
                        onOpenFullPlayer = { showFullPlayer = true },
                        onSeekBack = { container.playerController.seekBack() },
                        onTogglePlayPause = { container.playerController.togglePlayPause() }
                    )
                    NocturneBottomNavigationBar(
                        selectedRoute = when {
                            isAudiobooksSection -> TopLevelTab.Audiobooks.route
                            currentDestination?.hierarchy?.any { it.route == TopLevelTab.Ebooks.route } == true -> TopLevelTab.Ebooks.route
                            isSettingsSection -> TopLevelTab.Settings.route
                            else -> TopLevelTab.Audiobooks.route
                        },
                        onSelectTab = { tab ->
                            navController.navigate(tab.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    )
                }
            }
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = TopLevelTab.Audiobooks.route,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .statusBarsPadding()
            ) {
                composable(TopLevelTab.Audiobooks.route) {
                    AudiobooksHomeScreen(
                        viewModel = audiobooksVm,
                        hasMiniPlayer = playerState.hasActiveMedia,
                        onOpenFolder = { folderId ->
                            navController.navigate("folder/$folderId")
                        }
                    )
                }
                composable(
                    route = "folder/{folderId}",
                    arguments = listOf(navArgument("folderId") { type = NavType.LongType })
                ) { entry ->
                    val folderId = entry.arguments?.getLong("folderId") ?: return@composable
                    FolderDetailScreen(
                        folderId = folderId,
                        viewModel = audiobooksVm,
                        hasMiniPlayer = playerState.hasActiveMedia,
                        onBack = { navController.popBackStack() },
                        onOpenFullPlayer = { showFullPlayer = true }
                    )
                }
                composable(TopLevelTab.Ebooks.route) {
                    EbookLibraryScreen(
                        viewModel = ebooksVm,
                        hasMiniPlayer = playerState.hasActiveMedia,
                        onOpenReader = { ebookId -> activeReaderEbookId = ebookId }
                    )
                }
                composable(TopLevelTab.Settings.route) {
                    SettingsScreen(
                        viewModel = settingsVm,
                        hasMiniPlayer = playerState.hasActiveMedia,
                        onOpenPrivacyScreen = { navController.navigate("privacy") }
                    )
                }
                composable("privacy") {
                    PrivacySecurityScreen(
                        viewModel = settingsVm,
                        hasMiniPlayer = playerState.hasActiveMedia,
                        onBack = { navController.popBackStack() }
                    )
                }
            }
        }

        if (showFullPlayer && playerState.hasActiveMedia) {
            BackHandler { showFullPlayer = false }
            FullPlayerScreen(
                viewModel = audiobooksVm,
                onCollapse = { showFullPlayer = false }
            )
        }

        activeReaderEbookId?.let { ebookId ->
            EbookReaderScreen(
                ebookId = ebookId,
                viewModel = ebooksVm,
                onBack = { activeReaderEbookId = null }
            )
        }
    }

    if (showNotificationExplanation) {
        NotificationPermissionSheet(
            onGrantClick = {
                showNotificationExplanation = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            onDismiss = {
                showNotificationExplanation = false
                audiobooksVm.markNotificationPromptShown()
            }
        )
    }

    showRecoveryAlert?.let { notice ->
        AlertDialog(
            onDismissRequest = { showRecoveryAlert = null },
            containerColor = NocturneColors.Surface,
            titleContentColor = NocturneColors.TextPrimary,
            textContentColor = NocturneColors.TextSecondary,
            title = { Text("Veritabanı Kurtarma Bildirimi") },
            text = { Text(notice) },
            confirmButton = {
                TextButton(onClick = { showRecoveryAlert = null }) {
                    Text("Tamam", color = NocturneColors.SecondaryAccent)
                }
            }
        )
    }
}

@Composable
private fun NocturneBottomNavigationBar(
    selectedRoute: String,
    onSelectTab: (TopLevelTab) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().background(NocturneColors.Surface)) {
        HorizontalDivider(thickness = 1.dp, color = NocturneColors.DividerSubtle)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TopLevelTab.entries.forEach { tab ->
                val isSelected = tab.route == selectedRoute
                val contentColor = if (isSelected) {
                    NocturneColors.SecondaryAccent
                } else {
                    NocturneColors.TextMuted
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .clip(NocturneShapes.Card)
                        .clickable { onSelectTab(tab) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .clip(NocturneShapes.Pill)
                            .background(
                                if (isSelected) NocturneColors.PrimaryAccent.copy(alpha = 0.28f)
                                else NocturneColors.Surface
                            )
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = stringResource(tab.labelResId),
                            tint = contentColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(tab.labelResId),
                        style = MaterialTheme.typography.labelSmall,
                        color = contentColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
