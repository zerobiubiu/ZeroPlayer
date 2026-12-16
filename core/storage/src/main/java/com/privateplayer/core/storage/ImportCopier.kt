package com.privateplayer.core.storage

import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.Channels
import java.nio.channels.FileChannel
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 大文件流式复制。
 *
 * 关键约束：
 * - 复制使用 1 MiB 缓冲区，几 GB / 几十 GB 的文件也不会读入内存；
 * - 断点续传前核对已复制部分（随机读取时抽样头/中/尾），防止来源变化后拼接出损坏文件；
 * - 每次保存断点前同步文件，避免数据库进度领先于磁盘数据；
 * - 每写一批检查协程取消，用户取消能立刻停止 IO；
 * - 结束后 `fsync`，避免进程随后被杀时留下“长度已满但内容未落盘”的临时文件。
 */
@Singleton
class ImportCopier @Inject constructor(
    private val safDocuments: SafDocuments,
    private val storage: PrivateStorage,
) {
    /**
     * @param onProgress 已复制总字节数、来源总大小（未知为 null）
     * @return 最终复制的总字节数
     */
    suspend fun copy(
        uri: Uri,
        target: File,
        alreadyCopied: Long,
        onProgress: suspend (copied: Long, total: Long?) -> Unit,
    ): Long {
        val safFile = safDocuments.query(uri)
        val totalSize = safFile?.sizeBytes
        target.parentFile?.mkdirs()

        val startOffset = if (alreadyCopied > 0L) {
            if (target.isFile && target.length() > alreadyCopied) {
                RandomAccessFile(target, "rw").use { it.setLength(alreadyCopied) }
            }
            alreadyCopied.coerceAtMost(target.length().takeIf { target.isFile } ?: 0L)
        } else {
            if (target.exists()) target.delete()
            0L
        }

        if (startOffset > 0L) {
            val descriptor = safDocuments.openReadChannel(uri)
            if (descriptor != null) {
                ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { fileStream ->
                    val channel = fileStream.channel
                    val seekable = try {
                        channel.position(startOffset)
                        true
                    } catch (_: IOException) {
                        false
                    } catch (_: UnsupportedOperationException) {
                        false
                    }
                    if (seekable) {
                        return resumeFromSeekableChannel(
                            channel = channel,
                            target = target,
                            startOffset = startOffset,
                            totalSize = totalSize,
                            onProgress = onProgress,
                        )
                    }
                }
            }
        }

        safDocuments.openInput(uri).use { source ->
            verifyCopiedPrefix(source, target, startOffset)
            return copyRemaining(source, target, startOffset, totalSize, onProgress)
        }
    }

    /** 续传前核对来源和已有暂存的全部前缀，来源变化时保留暂存并明确失败。 */
    private suspend fun verifyCopiedPrefix(source: InputStream, target: File, offset: Long) {
        if (offset <= 0L) return
        val sourceBuffer = ByteArray(PrivateStorage.COPY_BUFFER_SIZE)
        val existingBuffer = ByteArray(sourceBuffer.size)
        RandomAccessFile(target, "r").use { existing ->
            var remaining = offset
            while (remaining > 0L) {
                currentCoroutineContext().ensureActive()
                val requested = minOf(sourceBuffer.size.toLong(), remaining).toInt()
                var read = 0
                while (read < requested) {
                    val count = source.read(sourceBuffer, read, requested - read)
                    if (count < 0) throw IOException("来源文件长度小于断点位置，请重新分享或重新选择")
                    if (count > 0) read += count
                }
                existing.readFully(existingBuffer, 0, requested)
                for (i in 0 until requested) {
                    if (sourceBuffer[i] != existingBuffer[i]) {
                        throw IOException("来源文件已变化，无法安全续传，请重新分享或重新选择")
                    }
                }
                remaining -= requested
            }
        }
    }

    /**
     * 复制前检查：剩余空间需大于源文件大小 + 预留余量。
     * 大小未知时不拦截，由写入过程中的 IO 异常兜底。
     */
    fun hasEnoughSpace(requiredBytes: Long): Boolean {
        if (requiredBytes <= 0L) return true
        return storage.freeBytes() > requiredBytes + SPACE_HEADROOM_BYTES
    }

    companion object {
        /** 预留 256 MiB，避免把设备写满。 */
        const val SPACE_HEADROOM_BYTES = 256L * 1024 * 1024
    }
}

