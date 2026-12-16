package com.privateplayer.media

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.content.ContextCompat
import androidx.core.util.Consumer
import androidx.fragment.app.FragmentActivity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.privateplayer.core.design.components.EmptyState
import com.privateplayer.core.design.theme.Obsidian
import com.privateplayer.core.design.theme.PrivatePlayerTheme
import com.privateplayer.core.design.theme.Spacing
import com.privateplayer.domain.model.PrivacyPreferences
import com.privateplayer.domain.model.ThemeMode
import com.privateplayer.feature.detail.MediaDetailScreen
import com.privateplayer.feature.home.HomeScreen
import com.privateplayer.feature.importer.ImportViewModel
import com.privateplayer.feature.importer.WifiImportSheet
import com.privateplayer.feature.player.PlayerScreen
import com.privateplayer.feature.settings.SettingsHubScreen
import com.privateplayer.feature.settings.SettingsSection
import com.privateplayer.feature.settings.SettingsSectionScreen
import com.privateplayer.feature.settings.TrashScreen

/** 首页和设置是唯一的一级导航，详情及播放器是二级页面。 */
@OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
@Composable
fun PrivatePlayerRoot(
    externalIntents: ExternalIntentViewModel,
    fileTransfers: FileTransferViewModel,
    imports: ImportViewModel,
    onRequestNotificationPermission: () -> Unit = {},
) {
    val appViewModel: AppViewModel = hiltViewModel()
    val themeMode by appViewModel.themeMode.collectAsStateWithLifecycle()
    val privacy by appViewModel.privacy.collectAsStateWithLifecycle()
    val importActionError by imports.taskActionError.collectAsStateWithLifecycle()
    val showImports by externalIntents.showImports.collectAsStateWithLifecycle()
    val readyMediaId by externalIntents.readyMediaId.collectAsStateWithLifecycle()
    val transfer by fileTransfers.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var localDirectory by rememberSaveable { mutableStateOf("") }
    var wifiDirectory by rememberSaveable { mutableStateOf<String?>(null) }
    // 回调中使用的文案在组合期解析，保证配置变化（语言/深色）后取到最新值。
    val exportBusyText = stringResource(R.string.app_export_busy)
    val noDocumentAppText = stringResource(R.string.app_no_document_app)
    val noShareAppText = stringResource(R.string.app_no_share_app)
    val noPickerText = stringResource(R.string.app_no_picker)
    val exportPickerFailedFormat = stringResource(R.string.app_export_picker_failed)
    val shareUiFailedFormat = stringResource(R.string.app_share_ui_failed)
    val pickerFailedFormat = stringResource(R.string.app_picker_failed)

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            onRequestNotificationPermission()
            externalIntents.showImportTasks()
            imports.enqueue(uris.map { it.toString() }, localDirectory)
        }
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            onRequestNotificationPermission()
            externalIntents.showImportTasks()
            imports.enqueueDirectory(uri.toString(), localDirectory)
        }
    }
    val launchFolderImport: (String) -> Unit = { directory ->
        localDirectory = directory
        try {
            folderPicker.launch(null)
        } catch (error: Exception) {
            fileTransfers.reportError(pickerFailedFormat.format(error.message ?: noPickerText))
        }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        fileTransfers.exportTo(if (result.resultCode == Activity.RESULT_OK) result.data?.data else null)
    }

    // 导出走唯一的 SAF 路径：首页与详情页共用同一回调与启动器，不重复实现。
    val exportFile: (path: String, name: String) -> Unit = { path, name ->
        if (transfer.exporting) {
            fileTransfers.reportError(exportBusyText)
        } else {
            fileTransfers.prepareExport(path)
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = mimeForName(name)
                putExtra(Intent.EXTRA_TITLE, name)
            }
            try {
                exporter.launch(intent)
            } catch (error: Exception) {
                fileTransfers.exportTo(null)
                fileTransfers.reportError(exportPickerFailedFormat.format(error.message ?: noDocumentAppText))
            }
        }
    }

    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    PrivatePlayerTheme(darkTheme = darkTheme) {
        val activity = context.findActivity()
        val lifecycleOwner = LocalLifecycleOwner.current
        val loadedPrivacy = privacy
        val privacyPolicy = screenPrivacyWindow(
            blockScreenshots = loadedPrivacy?.blockScreenshots == true,
            hideRecentsPreview = loadedPrivacy?.hideRecentsPreview == true,
            recentsScreenshotApi = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
        )
        DisposableEffect(activity, lifecycleOwner, privacyPolicy) {
            val window = activity?.window
            val componentActivity = activity as? ComponentActivity
            fun inPip(): Boolean = activity?.isInPictureInPictureMode == true
            fun apply(resumed: Boolean, inPictureInPicture: Boolean) {
                if (window == null) return
                if (secureFlagFor(privacyPolicy, resumed, inPictureInPicture)) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    activity.setRecentsScreenshotEnabled(privacyPolicy.recentsScreenshotEnabled)
                }
            }
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> apply(resumed = true, inPictureInPicture = inPip())
                    Lifecycle.Event.ON_PAUSE -> apply(resumed = false, inPictureInPicture = inPip())
                    else -> Unit
                }
            }
            val pipListener = Consumer<PictureInPictureModeChangedInfo> { info ->
                apply(
                    resumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED),
                    inPictureInPicture = info.isInPictureInPictureMode,
                )
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            componentActivity?.addOnPictureInPictureModeChangedListener(pipListener)
            apply(
                resumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED),
                inPictureInPicture = inPip(),
            )
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                componentActivity?.removeOnPictureInPictureModeChangedListener(pipListener)
                window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    activity.setRecentsScreenshotEnabled(true)
                }
            }
        }
        if (loadedPrivacy == null) {
            // 设置尚未加载时先给黑曜石底，避免应用锁开启时闪露内容。
            Box(Modifier.fillMaxSize().background(Obsidian))
            return@PrivatePlayerTheme
        }
        val navController = rememberNavController()
        val savedLock = remember { mutableStateOf<Boolean?>(null) }
        val locked = savedLock.value ?: loadedPrivacy.appLockEnabled
        LaunchedEffect(loadedPrivacy.appLockEnabled) {
            if (savedLock.value == null) savedLock.value = loadedPrivacy.appLockEnabled
            if (!loadedPrivacy.appLockEnabled) savedLock.value = false
        }
        var leftAt by remember { mutableStateOf<Long?>(null) }
        DisposableEffect(
            lifecycleOwner,
            loadedPrivacy.appLockEnabled,
            loadedPrivacy.appLockTimeout,
        ) {
            val observer = LifecycleEventObserver { _, event ->
                if (!loadedPrivacy.appLockEnabled) return@LifecycleEventObserver
                when (event) {
                    Lifecycle.Event.ON_STOP -> leftAt = SystemClock.elapsedRealtime()
                    Lifecycle.Event.ON_START -> {
                        val since = leftAt
                        if (since != null &&
                            SystemClock.elapsedRealtime() - since >= loadedPrivacy.appLockTimeout.graceMillis
                        ) {
                            savedLock.value = true
                        }
                        leftAt = null
                    }
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
        val lockScreenVisible = locked && loadedPrivacy.appLockEnabled
        val entry by navController.currentBackStackEntryAsState()
        val currentRoute = entry?.destination?.route
        val showBottomBarRoute = currentRoute == Routes.HOME || currentRoute == Routes.SETTINGS
        val isPlayerRoute = currentRoute == Routes.PLAYER

        DisposableEffect(context, darkTheme, isPlayerRoute, lockScreenVisible) {
            val componentActivity = context as? ComponentActivity
            if (componentActivity != null && !isPlayerRoute) {
                val barStyle = if (darkTheme || lockScreenVisible) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                componentActivity.enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
            }
            onDispose {}
        }

        LaunchedEffect(readyMediaId) {
            readyMediaId?.let { mediaId ->
                externalIntents.dismissImportTasks()
                navController.navigate(Routes.player(mediaId)) { launchSingleTop = true }
                externalIntents.consumeReadyMedia()
            }
        }
        LaunchedEffect(transfer.shareIntent) {
            transfer.shareIntent?.let { intent ->
                try {
                    context.startActivity(intent)
                } catch (error: Exception) {
                    fileTransfers.reportError(shareUiFailedFormat.format(error.message ?: noShareAppText))
                } finally {
                    fileTransfers.consumeShare()
                }
            }
        }

        val widthSizeClass = if (activity != null) {
            calculateWindowSizeClass(activity).widthSizeClass
        } else {
            WindowWidthSizeClass.Compact
        }
        val compact = widthSizeClass == WindowWidthSizeClass.Compact
        val expanded = widthSizeClass == WindowWidthSizeClass.Expanded
        var homeSelectionMode by rememberSaveable { mutableStateOf(false) }
        var selectedHomeMediaId by rememberSaveable { mutableStateOf<Long?>(null) }
        var selectedSettingsSectionId by rememberSaveable { mutableStateOf(SettingsSection.PLAYBACK.id) }
        val hasImportTasks by imports.hasActionableTasks.collectAsStateWithLifecycle()
        val showBottomBar = compact && showBottomBarRoute && !(currentRoute == Routes.HOME && homeSelectionMode)
        val showFab = !expanded && currentRoute == Routes.HOME && !showImports && !homeSelectionMode && hasImportTasks

        Box(Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = if (lockScreenVisible) 0f else 1f }
                    .then(if (lockScreenVisible) Modifier.clearAndSetSemantics {} else Modifier),
            ) {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = if (currentRoute == Routes.PLAYER) Color.Black else MaterialTheme.colorScheme.background,
            bottomBar = {
                if (showBottomBar) RootBottomBar(navController, currentRoute)
            },
            floatingActionButton = {
                if (showFab) {
                    ImportTasksFab(hasTasks = hasImportTasks, onClick = externalIntents::showImportTasks)
                }
            },
        ) { padding ->
            val rootModifier = if (showBottomBar) {
                Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
            } else {
                Modifier.fillMaxSize()
            }
            Row(modifier = rootModifier) {
                // 播放页始终占满窗口，不保留展开宽度下的左侧导航轨。
                if (!compact && !isPlayerRoute) {
                    NavigationRail {
                        NavigationRailItem(
                            selected = currentRoute == Routes.HOME,
                            onClick = { navController.navigateToTopLevel(Routes.HOME) },
                            icon = {
                                Icon(
                                    if (currentRoute == Routes.HOME) Icons.Filled.Home else Icons.Outlined.Home,
                                    contentDescription = null,
                                )
                            },
                            label = { Text(stringResource(R.string.app_nav_home)) },
                        )
                        NavigationRailItem(
                            selected = currentRoute == Routes.SETTINGS,
                            onClick = { navController.navigateToTopLevel(Routes.SETTINGS) },
                            icon = {
                                Icon(
                                    if (currentRoute == Routes.SETTINGS) Icons.Filled.Settings else Icons.Outlined.Settings,
                                    contentDescription = null,
                                )
                            },
                            label = { Text(stringResource(R.string.app_nav_settings)) },
                        )
                        Spacer(Modifier.weight(1f))
                        if (expanded && hasImportTasks && !showImports) {
                            NavigationRailItem(
                                selected = false,
                                onClick = externalIntents::showImportTasks,
                                icon = { Icon(Icons.Outlined.Upload, contentDescription = null) },
                                label = { Text(stringResource(R.string.app_import_tasks)) },
                            )
                        }
                    }
                    VerticalDivider()
                }
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    NavHost(
                        navController = navController,
                        startDestination = Routes.HOME,
                        enterTransition = {
                            when {
                                targetState.destination.route == Routes.PLAYER -> fadeIn(tween(200))
                                initialState.destination.route in topLevelRoutes &&
                                    targetState.destination.route in topLevelRoutes -> fadeIn(tween(120))
                                else -> fadeIn(tween(250, easing = emphasizedEasing)) +
                                    slideInHorizontally(tween(250, easing = emphasizedEasing)) { it / 4 }
                            }
                        },
                        exitTransition = {
                            when {
                                targetState.destination.route == Routes.PLAYER ||
                                    initialState.destination.route == Routes.PLAYER -> fadeOut(tween(200))
                                initialState.destination.route in topLevelRoutes &&
                                    targetState.destination.route in topLevelRoutes -> fadeOut(tween(120))
                                else -> fadeOut(tween(200, easing = emphasizedEasing)) +
                                    slideOutHorizontally(tween(250, easing = emphasizedEasing)) { -it / 6 }
                            }
                        },
                        popEnterTransition = {
                            if (initialState.destination.route == Routes.PLAYER) {
                                fadeIn(tween(200))
                            } else {
                                fadeIn(tween(250, easing = emphasizedEasing)) +
                                    slideInHorizontally(tween(250, easing = emphasizedEasing)) { -it / 4 }
                            }
                        },
                        popExitTransition = {
                            if (initialState.destination.route == Routes.PLAYER) {
                                fadeOut(tween(200))
                            } else {
                                fadeOut(tween(200, easing = emphasizedEasing)) +
                                    slideOutHorizontally(tween(250, easing = emphasizedEasing)) { it / 6 }
                            }
                        },
                        predictivePopEnterTransition = {
                            fadeIn(tween(250, easing = emphasizedEasing))
                        },
                        predictivePopExitTransition = {
                            scaleOut(tween(250, easing = emphasizedEasing), targetScale = 0.96f) +
                                fadeOut(tween(250, easing = emphasizedEasing))
                        },
                    ) {
                        composable(Routes.HOME) {
                            if (expanded) {
                                Row(Modifier.fillMaxSize()) {
                                    Box(Modifier.weight(0.42f).fillMaxHeight()) {
                                        HomeScreen(
                                            onOpenMedia = { selectedHomeMediaId = it },
                                            onPlayMedia = { navController.navigate(Routes.player(it)) },
                                            onOpenLocalImport = { directory ->
                                                localDirectory = directory
                                                try {
                                                    picker.launch(arrayOf("*/*"))
                                                } catch (error: Exception) {
                                                    fileTransfers.reportError(pickerFailedFormat.format(error.message ?: noPickerText))
                                                }
                                            },
                                            onOpenWifiImport = { directory ->
                                                onRequestNotificationPermission()
                                                wifiDirectory = directory
                                            },
                                            onOpenFolderImport = launchFolderImport,
                                            onExportFile = exportFile,
                                            onShareFile = fileTransfers::share,
                                            onSelectionModeChange = { homeSelectionMode = it },
                                            bottomFabInset = false,
                                            openVideoToDetail = true,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                    VerticalDivider()
                                    Box(Modifier.weight(0.58f).fillMaxHeight()) {
                                        val selectedId = selectedHomeMediaId
                                        if (selectedId == null) {
                                            EmptyState(
                                                icon = Icons.Outlined.Movie,
                                                title = stringResource(R.string.app_detail_empty_title),
                                                modifier = Modifier.align(Alignment.Center),
                                            )
                                        } else {
                                            MediaDetailScreen(
                                                onBack = { selectedHomeMediaId = null },
                                                onPlay = { navController.navigate(Routes.player(it)) },
                                                onExportFile = exportFile,
                                                onShareFile = fileTransfers::share,
                                                mediaId = selectedId,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                    }
                                }
                            } else {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                    HomeScreen(
                                        onOpenMedia = { navController.navigate(Routes.detail(it)) },
                                        onPlayMedia = { navController.navigate(Routes.player(it)) },
                                        onOpenLocalImport = { directory ->
                                            localDirectory = directory
                                            try {
                                                picker.launch(arrayOf("*/*"))
                                            } catch (error: Exception) {
                                                fileTransfers.reportError(pickerFailedFormat.format(error.message ?: noPickerText))
                                            }
                                        },
                                        onOpenWifiImport = { directory ->
                                            onRequestNotificationPermission()
                                            wifiDirectory = directory
                                        },
                                        onOpenFolderImport = launchFolderImport,
                                        onExportFile = exportFile,
                                        onShareFile = fileTransfers::share,
                                        onSelectionModeChange = { homeSelectionMode = it },
                                        bottomFabInset = showFab,
                                        modifier = if (compact) Modifier.fillMaxSize() else Modifier.fillMaxSize().widthIn(max = 720.dp),
                                    )
                                }
                            }
                        }
                        composable(Routes.SETTINGS) {
                            if (expanded) {
                                val currentSection = SettingsSection.fromId(selectedSettingsSectionId)
                                    ?: SettingsSection.PLAYBACK
                                Row(Modifier.fillMaxSize()) {
                                    Box(Modifier.weight(0.36f).fillMaxHeight()) {
                                        SettingsHubScreen(
                                            onOpenSection = { selectedSettingsSectionId = it.id },
                                            selectedSection = currentSection,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                    VerticalDivider()
                                    Box(Modifier.weight(0.64f).fillMaxHeight()) {
                                        SettingsSectionScreen(
                                            section = currentSection,
                                            onBack = {},
                                            showBack = false,
                                            onOpenTrash = { navController.navigate(Routes.TRASH) },
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                }
                            } else {
                                SettingsHubScreen(
                                    onOpenSection = { section ->
                                        navController.navigate(Routes.settingsSection(section.id)) { launchSingleTop = true }
                                    },
                                )
                            }
                        }
                        composable(
                            route = Routes.SETTINGS_SECTION,
                            arguments = listOf(navArgument("section") { type = NavType.StringType }),
                        ) { entry ->
                            val section = SettingsSection.fromId(entry.arguments?.getString("section"))
                                ?: SettingsSection.PLAYBACK
                            SettingsSectionScreen(
                                section = section,
                                onBack = { navController.popBackStack() },
                                onOpenTrash = { navController.navigate(Routes.TRASH) },
                            )
                        }
                        composable(Routes.TRASH) {
                            TrashScreen(onBack = { navController.popBackStack() })
                        }
                        composable(
                            route = Routes.DETAIL,
                            arguments = listOf(navArgument("mediaId") { type = NavType.StringType }),
                        ) {
                            MediaDetailScreen(
                                onBack = { navController.popBackStack() },
                                onPlay = { navController.navigate(Routes.player(it)) },
                                onExportFile = exportFile,
                                onShareFile = fileTransfers::share,
                            )
                        }
                        composable(
                            route = Routes.PLAYER,
                            arguments = listOf(
                                navArgument("mediaId") { type = NavType.StringType },
                            ),
                        ) { PlayerScreen(onBack = { navController.popBackStack() }) }
                    }
                }
            }
        }

            if (!lockScreenVisible) {
                wifiDirectory?.let { directory ->
                    WifiImportSheet(directory = directory, onDismiss = { wifiDirectory = null }, viewModel = imports)
                }
                if (showImports) {
                    ImportTasksDialogHost(
                        imports = imports,
                        externalIntents = externalIntents,
                    )
                }
                if (transfer.exporting) ExportProgressDialog(transfer, fileTransfers::cancelExport)
                else (importActionError ?: transfer.message)?.let { message ->
                    val dismissMessage = if (importActionError != null) imports::dismissTaskActionError else fileTransfers::dismissMessage
                    AlertDialog(
                        onDismissRequest = dismissMessage,
                        title = { Text(stringResource(if (importActionError != null) R.string.app_import_tasks_title else R.string.app_transfer_dialog_title)) },
                        text = { Text(message) },
                        confirmButton = { TextButton(onClick = dismissMessage) { Text(stringResource(R.string.app_transfer_dismiss)) } },
                    )
                }
            }
            }
            if (lockScreenVisible) {
                BackHandler { }
                PrivatePlayerTheme(darkTheme = true) {
                    AppLockGate(
                        onUnlocked = { savedLock.value = false },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

private val topLevelRoutes = setOf(Routes.HOME, Routes.SETTINGS)
private val emphasizedEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** 应用锁门禁：覆盖式展示，内容层保留组合并隐藏，避免解锁后丢失导航与双栏状态。 */
@Composable
private fun AppLockGate(onUnlocked: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val activity = context.findFragmentActivity()
    val title = stringResource(R.string.app_lock_title)
    val subtitle = stringResource(R.string.app_lock_subtitle)
    val unavailable = stringResource(R.string.app_lock_unavailable)
    var authenticating by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    fun authenticate() {
        val host = activity
        if (host == null) {
            errorText = unavailable
            return
        }
        authenticating = true
        errorText = null
        val prompt = BiometricPrompt(
            host,
            ContextCompat.getMainExecutor(host),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    authenticating = false
                    onUnlocked()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    authenticating = false
                    if (errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                        errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_CANCELED
                    ) {
                        errorText = errString.toString().ifBlank { unavailable }
                    }
                }

                override fun onAuthenticationFailed() {
                    // 保留系统弹窗，等待用户重试。
                }
            },
        )
        try {
            prompt.authenticate(
                BiometricPrompt.PromptInfo.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setAllowedAuthenticators(
                        BiometricManager.Authenticators.BIOMETRIC_STRONG or
                            BiometricManager.Authenticators.DEVICE_CREDENTIAL,
                    )
                    .build(),
            )
        } catch (error: Exception) {
            authenticating = false
            errorText = error.message ?: unavailable
        }
    }

    LaunchedEffect(Unit) { authenticate() }

    Box(
        modifier = modifier.fillMaxSize().background(Obsidian),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .clearAndSetSemantics {},
        )
        androidx.compose.foundation.layout.Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(Spacing.lg),
            modifier = Modifier.padding(Spacing.xxl).widthIn(max = 360.dp),
        ) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = CircleShape) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(Spacing.lg).size(32.dp),
                )
            }
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.app_lock_message),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.72f),
                textAlign = TextAlign.Center,
            )
            errorText?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFFFB4AB),
                    textAlign = TextAlign.Center,
                )
            }
            Button(
                onClick = { authenticate() },
                enabled = !authenticating,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.app_lock_unlock))
            }
        }
    }
}

