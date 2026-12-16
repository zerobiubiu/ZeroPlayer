package com.privateplayer.data.webupload

import android.content.Context
import com.privateplayer.core.database.dao.ImportTaskDao
import com.privateplayer.core.storage.ImportCopier
import com.privateplayer.core.storage.PrivateStorage
import com.privateplayer.data.importer.ImportWorkScheduler
import com.privateplayer.data.importer.isWebUpload
import com.privateplayer.data.importer.webUploadFile
import com.privateplayer.data.mapper.failureKind
import com.privateplayer.domain.model.ImportErrorKind
import com.privateplayer.domain.model.ImportTaskState
import com.privateplayer.domain.model.PrivateFileIdentity
import com.privateplayer.domain.model.TrashRetention
import com.privateplayer.domain.repository.FileTreeEntry
import com.privateplayer.domain.repository.FileTreeEntryChangedException
import com.privateplayer.domain.repository.FileTreeRepository
import com.privateplayer.domain.repository.ImportRepository
import com.privateplayer.domain.repository.SettingsRepository
import com.privateplayer.domain.repository.TrashRepository
import com.privateplayer.domain.repository.WebTransferRecord
import com.privateplayer.domain.repository.WebTransferState
import com.privateplayer.domain.usecase.PlaybackStopper
import java.io.BufferedInputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.net.Socket
import java.net.SocketException
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.nio.file.FileAlreadyExistsException
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject

