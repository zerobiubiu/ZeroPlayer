package com.privateplayer.feature.player

import android.view.KeyEvent

/** 仅播放器显示期间由宿主分发系统音量键、主页离开与画中画回调。 */
interface PlayerVolumeKeyHost {
    fun setPlayerVolumeKeyHandler(handler: ((KeyEvent) -> Boolean)?)

    /** 注册按主页键离开播放页时的处理器。 */
    fun setPlayerLeaveHintHandler(handler: (() -> Unit)?) {}

    /** 注册画中画模式变化监听。 */
    fun setPipModeListener(listener: ((Boolean) -> Unit)?) {}
}