/** 独立收集是否有可操作任务，隔离导入字节进度高频变化对根级 NavHost 的重组。 */
@Composable
private fun ImportTasksFab(
    hasTasks: Boolean,
    onClick: () -> Unit,
) {
    if (hasTasks) {
        ExtendedFloatingActionButton(
            onClick = onClick,
            icon = { Icon(Icons.Outlined.Upload, contentDescription = null) },
            text = { Text(stringResource(R.string.app_import_tasks)) },
        )
    }
}

/** 仅在弹窗打开时订阅任务明细与通知，关闭后零重组开销。 */
@Composable
private fun ImportTasksDialogHost(
    imports: ImportViewModel,
    externalIntents: ExternalIntentViewModel,
) {
    val importState by imports.uiState.collectAsStateWithLifecycle()
    val externalNotices by externalIntents.notices.collectAsStateWithLifecycle()
    val trashBytes by imports.trashBytes.collectAsStateWithLifecycle()
    ImportTasksDialog(
        state = importState,
        notices = externalNotices,
        onDismiss = {
            externalIntents.dismissImportTasks()
            imports.dismissNotices()
        },
        onCancel = { id -> externalIntents.forgetTask(id); imports.cancel(id) },
        onRetry = imports::retry,
        onRemove = { id -> imports.remove(id, externalIntents::forgetTask) },
        onDiscardLocal = { id -> imports.discardLocalTask(id, externalIntents::forgetTask) },
        onRetryAllFailed = imports::retryAllFailed,
        trashBytes = trashBytes,
        onEmptyTrash = imports::emptyTrash,
    )
}