/** 每次服务共用一个请求处理器；文件与首页共用同一棵私有目录树。 */
internal class WebUploadRequestHandler(
    private val context: Context,
    private val initialPath: String,
    private val storage: PrivateStorage,
    private val tasks: ImportTaskDao,
    private val tree: FileTreeRepository,
    private val imports: ImportRepository,
    private val scheduler: ImportWorkScheduler,
    private val accessPin: String? = null,
    private val trash: TrashRepository? = null,
    private val settings: SettingsRepository? = null,
    private val playbackStopper: PlaybackStopper? = null,
    private val onTransfer: (WebTransferRecord) -> Unit,
) {
    private val journal = WebUploadJournal(storage, tasks, scheduler)
    /** 实例级上传互斥，避免跨服务重启遗留状态或误报 409。 */
    private val uploading = AtomicBoolean(false)
    private val authLimiter = AuthAttemptLimiter()

    /** 仅内存存活的一次性登录会话；服务停止后随处理器一起丢弃。 */
    private val sessions = ConcurrentHashMap.newKeySet<String>()

    fun recover() = journal.recover()

    fun handle(socket: Socket) {
        try {
            val input = BufferedInputStream(socket.getInputStream(), 64 * 1024)
            val request = LocalHttpProtocol.readRequest(input)
            val parsed = try {
                URI(request.target)
            } catch (_: Exception) {
                throw BadHttpRequest("请求地址无效")
            }
            val path = parsed.path ?: throw BadHttpRequest("请求地址无效")
            val query = LocalHttpProtocol.queryParameters(parsed.rawQuery)
            if (accessPin != null && !isAuthenticated(request.headers["cookie"])) {
                when {
                    request.method == "POST" && path == "/auth" -> handleAuth(socket, input, request)
                    (request.method == "GET" || request.method == "HEAD") && path == "/" ->
                        respondAuthPage(socket, 401, wrongPin = false, head = request.method == "HEAD")
                    else -> respond(socket, 401, jsonError("需要访问口令"))
                }
                return
            }
            when {
                request.method == "GET" && path == "/" -> asset(socket, "index.html", "text/html; charset=utf-8")
                request.method == "GET" && path == "/app.js" -> asset(socket, "app.js", "text/javascript; charset=utf-8")
                request.method == "GET" && path == "/style.css" -> asset(socket, "style.css", "text/css; charset=utf-8")
                request.method == "GET" && path == "/api/config" ->
                    respond(
                        socket,
                        200,
                        JSONObject(
                            webConfigFields(
                                initialPath = initialPath,
                                freeBytes = runCatching { storage.freeBytes() }.getOrDefault(-1L),
                                pinRequired = accessPin != null,
                            ),
                        ).toString(),
                    )
                request.method == "GET" && path == "/api/files" ->
                    listFiles(socket, query["path"].orEmpty(), directoriesOnly = query["type"] == "directory")
                (request.method == "GET" || request.method == "HEAD") && path == "/api/download" ->
                    download(socket, required(query, "path"), request)
                request.method == "POST" && path == "/api/folders" -> {
                    val entry = runBlocking { tree.createDirectory(query["path"].orEmpty(), required(query, "name")) }
                    respond(socket, 201, entryJson(entry).toString())
                }
                request.method == "POST" && path == "/api/rename" -> {
                    val entry = runBlocking { tree.rename(required(query, "path"), required(query, "name")) }
                    respond(socket, 200, entryJson(entry).toString())
                }
                request.method == "POST" && path == "/api/move" -> {
                    val entry = runBlocking { tree.move(required(query, "path"), required(query, "destination", allowEmpty = true)) }
                    respond(socket, 200, entryJson(entry).toString())
                }
                request.method == "POST" && path == "/api/delete" -> {
                    withWebDeleteTarget(query) { targetPath, identity, isDirectory ->
                        runBlocking {
                            val retention = settings?.observeSettings()?.first()?.storage?.trashRetention
                            deleteWebEntry(
                                targetPath = targetPath,
                                identity = identity,
                                isDirectory = isDirectory,
                                tree = tree,
                                trash = trash,
                                retention = retention,
                                playbackStopper = playbackStopper,
                            )
                        }
                    }
                    respond(socket, 200, JSONObject().put("ok", true).toString())
                }
                request.method == "POST" && path == "/api/uploads" -> upload(socket, input, request, query)
                request.method == "GET" && path == "/api/uploads/batch" -> batchStatus(socket, query["ids"].orEmpty())
                request.method == "POST" && path.startsWith("/api/uploads/") && path.endsWith("/retry") ->
                    retry(socket, path.removePrefix("/api/uploads/").removeSuffix("/retry"))
                (request.method == "GET" || request.method == "HEAD") && path.startsWith("/api/uploads/") && path.endsWith("/download") ->
                    downloadFailed(socket, path.removePrefix("/api/uploads/").removeSuffix("/download"), request)
                request.method == "GET" && path.startsWith("/api/uploads/") -> status(socket, path.removePrefix("/api/uploads/"))
                else -> respond(socket, 404, jsonError("请求不存在"))
            }
        } catch (error: BadHttpRequest) {
            runCatching { respond(socket, 400, jsonError(error.message ?: "请求无效")) }
        } catch (_: EOFException) {
            // 客户端已断开，接收未完成的暂存由 upload 清理。
        } catch (_: SocketException) {
            // 停止服务时会关闭所有连接。
        } catch (error: FileAlreadyExistsException) {
            runCatching { respond(socket, 409, jsonError(error.message ?: "目标已存在")) }
        } catch (error: FileNotFoundException) {
            runCatching { respond(socket, 404, jsonError(error.message ?: "文件不存在")) }
        } catch (error: IllegalArgumentException) {
            runCatching { respond(socket, 400, jsonError(error.message ?: "请求参数无效")) }
        } catch (error: IllegalStateException) {
            runCatching { respond(socket, 409, jsonError(error.message ?: "操作冲突")) }
        } catch (error: FileTreeEntryChangedException) {
            runCatching { respond(socket, 409, jsonError(error.message ?: "文件或文件夹已变化，请重新选择后再删除")) }
        } catch (error: IOException) {
            runCatching { respond(socket, 500, jsonError(error.message ?: "文件传输失败")) }
        } catch (_: Exception) {
            runCatching { respond(socket, 500, jsonError("服务处理失败，请重试")) }
        }
    }

    private fun listFiles(socket: Socket, path: String, directoriesOnly: Boolean = false) {
        val normalized = normalizedDirectory(path)
        val entries = runBlocking { tree.list(normalized) }
        val items = JSONArray()
        entries.forEach { entry ->
            if (!directoriesOnly || entry.isDirectory) items.put(entryJson(entry))
        }
        respond(socket, 200, JSONObject().put("path", normalized).put("entries", items).toString())
    }

    private fun entryJson(entry: FileTreeEntry): JSONObject = JSONObject().apply {
        put("name", entry.name)
        entry.writeWebDeleteTarget { key, value -> put(key, value) }
        put("size", entry.sizeBytes)
        put("modifiedAt", entry.modifiedAt)
        if (!entry.isDirectory) put("isVideo", entry.isVideo)
    }

    private fun normalizedDirectory(path: String): String {
        val directory = runBlocking { tree.requireDirectory(path) }.canonicalFile
        val root = storage.mediaRoot.canonicalFile
        if (directory == root) return ""
        if (!directory.toPath().startsWith(root.toPath())) throw BadHttpRequest("目录超出文件树")
        return root.toPath().relativize(directory.toPath()).toString().replace(File.separatorChar, '/')
    }

    private fun upload(socket: Socket, input: BufferedInputStream, request: LocalHttpRequest, query: Map<String, String>) {
        if (!uploading.compareAndSet(false, true)) {
            respond(socket, 409, jsonError("已有文件正在上传，请稍后重试"))
            return
        }
        var temp: File? = null
        var entry: WebUploadJournal.Entry? = null
        var journalPrepared = false
        var complete = false
        var accepted = false
        var record: WebTransferRecord? = null
        try {
            val name = validateUploadName(required(query, "name"))
            val directory = normalizedDirectory(query["path"].orEmpty())
            val length = requestContentLength(request.headers["content-length"])
            if (length == null) {
                respond(socket, 411, jsonError("需要有效的文件大小"))
                return
            }
            if (!storage.ensureLayout()) throw IOException("无法创建应用存储目录")
            val available = storage.freeBytes()
            if (length > 0L && (available <= ImportCopier.SPACE_HEADROOM_BYTES ||
                    length > available - ImportCopier.SPACE_HEADROOM_BYTES)) {
                respond(socket, 507, jsonError("手机存储空间不足"))
                return
            }
            val id = UUID.randomUUID().toString()
            val targetName = uniqueUploadName(directory, name)
            val targetPath = if (directory.isEmpty()) targetName else "$directory/$targetName"
            val mimeType = request.headers["content-type"]?.substringBefore(';')?.trim()?.takeIf { it.isNotEmpty() }
            val journalEntry = WebUploadJournal.Entry(id, targetName, targetPath, length, mimeType)
            entry = journalEntry
            journal.begin(id)
            journal.prepare(journalEntry)
            journalPrepared = true
            val staging = storage.webUploadFile(id)
            if (!staging.createNewFile()) throw IOException("无法创建上传暂存文件")
            temp = staging
            record = WebTransferRecord(id, targetName, length, 0L, WebTransferState.RECEIVING)
            onTransfer(record!!)
            if (request.headers["expect"]?.equals("100-continue", ignoreCase = true) == true) {
                socket.getOutputStream().write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray(StandardCharsets.US_ASCII))
                socket.getOutputStream().flush()
            }
            FileOutputStream(staging).use { output ->
                val buffer = ByteArray(PrivateStorage.COPY_BUFFER_SIZE)
                var remaining = length
                var lastReport = 0L
                while (remaining > 0L) {
                    if (socket.isClosed) throw SocketException("服务已停止")
                    val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                    if (read < 0) throw EOFException("上传未完成")
                    if (read == 0) continue
                    output.write(buffer, 0, read)
                    remaining -= read
                    val now = System.nanoTime()
                    if (remaining == 0L || now - lastReport >= PROGRESS_INTERVAL_NANOS) {
                        record = record!!.copy(receivedBytes = length - remaining)
                        onTransfer(record!!)
                        lastReport = now
                    }
                }
                complete = true
                output.flush()
                output.fd.sync()
            }
            // 收满以后即使服务关闭也完成入库；收到的文件不能因连接断开丢失。
            journal.insert(journalEntry)
            journal.remove(id)
            accepted = true
            record = record!!.copy(receivedBytes = length, state = WebTransferState.IMPORTING, taskId = id)
            onTransfer(record!!)
            runCatching { scheduler.schedule(id) }
            respond(socket, 202, JSONObject().put("taskId", id).toString())
        } catch (error: Exception) {
            if (!accepted && record != null) {
                val canceled = !complete && (error is EOFException || error is SocketException)
                val message = if (complete) "已接收的文件已保留，可重新启动服务恢复导入" else
                    (error.message ?: "接收文件失败")
                onTransfer(record!!.copy(
                    state = if (canceled) WebTransferState.CANCELED else WebTransferState.FAILED,
                    message = message,
                ))
            }
            throw error
        } finally {
            if (!complete) {
                temp?.delete()
                if (journalPrepared) entry?.let { journal.remove(it.id) }
            }
            entry?.let { journal.end(it.id) }
            uploading.set(false)
        }
    }

    /** 名称预先避让已提交文件和未完成任务；只读目录文件名和未完成任务，避免全列目录 lstat 与全表扫库。 */
    private fun uniqueUploadName(directory: String, name: String): String {
        val existing = runBlocking {
            val dir = tree.requireDirectory(directory)
            val fileNames = dir.list().orEmpty().toList()
            val taskNames = tasks.findNonTerminal().asSequence()
                .map { it.targetFileName }
                .filter { it.substringBeforeLast('/', "") == directory }
                .map { it.substringAfterLast('/') }
                .toList()
            (fileNames + taskNames).mapTo(HashSet()) { it.lowercase(Locale.ROOT) }
        }
        return availableUploadName(name, existing)
    }

    private fun batchStatus(socket: Socket, rawIds: String) {
        val ids = rawIds.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(100)
        val statuses = JSONObject()
        runBlocking {
            ids.forEach { id ->
                val task = findWebTask(id)
                if (task != null) {
                    val failure = task.failureKind
                    val message = taskMessage(failure, task.errorMessage)
                    statuses.put(
                        id,
                        JSONObject().put("state", task.state)
                            .put("errorMessage", message ?: JSONObject.NULL)
                            .put("canRetry", failure?.canRetry == true)
                            .put("bytesCopied", task.bytesCopied)
                            .put("sizeBytes", task.sizeBytes),
                    )
                }
            }
        }
        respond(socket, 200, JSONObject().put("tasks", statuses).toString())
    }

    private fun status(socket: Socket, id: String) {
        if (runCatching { UUID.fromString(id).toString() }.getOrNull() != id) {
            respond(socket, 404, jsonError("任务不存在"))
            return
        }
        val task = runBlocking { tasks.findById(id) }
        if (task == null || !task.isWebUpload()) {
            respond(socket, 404, jsonError("任务不存在"))
            return
        }
        val failure = task.failureKind
        val message = taskMessage(failure, task.errorMessage)
        val body = JSONObject().put("state", task.state)
            .put("errorMessage", message ?: JSONObject.NULL)
            .put("canRetry", failure?.canRetry == true)
            .put("bytesCopied", task.bytesCopied)
            .put("sizeBytes", task.sizeBytes)
        respond(socket, 200, body.toString())
    }

    private fun retry(socket: Socket, id: String) {
        val task = findWebTask(id)
        if (task == null) {
            respond(socket, 404, jsonError("任务不存在"))
            return
        }
        if (task.state != ImportTaskState.FAILED.name) {
            respond(socket, 409, jsonError("只有失败的任务可以重试"))
            return
        }
        runBlocking { imports.retry(id) }
        val current = findWebTask(id)
        if (current == null) {
            respond(socket, 404, jsonError("任务已被移除"))
        } else if (current.state == ImportTaskState.FAILED.name || current.state == ImportTaskState.CANCELED.name) {
            val reason = taskMessage(current.failureKind, current.errorMessage)
            respond(socket, 409, jsonError(reason ?: "任务状态已变化，无法重试"))
        } else {
            respond(socket, 202, JSONObject().put("taskId", id).toString())
        }
    }

    private fun taskMessage(failure: ImportErrorKind?, raw: String?): String? =
        if (failure == null) raw else failure.diagnostic(raw) ?: context.getString(failure.messageRes)

    private fun downloadFailed(socket: Socket, id: String, request: LocalHttpRequest) {
        val task = findWebTask(id)
        if (task == null) {
            respond(socket, 404, jsonError("任务不存在"))
            return
        }
        if (task.state != ImportTaskState.FAILED.name) {
            respond(socket, 409, jsonError("只有失败任务的暂存文件可以下载"))
            return
        }
        try {
            // 打开文件后持有只读句柄；并发导入完成时解除链接不会影响已开始的下载。
            streamFile(socket, storage.webUploadFile(id), task.displayName, request)
        } catch (_: FileNotFoundException) {
            respond(socket, 409, jsonError("暂存文件已不可用，任务可能已完成或正在重试"))
        }
    }

    private fun findWebTask(id: String): com.privateplayer.core.database.entity.ImportTaskEntity? {
        if (runCatching { UUID.fromString(id).toString() }.getOrNull() != id) return null
        return runBlocking { tasks.findById(id) }?.takeIf { it.isWebUpload() }
    }

    private fun download(socket: Socket, path: String, request: LocalHttpRequest) {
        val (file, displayName) = runBlocking {
            val found = tree.find(path)
            val opened = tree.openForRead(path)
            opened to (found?.name ?: opened.name)
        }
        streamFile(socket, file, displayName, request)
    }

    private fun streamFile(socket: Socket, file: File, displayName: String, request: LocalHttpRequest) {
        val input = FileInputStream(file)
        try {
            val totalLength = input.channel.size()
            val encodedName = URLEncoder.encode(displayName, "UTF-8").replace("+", "%20").replace("*", "%2A")
            val asciiName = asciiFallbackFileName(displayName)
            val disposition = "Content-Disposition: attachment; filename=\"$asciiName\"; filename*=UTF-8''$encodedName\r\n" +
                "Accept-Ranges: bytes\r\n"
            val range = parseSingleByteRange(request.headers["range"], totalLength)
            if (range is ParsedByteRange.Unsatisfiable) {
                val headers = responseHeaders(416, "application/json; charset=utf-8", 0L, "Content-Range: bytes */$totalLength\r\n")
                socket.getOutputStream().apply {
                    write(headers.toByteArray(StandardCharsets.US_ASCII))
                    flush()
                }
                return
            }
            val code: Int
            val start: Long
            val sendLength: Long
            val extraHeaders: String
            if (range is ParsedByteRange.Single) {
                code = 206
                start = range.start
                sendLength = range.endInclusive - range.start + 1L
                extraHeaders = "${disposition}Content-Range: bytes ${range.start}-${range.endInclusive}/$totalLength\r\n"
            } else {
                code = 200
                start = 0L
                sendLength = totalLength
                extraHeaders = disposition
            }
            val headers = responseHeaders(code, "application/octet-stream", sendLength, extraHeaders)
            val output = socket.getOutputStream()
            try {
                output.write(headers.toByteArray(StandardCharsets.US_ASCII))
                if (request.method != "HEAD") {
                    if (start > 0L) input.channel.position(start)
                    val buffer = ByteArray(PrivateStorage.COPY_BUFFER_SIZE)
                    var remaining = sendLength
                    while (remaining > 0L) {
                        if (socket.isClosed) throw SocketException("服务已停止")
                        val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                        if (count < 0) throw EOFException("下载文件已变更")
                        if (count == 0) continue
                        output.write(buffer, 0, count)
                        remaining -= count
                    }
                }
                output.flush()
            } catch (_: IOException) {
                // 已开始发送附件，不能再向同一响应追加 JSON 错误。
            }
        } finally {
            runCatching { input.close() }
        }
    }

    private fun asset(socket: Socket, file: String, type: String) {
        val content = context.assets.open("web-upload/$file").use { it.readBytes() }
        respond(socket, 200, content, type)
    }

    private fun isAuthenticated(cookieHeader: String?): Boolean {
        if (cookieHeader.isNullOrBlank()) return false
        return cookieHeader.split(';').any { part ->
            val trimmed = part.trim()
            trimmed.startsWith("zp_session=") &&
                sessions.contains(trimmed.removePrefix("zp_session="))
        }
    }

    private fun handleAuth(socket: Socket, input: BufferedInputStream, request: LocalHttpRequest) {
        val remoteIp = socket.inetAddress?.hostAddress ?: "unknown"
        if (authLimiter.isLocked(remoteIp)) {
            respondAuthPage(socket, 429, wrongPin = false, head = false, locked = true)
            return
        }
        val length = requestContentLength(request.headers["content-length"])
        if (length == null || length > MAX_AUTH_BODY_BYTES) {
            respondAuthPage(socket, 401, wrongPin = true, head = false)
            return
        }
        val bodyBytes = ByteArray(length.toInt())
        var offset = 0
        while (offset < bodyBytes.size) {
            val read = input.read(bodyBytes, offset, bodyBytes.size - offset)
            if (read < 0) throw EOFException("登录请求未完整接收")
            if (read == 0) continue
            offset += read
        }
        val pin = normalizeAuthPin(runCatching {
            LocalHttpProtocol.queryParameters(String(bodyBytes, StandardCharsets.UTF_8))["pin"]
        }.getOrNull())
        val expected = accessPin
        val matched = pin != null && expected != null &&
            MessageDigest.isEqual(pin.toByteArray(StandardCharsets.UTF_8), expected.toByteArray(StandardCharsets.UTF_8))
        if (!matched) {
            if (authLimiter.recordFailure(remoteIp)) {
                respondAuthPage(socket, 429, wrongPin = false, head = false, locked = true)
            } else {
                respondAuthPage(socket, 401, wrongPin = true, head = false)
            }
            return
        }
        authLimiter.recordSuccess(remoteIp)
        val token = UUID.randomUUID().toString()
        sessions += token
        val headers = "Set-Cookie: zp_session=$token; HttpOnly; SameSite=Strict; Path=/; Max-Age=86400\r\n" +
            "Location: /\r\n"
        respond(socket, 303, ByteArray(0), "text/plain; charset=utf-8", extra = headers)
    }

    private fun respondAuthPage(socket: Socket, code: Int, wrongPin: Boolean, head: Boolean, locked: Boolean = false) {
        val errorText = when {
            locked -> "口令尝试次数过多，请 60 秒后重试。"
            wrongPin -> "口令不正确，请查看手机上的 6 位访问口令。"
            else -> null
        }
        val error = errorText?.let { """<p class="error" role="alert">$it</p>""" } ?: ""
        val html = """
            <!doctype html>
            <html lang="zh-CN">
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width, initial-scale=1">
              <meta name="color-scheme" content="light dark">
              <title>访问口令 - ZeroPlayer</title>
              <style>
                :root {
                  color-scheme: light dark;
                  --bg: #0f0e14;
                  --surface: #181720;
                  --surface-subtle: #201f2b;
                  --text: #f1eef7;
                  --text-secondary: #a9a4bd;
                  --text-tertiary: #9a95b0;
                  --border: #2c2a3a;
                  --border-strong: #434058;
                  --primary: #a99bff;
                  --primary-hover: #c3b8ff;
                  --on-primary: #1a104b;
                  --error: #fda4af;
                  --error-soft: #35181e;
                  --error-border: #632833;
                  --prism-base: #f5f3ff;
                  --prism-violet: #9e8fff;
                  --prism-amber: #f9cd5e;
                  --shadow-card: 0 1px 0 rgb(255 255 255 / 3%) inset, 0 12px 28px -16px rgb(0 0 0 / 50%);
                }
                @media (prefers-color-scheme: light) {
                  :root {
                    --bg: #f6f4fb;
                    --surface: #ffffff;
                    --surface-subtle: #f7f5fc;
                    --text: #1a1824;
                    --text-secondary: #58546b;
                    --text-tertiary: #625d76;
                    --border: #e4e0ef;
                    --border-strong: #c9c3dc;
                    --primary: #5b4bce;
                    --primary-hover: #4737b4;
                    --on-primary: #ffffff;
                    --error: #b42318;
                    --error-soft: #fef0ee;
                    --error-border: #f8cbc6;
                    --prism-base: #231a48;
                    --prism-violet: #5b4bce;
                    --prism-amber: #eba524;
                    --shadow-card: 0 1px 2px rgb(26 24 36 / 4%), 0 10px 26px -14px rgb(43 32 96 / 10%);
                  }
                }
                * { box-sizing: border-box; }
                body {
                  margin: 0;
                  min-height: 100vh;
                  display: grid;
                  place-items: center;
                  padding: 24px;
                  background: var(--bg);
                  color: var(--text);
                  font-family: system-ui, -apple-system, BlinkMacSystemFont, "Segoe UI", "PingFang SC", "Microsoft YaHei", sans-serif;
                  -webkit-font-smoothing: antialiased;
                }
                main {
                  width: min(100%, 380px);
                  padding: 28px;
                  border: 1px solid var(--border);
                  border-radius: 16px;
                  background: var(--surface);
                  box-shadow: var(--shadow-card);
                }
                .brand { display: flex; align-items: center; gap: 10px; margin-bottom: 20px; }
                .brand-mark { width: 34px; height: 34px; flex-shrink: 0; }
                .brand-mark .prism-base { fill: var(--prism-base); }
                .brand-mark .prism-violet { fill: var(--prism-violet); }
                .brand-mark .prism-amber { fill: var(--prism-amber); }
                .brand-name { margin: 0; font-size: 17px; font-weight: 700; letter-spacing: -0.015em; line-height: 1.25; color: var(--text); }
                .brand-subtitle { margin: 2px 0 0; font-size: 13px; font-weight: 500; color: var(--text-secondary); }
                h1 { margin: 0 0 8px; font-size: 22px; font-weight: 700; letter-spacing: -0.01em; }
                .lead { margin: 0 0 20px; color: var(--text-secondary); font-size: 14px; line-height: 1.6; }
                .error {
                  margin: 0 0 16px;
                  padding: 10px 12px;
                  border: 1px solid var(--error-border);
                  border-radius: 10px;
                  background: var(--error-soft);
                  color: var(--error);
                  font-size: 13px;
                  line-height: 1.5;
                }
                label { display: block; margin-bottom: 8px; font-size: 13px; font-weight: 600; color: var(--text-secondary); }
                input {
                  width: 100%;
                  min-height: 52px;
                  padding: 8px 12px;
                  border: 1px solid var(--border-strong);
                  border-radius: 10px;
                  background: var(--surface-subtle);
                  color: var(--text);
                  font: inherit;
                  font-size: 24px;
                  letter-spacing: 0.35em;
                  text-align: center;
                }
                input:focus {
                  outline: 2px solid var(--primary);
                  outline-offset: 2px;
                  border-color: var(--primary);
                  background: var(--surface);
                }
                button {
                  width: 100%;
                  min-height: 48px;
                  margin-top: 16px;
                  padding: 10px 16px;
                  border: 0;
                  border-radius: 10px;
                  background: var(--primary);
                  color: var(--on-primary);
                  font: inherit;
                  font-size: 15px;
                  font-weight: 600;
                  cursor: pointer;
                }
                @media (hover: hover) {
                  button:hover { background: var(--primary-hover); }
                }
                @media (forced-colors: active) {
                  input:focus,
                  button:focus-visible {
                    outline: 2px solid Highlight;
                    outline-offset: 2px;
                  }
                }
              </style>
            </head>
            <body>
              <main>
                <div class="brand">
                  <svg class="brand-mark" viewBox="28 24 56 60" fill="none" aria-hidden="true">
                    <path class="prism-base" d="M 40.5 78.076 A 3.2 3.2 0 0 1 35.7 75.304 L 35.7 48.284 A 1.8 1.8 0 0 1 38.4 46.725 L 48 52.268 A 1.8 1.8 0 0 1 48.9 53.827 L 48.9 72.187 A 1.8 1.8 0 0 1 48 73.745 Z"/>
                    <path class="prism-violet" d="M 35.7 32.696 A 3.2 3.2 0 0 1 40.5 29.924 L 63.9 43.434 A 1.8 1.8 0 0 1 63.9 46.552 L 54.3 52.095 A 1.8 1.8 0 0 1 52.5 52.095 L 36.6 42.915 A 1.8 1.8 0 0 1 35.7 41.356 Z"/>
                    <path class="prism-amber" d="M 77.4 51.229 A 3.2 3.2 0 0 1 77.4 56.771 L 54 70.281 A 1.8 1.8 0 0 1 51.3 68.722 L 51.3 57.637 A 1.8 1.8 0 0 1 52.2 56.078 L 68.1 46.899 A 1.8 1.8 0 0 1 69.9 46.899 Z"/>
                  </svg>
                  <div>
                    <p class="brand-name">ZeroPlayer</p>
                    <p class="brand-subtitle">Wi-Fi 文件传输</p>
                  </div>
                </div>
                <h1>访问口令</h1>
                <p class="lead">请输入手机 Wi-Fi 导入面板上显示的 6 位访问口令，支持直接粘贴 6 位数字，空格会自动清理。</p>
                $error
                <form method="post" action="/auth">
                  <label for="pin">访问口令</label>
                  <input id="pin" name="pin" type="text" inputmode="numeric" pattern="[0-9\s]{6,10}" maxlength="10"
                         autocomplete="one-time-code" autofocus required>
                  <button type="submit">继续</button>
                </form>
              </main>
            </body>
            </html>
        """.trimIndent()
        val bytes = html.toByteArray(StandardCharsets.UTF_8)
        respond(
            socket, code, if (head) ByteArray(0) else bytes, "text/html; charset=utf-8",
            extra = if (code == 429) "Retry-After: 60\r\n" else "",
            csp = AUTH_PAGE_CSP, declaredLength = bytes.size.toLong(),
        )
    }

    private fun jsonError(message: String): String = JSONObject().put("error", message).toString()

    private fun respond(socket: Socket, code: Int, body: String) =
        respond(socket, code, body.toByteArray(StandardCharsets.UTF_8), "application/json; charset=utf-8")

    private fun respond(
        socket: Socket,
        code: Int,
        body: ByteArray,
        type: String,
        extra: String = "",
        csp: String = DEFAULT_WEB_CSP,
        declaredLength: Long = body.size.toLong(),
    ) {
        val headers = responseHeaders(code, type, declaredLength, extra, csp)
        socket.getOutputStream().apply {
            write(headers.toByteArray(StandardCharsets.US_ASCII))
            if (body.isNotEmpty()) write(body)
            flush()
        }
    }

    companion object {
        private const val PROGRESS_INTERVAL_NANOS = 200_000_000L
        private const val MAX_AUTH_BODY_BYTES = 512L
    }
}

