package com.privateplayer.media

/**
 * 截屏限制与最近任务预览分开生效。
 *
 * 禁止截屏使用 [android.view.WindowManager.LayoutParams.FLAG_SECURE]，系统会连带隐藏最近任务预览。
 * 只隐藏预览时，Android 13 及以上关闭最近任务截图，不拦截应用内截屏。
 * 更早版本没有这项接口，离开前台时才临时加上 FLAG_SECURE，回到前台即去掉。
 */
internal data class ScreenPrivacyWindow(
    val secureWhileResumed: Boolean,
    val recentsScreenshotEnabled: Boolean,
    val secureWhileStopped: Boolean,
)

internal fun screenPrivacyWindow(
    blockScreenshots: Boolean,
    hideRecentsPreview: Boolean,
    recentsScreenshotApi: Boolean,
): ScreenPrivacyWindow {
    val hidePreview = blockScreenshots || hideRecentsPreview
    return ScreenPrivacyWindow(
        secureWhileResumed = blockScreenshots,
        recentsScreenshotEnabled = !hidePreview,
        secureWhileStopped = !recentsScreenshotApi && hidePreview && !blockScreenshots,
    )
}

internal fun secureFlagFor(
    policy: ScreenPrivacyWindow,
    resumed: Boolean,
    inPictureInPicture: Boolean,
): Boolean = when {
    policy.secureWhileResumed -> true
    resumed || inPictureInPicture -> false
    else -> policy.secureWhileStopped
}
