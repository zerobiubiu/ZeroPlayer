package com.privateplayer.core.storage

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/**
 * 外挂文本字幕编码检测与 UTF-8 规范化。
 *
 * 随包 libmpv 编译时关闭了 iconv，非 UTF-8 编码（常见 GBK/GB18030、Big5、UTF-16、Shift_JIS）
 * 直接传给引擎会出现乱码。导入与播放前在 JVM 层统一转成无 BOM 的 UTF-8，不修改用户外部源文件。
 */
object SubtitleEncoding {
    private const val MAX_TEXT_SUBTITLE_BYTES = 16 * 1024 * 1024

    val TEXT_EXTENSIONS: Set<String> = setOf(
        "srt", "ass", "ssa", "vtt", "sub", "sbv", "lrc", "smi", "sami", "ttml",
    )

    private val FALLBACK_CHARSETS: List<Charset> = listOf(
        "GB18030",
        "Big5",
        "Shift_JIS",
        "Windows-1252",
    ).mapNotNull { name -> runCatching { Charset.forName(name) }.getOrNull() }

    /**
     * 若输入不是合法 UTF-8 文本字幕，则按候选编码顺序解码并转成 UTF-8 字节返回；
     * 若本身已是合法 UTF-8（无 BOM）或超出文本字幕安全上限，则返回 null 表示原样保留。
     */
    fun normalizeToUtf8IfNeeded(bytes: ByteArray, extension: String?): ByteArray? {
        if (bytes.isEmpty() || bytes.size > MAX_TEXT_SUBTITLE_BYTES) return null
        val ext = extension?.lowercase() ?: return null
        if (ext !in TEXT_EXTENSIONS) return null

        // UTF-8 BOM
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            val withoutBom = bytes.copyOfRange(3, bytes.size)
            if (isValidUtf8(withoutBom)) return withoutBom
        }
        // UTF-16 LE BOM
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            val decoded = decodeStrict(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16LE)
            if (decoded != null) return decoded.toByteArray(StandardCharsets.UTF_8)
        }
        // UTF-16 BE BOM
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            val decoded = decodeStrict(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE)
            if (decoded != null) return decoded.toByteArray(StandardCharsets.UTF_8)
        }
        // 已经是合法 UTF-8，无需转码
        if (isValidUtf8(bytes)) return null

        // 二进制 .sub（如 VobSub）常含大量空字节，不按文本转码。
        if (looksBinary(bytes)) return null

        for (charset in FALLBACK_CHARSETS) {
            val decoded = decodeStrict(bytes, 0, bytes.size, charset)
            if (decoded != null) return decoded.toByteArray(StandardCharsets.UTF_8)
        }
        return null
    }

    internal fun isValidUtf8(bytes: ByteArray): Boolean =
        decodeStrict(bytes, 0, bytes.size, StandardCharsets.UTF_8) != null

    private fun decodeStrict(bytes: ByteArray, offset: Int, length: Int, charset: Charset): String? =
        try {
            val decoder = charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(bytes, offset, length)).toString()
        } catch (_: Exception) {
            null
        }

    private fun looksBinary(bytes: ByteArray): Boolean {
        val sample = bytes.size.coerceAtMost(4096)
        var nulCount = 0
        for (i in 0 until sample) {
            if (bytes[i] == 0.toByte()) nulCount++
        }
        return nulCount > sample / 20
    }
}