internal fun normalizeAuthPin(raw: String?): String? = raw?.replace(" ", "")?.trim()

internal fun webConfigFields(initialPath: String, freeBytes: Long, pinRequired: Boolean): Map<String, Any> =
    linkedMapOf(
        "initialPath" to initialPath,
        "freeBytes" to freeBytes,
        "pinRequired" to pinRequired,
    )

internal class AuthAttemptState {
    var failures: Int = 0
    var lockedUntilNanos: Long = 0L
}

/** 按客户端地址累计口令失败；连续失败达到阈值后锁定冷却，避免无限尝试。 */
internal class AuthAttemptLimiter(
    private val maxFailures: Int = 5,
    private val lockNanos: Long = 60L * 1_000_000_000L,
    private val clock: () -> Long = System::nanoTime,
) {
    private val attempts = ConcurrentHashMap<String, AuthAttemptState>()

    fun isLocked(key: String): Boolean {
        val state = attempts[key] ?: return false
        synchronized(state) {
            val lockedUntil = state.lockedUntilNanos
            if (lockedUntil == 0L) return false
            if (clock() < lockedUntil) return true
            state.lockedUntilNanos = 0L
            state.failures = 0
            return false
        }
    }

    /** 记录一次口令错误；返回记录后是否进入锁定。 */
    fun recordFailure(key: String): Boolean {
        val state = attempts.computeIfAbsent(key) { AuthAttemptState() }
        synchronized(state) {
            val now = clock()
            if (state.lockedUntilNanos != 0L) {
                if (now < state.lockedUntilNanos) return true
                state.lockedUntilNanos = 0L
                state.failures = 0
            }
            state.failures++
            if (state.failures >= maxFailures) {
                state.lockedUntilNanos = now + lockNanos
                return true
            }
            return false
        }
    }

    fun recordSuccess(key: String) {
        attempts.remove(key)
    }
}

