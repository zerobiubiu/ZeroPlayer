package com.privateplayer.domain.model

import androidx.annotation.StringRes
import com.privateplayer.domain.R

/** 主题模式。文案由界面按 [labelRes] 解析，领域层不持有中文。 */
enum class ThemeMode(@StringRes val labelRes: Int) {
    SYSTEM(R.string.option_theme_system),
    LIGHT(R.string.option_theme_light),
    DARK(R.string.option_theme_dark),
}

/** 首页文件树排序方式。 */
enum class HomeSortOption(@StringRes val labelRes: Int) {
    NAME_ASC(R.string.option_home_sort_name_asc),
    NAME_DESC(R.string.option_home_sort_name_desc),
    MODIFIED_DESC(R.string.option_home_sort_modified_desc),
    MODIFIED_ASC(R.string.option_home_sort_modified_asc),
    SIZE_DESC(R.string.option_home_sort_size_desc),
    SIZE_ASC(R.string.option_home_sort_size_asc),
    PROGRESS_DESC(R.string.option_home_sort_progress_desc),
    DURATION_DESC(R.string.option_home_sort_duration_desc),
    DURATION_ASC(R.string.option_home_sort_duration_asc),
    LAST_PLAYED_DESC(R.string.option_home_sort_last_played_desc),
}

/** 首页文件列表视图模式。 */
enum class HomeViewMode(@StringRes val labelRes: Int) {
    COMPACT(R.string.option_home_view_compact),
    THUMBNAIL(R.string.option_home_view_thumbnail),
}

/** 播放页屏幕方向策略。 */
enum class PlayerOrientationMode(@StringRes val labelRes: Int) {
    AUTO(R.string.option_orientation_auto),
    PORTRAIT(R.string.option_orientation_portrait),
    LANDSCAPE(R.string.option_orientation_landscape),
    SYSTEM(R.string.option_orientation_system),
}

/** 播放页按主页键离开时的行为。 */
enum class LeavePlayerAction(@StringRes val labelRes: Int) {
    BACKGROUND_AUDIO(R.string.option_leave_background),
    PIP(R.string.option_leave_pip),
    PAUSE(R.string.option_leave_pause),
}

/** 应用锁在离开后重新锁定的冷却时间。 */
enum class AppLockTimeout(@StringRes val labelRes: Int, val graceMillis: Long) {
    IMMEDIATE(R.string.option_lock_immediate, 0L),
    AFTER_30S(R.string.option_lock_after_30s, 30_000L),
    AFTER_1M(R.string.option_lock_after_1m, 60_000L),
    AFTER_5M(R.string.option_lock_after_5m, 300_000L),
}

/** 回收站自动清理周期。 */
enum class TrashRetention(@StringRes val labelRes: Int, val days: Int?) {
    SEVEN_DAYS(R.string.option_trash_7_days, 7),
    FOURTEEN_DAYS(R.string.option_trash_14_days, 14),
    THIRTY_DAYS(R.string.option_trash_30_days, 30),
    IMMEDIATE(R.string.option_trash_immediate, null),
}

/** 画面比例（播放器）。 */
enum class VideoAspect(@StringRes val labelRes: Int) {
    FIT(R.string.option_aspect_fit),
    FILL(R.string.option_aspect_fill),
    CROP(R.string.option_aspect_crop),
    RATIO_16_9(R.string.option_aspect_16_9),
    RATIO_4_3(R.string.option_aspect_4_3),
}

/** 字幕背景样式。 */
enum class SubtitleBackground(@StringRes val labelRes: Int) {
    NONE(R.string.option_subtitle_bg_none),
    SEMI_TRANSPARENT(R.string.option_subtitle_bg_semi),
    SOLID(R.string.option_subtitle_bg_solid),
    NAVY(R.string.option_subtitle_bg_navy),
}

