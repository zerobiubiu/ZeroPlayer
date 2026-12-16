package com.privateplayer.core.storage

import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.RandomAccessFile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ImportCopierFastResumeTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `小偏移返回单个零点并全量校验`() {
        assertEquals(listOf(0L), sampleOffsetsForResume(0L))
        assertEquals(listOf(0L), sampleOffsetsForResume(1L))
        assertEquals(listOf(0L), sampleOffsetsForResume(SAMPLE_CHUNK_BYTES.toLong()))
        assertEquals(listOf(0L), sampleOffsetsForResume(SAMPLE_CHUNK_BYTES.toLong() * 3L))
    }

    @Test
    fun `大偏移返回升序且互不重叠的头中尾抽样点`() {
        val chunk = SAMPLE_CHUNK_BYTES.toLong()
        val boundary = chunk * 3L + 1L
        assertEquals(
            listOf(0L, chunk, boundary - chunk),
            sampleOffsetsForResume(boundary),
        )

        val offset = 10L * 1024 * 1024 * 1024
        val offsets = sampleOffsetsForResume(offset)
        assertEquals(3, offsets.size)
        assertEquals(0L, offsets[0])
        assertEquals(offset / 2L - chunk / 2L, offsets[1])
        assertEquals(offset - chunk, offsets[2])
        assertTrue(offsets.all { it >= 0L })
        assertTrue(offsets.zipWithNext().all { (left, right) -> left < right })
        assertTrue(offsets[1] >= chunk)
        assertTrue(offsets[2] >= offsets[1] + chunk)
        assertTrue(offsets[2] + chunk <= offset)
    }

    @Test
    fun `自定义块大小时仍保持三抽样点非重叠`() {
        assertEquals(listOf(0L), sampleOffsetsForResume(48L, 16))
        val offsets = sampleOffsetsForResume(49L, 16)
        assertEquals(listOf(0L, 16L, 33L), offsets)
        assertTrue(offsets[2] >= offsets[1] + 16)
    }

    @Test
    fun `未篡改时从断点快速续传并完整拼接一致`() {
        val chunk = SAMPLE_CHUNK_BYTES.toLong()
        val startOffset = chunk * 3L + 20_000L
        val totalSize = startOffset + 30_000L
        val sourceBytes = ByteArray(totalSize.toInt()) { index -> ((index * 37 + 11) % 251).toByte() }
        val directory = temporary.newFolder("resume")
        val source = File(directory, "source.bin").apply { writeBytes(sourceBytes) }
        val target = File(directory, "target.bin").apply { writeBytes(sourceBytes.copyOf(startOffset.toInt())) }
        val progress = mutableListOf<Pair<Long, Long?>>()

        val copied = runBlocking {
            FileInputStream(source).channel.use { channel ->
                resumeFromSeekableChannel(
                    channel = channel,
                    target = target,
                    startOffset = startOffset,
                    totalSize = totalSize,
                    onProgress = { done, total -> progress += done to total },
                )
            }
        }

        assertEquals(totalSize, copied)
        assertEquals(totalSize, target.length())
        assertArrayEquals(sourceBytes, target.readBytes())
        assertEquals(totalSize, progress.last().first)
        assertEquals(totalSize, progress.last().second ?: -1L)
    }

    @Test
    fun `大文件头中尾任一段篡改均拒绝续传`() {
        val chunk = SAMPLE_CHUNK_BYTES.toLong()
        val startOffset = chunk * 3L + 20_000L
        val totalSize = startOffset + 30_000L
        val sourceBytes = ByteArray(totalSize.toInt()) { index -> ((index * 53 + 7) % 251).toByte() }
        val offsets = sampleOffsetsForResume(startOffset)
        assertEquals(3, offsets.size)
        val tamperPositions = listOf(
            1024L,
            offsets[1] + chunk / 2L,
            offsets[2] + chunk / 2L,
        )

        tamperPositions.forEachIndexed { index, tamperPosition ->
            val directory = temporary.newFolder("tamper-$index")
            val source = File(directory, "source.bin").apply { writeBytes(sourceBytes) }
            val target = File(directory, "target.bin").apply { writeBytes(sourceBytes.copyOf(startOffset.toInt())) }
            RandomAccessFile(source, "rw").use { file ->
                file.seek(tamperPosition)
                val original = file.read()
                file.seek(tamperPosition)
                file.write(original xor 0xFF)
            }

            val error = assertThrows(IOException::class.java) {
                runBlocking {
                    FileInputStream(source).channel.use { channel ->
                        resumeFromSeekableChannel(
                            channel = channel,
                            target = target,
                            startOffset = startOffset,
                            totalSize = totalSize,
                            onProgress = { _, _ -> },
                        )
                    }
                }
            }
            assertEquals("来源文件已变化，无法安全续传，请重新分享或重新选择", error.message)
            assertEquals(startOffset, target.length())
            assertArrayEquals(sourceBytes.copyOf(startOffset.toInt()), target.readBytes())
        }
    }

    @Test
    fun `小文件在全量校验阶段拒绝前缀篡改`() {
        val startOffset = 100_000L
        val totalSize = startOffset + 20_000L
        val sourceBytes = ByteArray(totalSize.toInt()) { index -> ((index * 17 + 5) % 251).toByte() }
        val directory = temporary.newFolder("small-tamper")
        val source = File(directory, "source.bin").apply { writeBytes(sourceBytes) }
        val target = File(directory, "target.bin").apply { writeBytes(sourceBytes.copyOf(startOffset.toInt())) }
        RandomAccessFile(source, "rw").use { file ->
            file.seek(startOffset - 100L)
            val original = file.read()
            file.seek(startOffset - 100L)
            file.write(original xor 0xFF)
        }

        val error = assertThrows(IOException::class.java) {
            runBlocking {
                FileInputStream(source).channel.use { channel ->
                    resumeFromSeekableChannel(
                        channel = channel,
                        target = target,
                        startOffset = startOffset,
                        totalSize = totalSize,
                        onProgress = { _, _ -> },
                    )
                }
            }
        }
        assertEquals("来源文件已变化，无法安全续传，请重新分享或重新选择", error.message)
    }

    @Test
    fun `来源长度小于断点位置时明确失败`() {
        val startOffset = 300_000L
        val directory = temporary.newFolder("short-source")
        val sourceBytes = ByteArray(200_000) { index -> (index % 251).toByte() }
        val source = File(directory, "source.bin").apply { writeBytes(sourceBytes) }
        val target = File(directory, "target.bin").apply { writeBytes(ByteArray(startOffset.toInt())) }

        val error = assertThrows(IOException::class.java) {
            runBlocking {
                FileInputStream(source).channel.use { channel ->
                    resumeFromSeekableChannel(
                        channel = channel,
                        target = target,
                        startOffset = startOffset,
                        totalSize = sourceBytes.size.toLong(),
                        onProgress = { _, _ -> },
                    )
                }
            }
        }
        assertEquals("来源文件长度小于断点位置，请重新分享或重新选择", error.message)
    }
}
