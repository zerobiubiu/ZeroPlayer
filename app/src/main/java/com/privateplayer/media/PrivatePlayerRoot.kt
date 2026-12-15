package com.privateplayer.media

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.privateplayer.core.design.theme.PrivatePlayerTheme
import com.privateplayer.domain.model.ThemeMode
import com.privateplayer.feature.detail.MediaDetailScreen
import com.privateplayer.feature.home.HomeScreen
import com.privateplayer.feature.importer.ImportViewModel
import com.privateplayer.feature.importer.WifiImportSheet
import com.privateplayer.feature.player.PlayerScreen
import com.privateplayer.feature.settings.SettingsHubScreen
import com.privateplayer.feature.settings.SettingsSection
import com.privateplayer.feature.settings.SettingsSectionScreen

/** 首页和设置是唯一的一级导航，详情及播放器是二级页面。 */
@Composable
fun PrivatePlayerRoot(
    externalIntents: ExternalIntentViewModel,
    fileTransfers: FileTransferViewModel,
    imports: ImportViewModel,
    onRequestNotificationPermission: () -> Unit = {},
) {
    val appViewModel: AppViewModel = hiltViewModel()
    val themeMode by appViewModel.themeMode.collectAsStateWithLifecycle()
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
        val navController = rememberNavController()
        val entry by navController.currentBackStackEntryAsState()
        val currentRoute = entry?.destination?.route
        val showBottomBar = currentRoute == Routes.HOME || currentRoute == Routes.SETTINGS
        val isPlayerRoute = currentRoute == Routes.PLAYER

        // 非播放页按应用内主题同步状态栏/导航栏明暗图标，避免深浅切换后系统栏图标发灰不可见。
        DisposableEffect(context, darkTheme, isPlayerRoute) {
            val activity = context as? ComponentActivity
            if (activity != null && !isPlayerRoute) {
                val barStyle = if (darkTheme) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                activity.enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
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

        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (showBottomBar) RootBottomBar(navController, currentRoute)
            },
            floatingActionButton = {
                if (currentRoute == Routes.HOME && !showImports) {
                    ImportTasksFab(
                        imports = imports,
                        onClick = externalIntents::showImportTasks,
                    )
                }
            },
        ) { padding ->
            NavHost(
                navController = navController,
                startDestination = Routes.HOME,
                modifier = if (showBottomBar) {
                    Modifier.padding(bottom = padding.calculateBottomPadding()).consumeWindowInsets(padding)
                } else {
                    Modifier
                },
                popEnterTransition = { EnterTransition.None },
                popExitTransition = { ExitTransition.None },
                predictivePopEnterTransition = { _ -> EnterTransition.None },
                predictivePopExitTransition = { _ -> ExitTransition.None },
            ) {
                composable(Routes.HOME) {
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
                        onExportFile = exportFile,
                        onShareFile = fileTransfers::share,
                    )
                }
                composable(Routes.SETTINGS) {
                    SettingsHubScreen(
                        onOpenSection = { section ->
                            navController.navigate(Routes.settingsSection(section.id)) { launchSingleTop = true }
                        },
                    )
                }
                composable(
                    route = Routes.SETTINGS_SECTION,
                    arguments = listOf(navArgument("section") { type = NavType.StringType }),
                ) { entry ->
                    val section = SettingsSection.fromId(entry.arguments?.getString("section"))
                        ?: SettingsSection.PLAYBACK
                    SettingsSectionScreen(section = section, onBack = { navController.popBackStack() })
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

/** 独立收集是否有可操作任务，隔离导入字节进度高频变化对根级 NavHost 的重组。 */
@Composable
private fun ImportTasksFab(
    imports: ImportViewModel,
    onClick: () -> Unit,
) {
    val hasTasks by imports.hasActionableTasks.collectAsStateWithLifecycle()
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
    )
}

@Composable
private fun RootBottomBar(navController: NavHostController, currentRoute: String?) {
    NavigationBar {
        NavigationBarItem(
            selected = currentRoute == Routes.HOME,
            onClick = { navController.navigateToTopLevel(Routes.HOME) },
            icon = { Icon(Icons.Outlined.Home, contentDescription = null) },
            label = { Text(stringResource(R.string.app_nav_home)) },
        )
        NavigationBarItem(
            selected = currentRoute == Routes.SETTINGS,
            onClick = { navController.navigateToTopLevel(Routes.SETTINGS) },
            icon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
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
