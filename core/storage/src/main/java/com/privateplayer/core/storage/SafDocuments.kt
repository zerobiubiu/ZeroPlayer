package com.privateplayer.core.storage

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.privateplayer.core.common.files.sanitizeFileName
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * SAF 文档访问封装。
 *
 * 只读使用外部 URI：不请求写权限、不修改原文件；
 * 需要跨进程重启后继续导入时，使用 `takePersistableUriPermission` 取得可持久化的读授权。
 */
@Singleton
class SafDocuments @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    data class SafFile(
        val uri: Uri,
        val displayName: String,
        val sizeBytes: Long?,
        val mimeType: String?,
    )

    data class SafTreeFile(
        val uri: Uri,
        val relativeDirectory: String,
        val displayName: String,
        val sizeBytes: Long?,
        val mimeType: String?,
    )

    private val resolver: ContentResolver get() = context.contentResolver

    fun query(uri: Uri): SafFile? {
        require(uri.scheme == ContentResolver.SCHEME_CONTENT || uri.scheme == ContentResolver.SCHEME_FILE) {
            "不支持的文件地址，请重新分享或选择文件"
        }
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
            val file = readableFile(uri)
            return SafFile(uri, file.name.ifBlank { "未命名文件" }, file.length(), null)
        }
        // 部分 provider 不返回任何列，用 URI 末段兜底显示名。
        var name: String? = null
        var size: Long? = null
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor: Cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIndex >= 0 && !cursor.isNull(nameIndex)) name = cursor.getString(nameIndex)
                        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
                    }
                }
        }
        val mime = runCatching { resolver.getType(uri) }.getOrNull()
        val fallbackName = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        return SafFile(
            uri = uri,
            displayName = name ?: fallbackName ?: "未命名文件",
            sizeBytes = size?.takeIf { it >= 0L },
            mimeType = mime,
        )
    }

    /** 取得可持久化读授权；失败不影响当前会话的导入。 */
    fun takePersistableReadPermission(uri: Uri): Boolean =
        uri.scheme == ContentResolver.SCHEME_CONTENT && runCatching {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            true
        }.getOrDefault(false)

    /** 导入完整暂存落盘或放弃任务后释放外部读授权，防止长期使用触及系统 128/512 条上限。 */
    fun releasePersistableReadPermission(uri: Uri) {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return
        runCatching {
            resolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun openInput(uri: Uri): InputStream = when (uri.scheme) {
        ContentResolver.SCHEME_CONTENT ->
            resolver.openInputStream(uri) ?: throw IOException("来源文件不可用，请重新分享或重新选择")
        ContentResolver.SCHEME_FILE -> FileInputStream(readableFile(uri))
        else -> throw IOException("不支持的文件地址，请重新分享或重新选择")
    }

    /** 可选随机读取句柄；不支持随机访问的流式 Provider 返回 null，由调用方回退顺序读取。 */
    fun openReadChannel(uri: Uri): ParcelFileDescriptor? = when (uri.scheme) {
        ContentResolver.SCHEME_CONTENT -> runCatching {
            resolver.openFileDescriptor(uri, "r")
        }.getOrNull()
        ContentResolver.SCHEME_FILE -> runCatching {
            ParcelFileDescriptor.open(readableFile(uri), ParcelFileDescriptor.MODE_READ_ONLY)
        }.getOrNull()
        else -> null
    }

    /** 递归枚举 SAF 树下的普通文件，保留相对根目录名与各级子目录路径。 */
    fun listTreeFiles(treeUri: Uri): List<SafTreeFile> {
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootDocumentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
        val rootName = sanitizeFileName(
            queryDocumentDisplayName(rootDocumentUri)
                ?: treeUri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                ?: "导入文件夹",
        )
        data class PendingDirectory(val docId: String, val relativeDirectory: String, val depth: Int)

        val result = mutableListOf<SafTreeFile>()
        val visitedDocIds = mutableSetOf(rootDocId)
        val queue = ArrayDeque<PendingDirectory>()
        queue.add(PendingDirectory(rootDocId, rootName, 0))
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, current.docId)
            val cursor = resolver.query(childrenUri, TREE_CHILD_COLUMNS, null, null, null) ?: continue
            cursor.use { children ->
                val idColumn = children.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                if (idColumn < 0) return@use
                val nameColumn = children.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeColumn = children.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeColumn = children.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                while (children.moveToNext()) {
                    if (children.isNull(idColumn)) continue
                    val docId = children.getString(idColumn)?.takeIf { it.isNotBlank() } ?: continue
                    val displayName = if (nameColumn >= 0 && !children.isNull(nameColumn)) {
                        children.getString(nameColumn)?.takeIf { it.isNotBlank() }
                    } else null
                    val resolvedName = displayName ?: docId
                    val mimeType = if (mimeColumn >= 0 && !children.isNull(mimeColumn)) {
                        children.getString(mimeColumn)
                    } else null
                    if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                        if (current.depth < MAX_TREE_DEPTH && visitedDocIds.add(docId)) {
                            val directoryName = sanitizeFileName(resolvedName)
                            val relativeDirectory = if (current.relativeDirectory.isEmpty()) directoryName
                            else "${current.relativeDirectory}/$directoryName"
                            queue.add(PendingDirectory(docId, relativeDirectory, current.depth + 1))
                        }
                    } else {
                        val sizeBytes = if (sizeColumn >= 0 && !children.isNull(sizeColumn)) {
                            children.getLong(sizeColumn).takeIf { it >= 0L }
                        } else null
                        result += SafTreeFile(
                            uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId),
                            relativeDirectory = current.relativeDirectory,
                            displayName = resolvedName,
                            sizeBytes = sizeBytes,
                            mimeType = mimeType?.takeIf { it.isNotBlank() },
                        )
                    }
                }
            }
        }
        return result
    }

    private fun queryDocumentDisplayName(uri: Uri): String? = runCatching {
        resolver.query(
            uri,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val index = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            if (index >= 0 && !cursor.isNull(index)) cursor.getString(index) else null
        }
    }.getOrNull()

    /**
     * 外部应用可以构造任意 file URI，不能借本应用身份读取自己的私有文件或进程伪文件。
     * 这里仅验证并读取来源，绝不修改来源路径。
     */
    private fun readableFile(uri: Uri): File {
        if ((!uri.authority.isNullOrEmpty() && !uri.authority.equals("localhost", ignoreCase = true)) ||
            uri.path.isNullOrBlank()
        ) {
            throw IOException("无效的文件地址，请重新分享或重新选择")
        }
        val file = File(requireNotNull(uri.path)).canonicalFile
        val protectedRoots = buildList {
            add(File(context.applicationInfo.dataDir).canonicalFile)
            add(context.createDeviceProtectedStorageContext().dataDir.canonicalFile)
            context.getExternalFilesDirs(null).mapNotNullTo(this) { it?.parentFile?.canonicalFile }
            context.externalCacheDirs.mapNotNullTo(this) { it?.parentFile?.canonicalFile }
            context.externalMediaDirs.mapNotNullTo(this) { it?.canonicalFile }
            context.obbDirs.mapNotNullTo(this) { it?.canonicalFile }
            add(File("/proc"))
            add(File("/sys"))
            add(File("/dev"))
        }
        if (protectedRoots.any { root -> file == root || file.path.startsWith(root.path + File.separator) }) {
            throw IOException("不能导入应用私有目录或系统设备文件")
        }
        if (!file.isFile || !file.canRead()) {
            throw IOException("来源文件不可读取，请重新分享或重新选择")
        }
        return file
    }

    private companion object {
        const val MAX_TREE_DEPTH = 16
        val TREE_CHILD_COLUMNS = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
        )
    }
}