private const val FSYNC_BYTES_STEP = 64L * 1024 * 1024
private const val FSYNC_TIME_STEP_MS = 10_000L
private const val PROGRESS_TIME_STEP_MS = 500L
internal const val SAMPLE_CHUNK_BYTES = 64 * 1024

private suspend fun copyRemaining(
    source: InputStream,
    target: File,
    startOffset: Long,
    totalSize: Long?,
    onProgress: suspend (copied: Long, total: Long?) -> Unit,
): Long {
    FileOutputStream(target, startOffset > 0L).use { output ->
        val buffer = ByteArray(PrivateStorage.COPY_BUFFER_SIZE)
        var copied = startOffset
        var lastReportedAt = System.currentTimeMillis()
        var lastSynced = startOffset
        var lastSyncedAt = lastReportedAt
        while (true) {
            currentCoroutineContext().ensureActive()
            val read = source.read(buffer)
            if (read < 0) break
            if (read == 0) continue
            output.write(buffer, 0, read)
            copied += read
            val now = System.currentTimeMillis()
            if (copied - lastSynced >= FSYNC_BYTES_STEP || now - lastSyncedAt >= FSYNC_TIME_STEP_MS) {
                output.fd.sync()
                lastSynced = copied
                lastSyncedAt = now
            }
            if (now - lastReportedAt >= PROGRESS_TIME_STEP_MS) {
                lastReportedAt = now
                onProgress(copied, totalSize)
            }
        }
        output.flush()
        output.fd.sync()
        onProgress(copied, totalSize)
        return copied
    }
}

/** 断点续传抽样的起点：前缀不超过 3 个块时全量核对，否则头/中/尾各抽 1 块。 */
internal fun sampleOffsetsForResume(offset: Long, chunkSize: Int = SAMPLE_CHUNK_BYTES): List<Long> {
    require(chunkSize > 0) { "chunkSize must be positive" }
    val chunk = chunkSize.toLong()
    if (offset <= chunk * 3L) return listOf(0L)
    return listOf(
        0L,
        (offset / 2L) - (chunk / 2L),
        offset - chunk,
    )
}

/** 随机读取通道可用时，按头/中/尾抽样核对前缀后从断点直接续读剩余字节。 */
internal suspend fun resumeFromSeekableChannel(
    channel: FileChannel,
    target: File,
    startOffset: Long,
    totalSize: Long?,
    chunkSize: Int = SAMPLE_CHUNK_BYTES,
    onProgress: suspend (copied: Long, total: Long?) -> Unit,
): Long {
    if (totalSize != null && totalSize < startOffset) {
        throw IOException("来源文件长度小于断点位置，请重新分享或重新选择")
    }
    verifySampledPrefix(channel, target, startOffset, chunkSize)
    channel.position(startOffset)
    return copyRemaining(
        source = Channels.newInputStream(channel),
        target = target,
        startOffset = startOffset,
        totalSize = totalSize,
        onProgress = onProgress,
    )
}

private suspend fun verifySampledPrefix(
    source: FileChannel,
    target: File,
    offset: Long,
    chunkSize: Int,
) {
    if (offset <= 0L) return
    val offsets = sampleOffsetsForResume(offset, chunkSize)
    val fullPrefix = offsets.size == 1
    val sourceBuffer = ByteArray(chunkSize)
    val existingBuffer = ByteArray(chunkSize)
    RandomAccessFile(target, "r").use { existing ->
        for (start in offsets) {
            var position = start
            var remaining = if (fullPrefix) offset else minOf(chunkSize.toLong(), offset - start)
            while (remaining > 0L) {
                currentCoroutineContext().ensureActive()
                val requested = minOf(chunkSize.toLong(), remaining).toInt()
                val buffer = ByteBuffer.wrap(sourceBuffer, 0, requested)
                while (buffer.hasRemaining()) {
                    val count = source.read(buffer, position + buffer.position())
                    if (count < 0) throw IOException("来源文件长度小于断点位置，请重新分享或重新选择")
                    if (count == 0) continue
                }
                existing.seek(position)
                existing.readFully(existingBuffer, 0, requested)
                for (i in 0 until requested) {
                    if (sourceBuffer[i] != existingBuffer[i]) {
                        throw IOException("来源文件已变化，无法安全续传，请重新分享或重新选择")
                    }
                }
                position += requested
                remaining -= requested
            }
        }
    }
}