internal suspend fun deleteWebEntry(
    targetPath: String,
    identity: PrivateFileIdentity,
    isDirectory: Boolean,
    tree: FileTreeRepository,
    trash: TrashRepository?,
    retention: TrashRetention?,
    playbackStopper: PlaybackStopper?,
) {
    playbackStopper?.stopIfAffected(targetPath)
    if (trash != null && retention != TrashRetention.IMMEDIATE) {
        val parentPath = targetPath.substringBeforeLast('/', "")
        val entry = tree.list(parentPath).firstOrNull {
            it.path == targetPath && it.identity == identity && it.isDirectory == isDirectory
        } ?: throw FileTreeEntryChangedException()
        val result = trash.moveToTrash(listOf(entry))
        if (targetPath in result.changedTargets) throw FileTreeEntryChangedException()
        if (result.succeeded.isEmpty()) {
            val reason = result.failed.firstOrNull { it.first == targetPath }?.second
                ?: result.failed.firstOrNull()?.second
            if (reason != null) throw IOException(reason)
            throw FileNotFoundException("文件不存在")
        }
    } else {
        tree.delete(targetPath, identity, isDirectory)
    }
}

private fun required(query: Map<String, String>, key: String, allowEmpty: Boolean = false): String {
    val value = query[key] ?: throw BadHttpRequest("缺少参数：$key")
    if (!allowEmpty && value.isEmpty()) throw BadHttpRequest("参数不能为空：$key")
    return value
}

/** 这四个列表字段也是删除请求的参数；身份不经过 JSON 数字，避免浏览器丢失低位。 */
internal inline fun FileTreeEntry.writeWebDeleteTarget(put: (String, String) -> Unit) {
    put("path", path)
    put("type", if (isDirectory) "directory" else "file")
    put("device", identity.device.toString())
    put("inode", identity.inode.toString())
}

internal inline fun withWebDeleteTarget(
    query: Map<String, String>,
    delete: (String, PrivateFileIdentity, Boolean) -> Unit,
) {
    val path = required(query, "path")
    val isDirectory = when (required(query, "type")) {
        "file" -> false
        "directory" -> true
        else -> throw BadHttpRequest("文件类型无效")
    }
    val identity = PrivateFileIdentity(
        device = requiredIdentityPart(query, "device"),
        inode = requiredIdentityPart(query, "inode"),
    )
    delete(path, identity, isDirectory)
}

private fun requiredIdentityPart(query: Map<String, String>, key: String): Long =
    required(query, key).toLongOrNull() ?: throw BadHttpRequest("文件身份无效：$key")
