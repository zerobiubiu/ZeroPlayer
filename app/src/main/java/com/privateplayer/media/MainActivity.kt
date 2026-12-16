package com.privateplayer.media

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.privateplayer.feature.importer.ImportViewModel
import com.privateplayer.feature.player.PlayerVolumeKeyHost
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * 单 Activity 宿主。
 *
 * 所有页面均由 Compose + Navigation 承载；播放器是独立的全屏路由，
 * 以便完全控制沉浸式状态栏、屏幕方向与常亮。
 */
@AndroidEntryPoint
class MainActivity : FragmentActivity(), PlayerVolumeKeyHost {

    private val externalIntents: ExternalIntentViewModel by viewModels()
    private val fileTransfers: FileTransferViewModel by viewModels()
    private val imports: ImportViewModel by viewModels()
    private var playerVolumeKeyHandler: ((KeyEvent) -> Boolean)? = null
    private var playerLeaveHintHandler: (() -> Unit)? = null
    private var pipModeListener: ((Boolean) -> Unit)? = null
    private var notificationPermissionPrompted = false

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            // 前台导入通知被拒绝不影响导入本身，只是不可见；此处无需额外处理。
            if (!granted) Unit
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // 仅在有活跃导入/导出时拦截返回，空闲时释放回调以保留 Android 14+ 预测性返回手势。
        val transferBackGuard = object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                Toast.makeText(
                    this@MainActivity,
                    R.string.app_transfer_busy_toast,
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
        onBackPressedDispatcher.addCallback(this, transferBackGuard)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    externalIntents.mustKeepActivityFlow,
                    fileTransfers.state.map { it.exporting }.distinctUntilChanged(),
                    imports.hasActiveWork,
                ) { externalBusy, exporting, importBusy ->
                    externalBusy || exporting || importBusy
                }
                    .distinctUntilChanged()
                    .collect { busy -> transferBackGuard.isEnabled = busy }
            }
        }
        val externalAction = intent?.action in setOf(Intent.ACTION_VIEW, Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE)
        if (savedInstanceState == null && externalAction) receiveExternalIntent(intent)
        else externalIntents.restorePending()
        setContent {
            PrivatePlayerRoot(
                externalIntents = externalIntents,
                fileTransfers = fileTransfers,
                imports = imports,
                onRequestNotificationPermission = ::requestNotificationPermissionIfNeeded,
            )
        }
    }

    override fun setPlayerVolumeKeyHandler(handler: ((KeyEvent) -> Boolean)?) {
        playerVolumeKeyHandler = handler
    }

    override fun setPlayerLeaveHintHandler(handler: (() -> Unit)?) {
        playerLeaveHintHandler = handler
    }

    override fun setPipModeListener(listener: ((Boolean) -> Unit)?) {
        pipModeListener = listener
    }

    override fun onUserLeaveHint() {
        playerLeaveHintHandler?.invoke()
        super.onUserLeaveHint()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pipModeListener?.invoke(isInPictureInPictureMode)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if ((keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) &&
            playerVolumeKeyHandler?.invoke(event) == true
        ) return true
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if ((keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) &&
            playerVolumeKeyHandler?.invoke(event) == true
        ) return true
        return super.onKeyUp(keyCode, event)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receiveExternalIntent(intent)
    }

    private fun receiveExternalIntent(intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_VIEW && action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return
        requestNotificationPermissionIfNeeded()
        val uris = mutableListOf<Uri>()
        if (action == Intent.ACTION_VIEW) intent.data?.let(uris::add)
        if (action == Intent.ACTION_SEND || action == Intent.ACTION_SEND_MULTIPLE) {
            // 某些分享应用只填 EXTRA_STREAM，另一些只填 ClipData，也可能同时填写。
            @Suppress("DEPRECATION")
            val stream = runCatching { intent.extras?.get(Intent.EXTRA_STREAM) }.getOrNull()
            when (stream) {
                is Uri -> uris += stream
                is ArrayList<*> -> stream.forEach { if (it is Uri) uris.add(it) }
                is Array<*> -> stream.forEach { if (it is Uri) uris.add(it) }
            }
        }
        intent.clipData?.let { clip ->
            for (index in 0 until clip.itemCount) clip.getItemAt(index).uri?.let(uris::add)
        }
        val distinct = uris.distinct().let { if (action == Intent.ACTION_VIEW) it.take(1) else it }
        externalIntents.receive(distinct.map(Uri::toString), intent.type, action == Intent.ACTION_VIEW)
    }

    /** 仅在用户实际触发导入或无线传输时按需请求通知权限，冷启动不打断首屏。 */
    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || notificationPermissionPrompted) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            notificationPermissionPrompted = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