/** 字幕文字颜色。 */
enum class SubtitleTextColor(@StringRes val labelRes: Int) {
    WHITE(R.string.option_subtitle_color_white),
    YELLOW(R.string.option_subtitle_color_yellow),
    CYAN(R.string.option_subtitle_color_cyan),
}

/** 文本字幕字体。 */
enum class SubtitleFont(@StringRes val labelRes: Int) {
    DEFAULT(R.string.option_subtitle_font_default),
    SERIF(R.string.option_subtitle_font_serif),
    MONOSPACE(R.string.option_subtitle_font_monospace),
}

/** 文本字幕字形。 */
enum class SubtitleFontStyle(@StringRes val labelRes: Int) {
    NORMAL(R.string.option_subtitle_style_normal),
    BOLD(R.string.option_subtitle_style_bold),
    ITALIC(R.string.option_subtitle_style_italic),
    BOLD_ITALIC(R.string.option_subtitle_style_bold_italic),
}

/** 记录断点与重新打开视频的策略；不影响播放历史或正在运行的会话。 */
enum class PlaybackProgressMode(@StringRes val labelRes: Int) {
    DISABLED(R.string.option_progress_disabled),
    RECORD_ONLY(R.string.option_progress_record_only),
    RESUME(R.string.option_progress_resume);

    fun positionToSave(positionMs: Long, durationMs: Long): Long = when {
        this == DISABLED -> 0L
        durationMs > 0 -> positionMs.coerceIn(0L, durationMs)
        else -> positionMs.coerceAtLeast(0L)
    }

    fun positionOnOpen(positionMs: Long, durationMs: Long): Long = when {
        this != RESUME || positionMs <= 0 -> 0L
        // 已知时长的 98%（向上取整），不将未知时长或短断点误判为已看完。
        durationMs > 0 && positionMs >= durationMs - durationMs / 50 -> 0L
        else -> positionMs
    }

    companion object {
        fun fromStoredFlags(record: Boolean, resume: Boolean): PlaybackProgressMode = when {
            !record -> DISABLED
            resume -> RESUME
            else -> RECORD_ONLY
        }
    }
}

/** 常规播放与长按临时倍速共用的边界。 */
object PlaybackSpeedLimits {
    const val MIN = 0.25f
    const val MAX = 8f
    const val MIN_TEMPORARY = 1.5f
}

/** 硬件解码策略。 */
enum class HardwareDecoderMode(@StringRes val labelRes: Int) {
    AUTO(R.string.option_hwdec_auto),
    MEDIACODEC(R.string.option_hwdec_mediacodec),
    MEDIACODEC_COPY(R.string.option_hwdec_mediacodec_copy),
    SOFTWARE(R.string.option_hwdec_software),
}

/** 播放队列模式。 */
enum class PlayMode(@StringRes val labelRes: Int) {
    SEQUENTIAL(R.string.option_play_mode_sequential),
    REPEAT_ONE(R.string.option_play_mode_repeat_one),
    REPEAT_ALL(R.string.option_play_mode_repeat_all),
    SHUFFLE(R.string.option_play_mode_shuffle),
}

/** 播放相关偏好。 */
data class PlaybackPreferences(
    val autoPlayNext: Boolean = true,
    val progressMode: PlaybackProgressMode = PlaybackProgressMode.RESUME,
    val defaultSpeed: Float = 1.0f,
    val defaultAspect: VideoAspect = VideoAspect.FIT,
    val seekStepSeconds: Int = 10,
    val longPressSpeed: Float = 2.0f,
    /** 快进/快退与拖动优先按关键帧定位，显著减轻高码率大 GOP 视频跳转卡顿。 */
    val fastSeekEnabled: Boolean = false,
    /** 播放页屏幕方向策略；手动旋转后本次会话优先使用用户选择。 */
    val orientationMode: PlayerOrientationMode = PlayerOrientationMode.AUTO,
    /** 按主页键离开播放页时的处理方式。 */
    val leaveAction: LeavePlayerAction = LeavePlayerAction.BACKGROUND_AUDIO,
    /** 默认队列播放模式。 */
    val playMode: PlayMode = PlayMode.SEQUENTIAL,
    /** 解码模式策略。 */
    val hardwareDecoderMode: HardwareDecoderMode = HardwareDecoderMode.AUTO,
)

