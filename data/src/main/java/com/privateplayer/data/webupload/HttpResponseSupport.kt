package com.privateplayer.data.webupload

import java.nio.charset.StandardCharsets
import java.util.Locale

/** HTTP 上传长度只接受无符号十进制，零字节也是有效文件。 */
internal fun requestContentLength(raw: String?): Long? =
    raw?.takeIf { it.isNotEmpty() && it.all { digit -> digit in '0'..'9' } }?.toLongOrNull()

/** 拒绝路径分隔符和不可能在私有目录中表示的名称，不按文件类型过滤。 */
internal fun validateUploadName(name: String): String {
    if (name.isBlank() || name == "." || name == ".." ||
        name.any { it == '/' || it == '\\' || it == '\u0000' } ||
        name.toByteArray(StandardCharsets.UTF_8).size > 255) {
        throw BadHttpRequest("文件名无效或过长")
    }
    return name
}

/** 保留原名称；需要避重时尽量保留扩展名和 UTF-8 完整字符。 */
internal fun availableUploadName(name: String, existingLowercase: Set<String>): String {
    validateUploadName(name)
    if (name.lowercase(Locale.ROOT) !in existingLowercase) return name
    val dot = name.lastIndexOf('.')
    var base = if (dot > 0 && dot < name.lastIndex) name.substring(0, dot) else name
    var extension = if (dot > 0 && dot < name.lastIndex) name.substring(dot) else ""
    var number = 1
    while (true) {
        val suffix = " ($number)"
        val suffixBytes = suffix.toByteArray(StandardCharsets.UTF_8).size
        var extensionBytes = extension.toByteArray(StandardCharsets.UTF_8).size
        if (extensionBytes + suffixBytes >= 255) {
            base = name
            extension = ""
            extensionBytes = 0
        }
        val candidate = truncateUtf8(base, 255 - suffixBytes - extensionBytes) + suffix + extension
        if (candidate.lowercase(Locale.ROOT) !in existingLowercase) return candidate
        if (number == Int.MAX_VALUE) throw IllegalStateException("无法生成不重名的文件名")
        number++
    }
}

private fun truncateUtf8(value: String, maxBytes: Int): String {
    val result = StringBuilder()
    var index = 0
    var bytes = 0
    while (index < value.length) {
        val codePoint = value.codePointAt(index)
        val chars = String(Character.toChars(codePoint))
        val count = chars.toByteArray(StandardCharsets.UTF_8).size
        if (bytes + count > maxBytes) break
        result.append(chars)
        bytes += count
        index += Character.charCount(codePoint)
    }
    return result.toString()
}

/** 单区间字节范围解析结果（闭区间 [start, endInclusive]）。 */
internal sealed interface ParsedByteRange {
    data object None : ParsedByteRange
    data class Single(val start: Long, val endInclusive: Long) : ParsedByteRange
    data object Unsatisfiable : ParsedByteRange
}

/** 解析 RFC 9110 单区间 Range: bytes=start-end / bytes=start- / bytes=-suffix；多区间回退全量。 */
internal fun parseSingleByteRange(header: String?, totalLength: Long): ParsedByteRange {
    if (header.isNullOrBlank()) return ParsedByteRange.None
    val trimmed = header.trim()
    if (!trimmed.startsWith("bytes=", ignoreCase = true)) return ParsedByteRange.None
    val spec = trimmed.substring(6).trim()
    if (spec.isEmpty() || ',' in spec) return ParsedByteRange.None
    if (totalLength <= 0L) return ParsedByteRange.Unsatisfiable
    val dash = spec.indexOf('-')
    if (dash < 0) return ParsedByteRange.Unsatisfiable
    val startPart = spec.substring(0, dash).trim()
    val endPart = spec.substring(dash + 1).trim()
    return if (startPart.isEmpty()) {
        val suffix = endPart.toLongOrNull() ?: return ParsedByteRange.Unsatisfiable
        if (suffix <= 0L) return ParsedByteRange.Unsatisfiable
        val start = (totalLength - suffix).coerceAtLeast(0L)
        ParsedByteRange.Single(start, totalLength - 1L)
    } else {
        val start = startPart.toLongOrNull() ?: return ParsedByteRange.Unsatisfiable
        if (start < 0L || start >= totalLength) return ParsedByteRange.Unsatisfiable
        val end = if (endPart.isEmpty()) {
            totalLength - 1L
        } else {
            val parsedEnd = endPart.toLongOrNull() ?: return ParsedByteRange.Unsatisfiable
            if (parsedEnd < start) return ParsedByteRange.Unsatisfiable
            parsedEnd.coerceAtMost(totalLength - 1L)
        }
        ParsedByteRange.Single(start, end)
    }
}

/** 为 Content-Disposition 生成保留扩展名的安全 ASCII 回退名。 */
internal fun asciiFallbackFileName(displayName: String): String {
    val dot = displayName.lastIndexOf('.')
    val ext = if (dot > 0 && dot < displayName.lastIndex) {
        displayName.substring(dot).filter { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '.' }
            .take(12)
    } else ""
    val stem = (if (ext.isNotEmpty()) displayName.substring(0, dot) else displayName)
        .map { if (it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' || it == '-') it else '_' }
        .joinToString("")
        .trim('_')
        .take(48)
        .ifEmpty { "download" }
    return "$stem$ext"
}

/**
 * 脚本只允许本机页面。Mantine 会把动态尺寸写成 style 属性，样式因此允许内联；
 * 不允许内联脚本，页面也不再从外网取脚本、字体或图片。
 */
internal const val DEFAULT_WEB_CSP =
    "default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; connect-src 'self'; img-src 'self' data:; " +
        "base-uri 'none'; frame-ancestors 'none'; form-action 'none'"

internal const val AUTH_PAGE_CSP =
    "default-src 'none'; style-src 'unsafe-inline'; form-action 'self'; base-uri 'none'; frame-ancestors 'none'"

/** 大文件的响应长度保持 Long，不经过 Int 转换。 */
internal fun responseHeaders(
    code: Int,
    type: String,
    length: Long,
    extra: String = "",
    csp: String = DEFAULT_WEB_CSP,
): String {
    require(length >= 0L)
    val reason = when (code) {
        200 -> "OK"
        201 -> "Created"
        202 -> "Accepted"
        206 -> "Partial Content"
        303 -> "See Other"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        404 -> "Not Found"
        409 -> "Conflict"
        411 -> "Length Required"
        416 -> "Range Not Satisfiable"
        429 -> "Too Many Requests"
        503 -> "Service Unavailable"
        507 -> "Insufficient Storage"
        else -> "Internal Server Error"
    }
    return "HTTP/1.1 $code $reason\r\n" +
        "Content-Type: $type\r\nContent-Length: $length\r\n" + extra +
        "Cache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\n" +
        "Content-Security-Policy: $csp\r\n" +
        "Referrer-Policy: no-referrer\r\nConnection: close\r\n\r\n"
}