@Composable
private fun RootBottomBar(navController: NavHostController, currentRoute: String?) {
    NavigationBar {
        NavigationBarItem(
            selected = currentRoute == Routes.HOME,
            onClick = { navController.navigateToTopLevel(Routes.HOME) },
            icon = {
                Icon(
                    if (currentRoute == Routes.HOME) Icons.Filled.Home else Icons.Outlined.Home,
                    contentDescription = null,
                )
            },
            label = { Text(stringResource(R.string.app_nav_home)) },
        )
        NavigationBarItem(
            selected = currentRoute == Routes.SETTINGS,
            onClick = { navController.navigateToTopLevel(Routes.SETTINGS) },
            icon = {
                Icon(
                    if (currentRoute == Routes.SETTINGS) Icons.Filled.Settings else Icons.Outlined.Settings,
                    contentDescription = null,
                )
            },
            label = { Text(stringResource(R.string.app_nav_settings)) },
        )
    }
}

private fun NavHostController.navigateToTopLevel(route: String) {
    if (currentDestination?.route == route) return
    navigate(route) {
        // 一级页互为同级：只保留根图，不把首页留作设置的返回目的地。
        popUpTo(graph.id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

private fun Context.findFragmentActivity(): FragmentActivity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is FragmentActivity) return current
        current = current.baseContext
    }
    return null
}
