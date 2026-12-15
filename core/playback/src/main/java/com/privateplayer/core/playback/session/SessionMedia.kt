package com.privateplayer.core.playback.session

/** 对外会话可展示的媒体信息；不包含私有文件路径。 */
data class SessionMedia(
    val mediaId: Long,
    val title: String,
    val artist: String? = null,
    val durationMs: Long = 0L,
    /** 压缩后的图片数据；发布后不应原地修改。 */
    val artworkData: ByteArray? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SessionMedia) return false
        return mediaId == other.mediaId &&
            title == other.title &&
            artist == other.artist &&
            durationMs == other.durationMs &&
            artworkData.contentEquals(other.artworkData)
    }

    override fun hashCode(): Int {
        var result = mediaId.hashCode()
        result = 31 * result + title.hashCode()
        result = 31 * result + (artist?.hashCode() ?: 0)
        result = 31 * result + durationMs.hashCode()
        result = 31 * result + (artworkData?.contentHashCode() ?: 0)
        return result
    }
}