/** 文本字幕显示偏好；默认保留 ASS 自带的排版，不改变位图字幕的字形。 */
data class SubtitlePreferences(
    val fontSizeScale: Float = 1.0f,
    val background: SubtitleBackground = SubtitleBackground.SEMI_TRANSPARENT,
    val textColor: SubtitleTextColor = SubtitleTextColor.WHITE,
    val delayStepMs: Int = 100,
    val font: SubtitleFont = SubtitleFont.DEFAULT,
    val fontStyle: SubtitleFontStyle = SubtitleFontStyle.NORMAL,
    /** 相对默认位置的画面高度百分比（-10～30），正值上移。 */
    val verticalOffsetPercent: Int = 0,
    val overrideAss: Boolean = false,
    /** 文本字幕描边宽度（0～6）。 */
    val outlineWidth: Int = 2,
    /** 文本字幕阴影开关。 */
    val shadowEnabled: Boolean = true,
)

/** 手势偏好。 */
data class GesturePreferences(
    val brightnessGestureEnabled: Boolean = true,
    val volumeGestureEnabled: Boolean = true,
    val seekGestureEnabled: Boolean = true,
    val longPressSpeedEnabled: Boolean = true,
    /** 滑动进度时是否震动；部分设备没有线性马达或手感较差，允许关闭。 */
    val hapticsEnabled: Boolean = true,
    /** 首次进入播放页的手势轻引导是否已经确认。 */
    val playbackGuideSeen: Boolean = false,
)

/** 显示偏好。 */
data class DisplayPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val homeSortOption: HomeSortOption = HomeSortOption.NAME_ASC,
    val homeViewMode: HomeViewMode = HomeViewMode.THUMBNAIL,
)

/** 隐私与安全偏好。 */
data class PrivacyPreferences(
    /** 禁止系统截屏、录屏和投屏。开启后系统也会隐藏最近任务预览。 */
    val blockScreenshots: Boolean = false,
    /** 只隐藏最近任务里的画面。未禁止截屏时，应用内仍可截屏。 */
    val hideRecentsPreview: Boolean = false,
    val appLockEnabled: Boolean = false,
    val appLockTimeout: AppLockTimeout = AppLockTimeout.AFTER_1M,
    val hideNotificationTitle: Boolean = false,
)

/** 存储与回收站偏好。 */
data class StoragePreferences(
    val trashRetention: TrashRetention = TrashRetention.FOURTEEN_DAYS,
)

/** 导入偏好。 */
data class ImportPreferences(
    val generateThumbnails: Boolean = true,
    val duplicateDetection: Boolean = true,
    val wifiRequirePin: Boolean = false,
)

/** 全局设置聚合。 */
data class AppSettings(
    val playback: PlaybackPreferences = PlaybackPreferences(),
    val subtitle: SubtitlePreferences = SubtitlePreferences(),
    val gesture: GesturePreferences = GesturePreferences(),
    val display: DisplayPreferences = DisplayPreferences(),
    val import: ImportPreferences = ImportPreferences(),
    val privacy: PrivacyPreferences = PrivacyPreferences(),
    val storage: StoragePreferences = StoragePreferences(),
)

/** 存储占用统计（设置页“存储管理”）。 */
data class StorageUsage(
    val mediaBytes: Long,
    val thumbnailBytes: Long,
    val temporaryBytes: Long,
    val freeBytes: Long,
    val mediaCount: Int,
) {
    val cacheBytes: Long get() = thumbnailBytes + temporaryBytes
}
