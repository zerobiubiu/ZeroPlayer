package com.privateplayer.data.repository

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StorageUsageCleanupTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `统计覆盖缩略图字幕缓存与三处暂存目录`() {
        val root = temporary.newFolder("storage")
        val thumbnails = directoryWithFile(root, "thumbnails", "a.jpg", 10)
        val subtitleCache = directoryWithFile(root, "subtitles-utf8", "s.srt", 20)
        val temporaryRoot = directoryWithFile(root, "temporary", "legacy.part", 3)
        val stagingRoot = directoryWithFile(root, "import-staging", "stage.part", 5)
        val webRoot = directoryWithFile(root, "web-uploads", "upload.part", 7)

        val sizes = storageUsageSizes(
            thumbnailsRoot = thumbnails,
            subtitleUtf8CacheRoot = subtitleCache,
            temporaryRoot = temporaryRoot,
            importStagingRoot = stagingRoot,
            webUploadsRoot = webRoot,
            measure = { directory ->
                directory.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            },
        )

        assertEquals(30L, sizes.thumbnailBytes)
        assertEquals(15L, sizes.temporaryBytes)
    }

    @Test
    fun `清理三处暂存目录且保护活跃任务与未入库网页上传文件`() {
        val root = temporary.newFolder("cleanup")
        val cacheRoot = File(root, "cache")
        val filesRoot = File(root, "files")
        val temporaryRoot = File(cacheRoot, "temporary").apply { check(mkdirs()) }
        val stagingRoot = File(filesRoot, "import-staging").apply { check(mkdirs()) }
        val webRoot = File(filesRoot, "web-uploads").apply { check(mkdirs()) }

        val activeLegacy = File(temporaryRoot, "task.part").apply { writeText("legacy") }
        val activeLegacyReady = File(temporaryRoot, "task.part.ready").apply { writeText("1") }
        val orphanLegacy = File(temporaryRoot, "orphan.part").apply { writeText("orphan") }
        val finishedLegacy = File(temporaryRoot, "done.part").apply { writeText("done") }
        val nested = File(temporaryRoot, "子目录").apply { check(mkdir()) }
        val nestedActive = File(nested, "处理中.part").apply { writeText("nested") }
        val nestedReady = File(nested, "处理中.part.ready").apply { writeText("nested") }
        val nestedOrphan = File(nested, "孤立.part").apply { writeText("orphan") }

        val activeStaging = File(stagingRoot, "import.part").apply { writeText("import") }
        val activeStagingReady = File(stagingRoot, "import.part.ready").apply { writeText("import") }
        val stagingOrphan = File(stagingRoot, "orphan.part").apply { writeText("orphan") }

        val activeWeb = File(webRoot, "upload.part").apply { writeText("web") }
        val activeWebReady = File(webRoot, "upload.part.ready").apply { writeText("web") }
        val webOrphan = File(webRoot, "orphan.part").apply { writeText("orphan") }
        val activeUploadId = "11111111-1111-1111-1111-111111111111"
        val activeUploadPart = File(webRoot, "$activeUploadId.part").apply { writeText("inflight") }
        val activeUploadJournal = File(webRoot, "$activeUploadId.json").apply { writeText("{}") }
        val activeUploadJournalPending = File(webRoot, "$activeUploadId.json.tmp").apply { writeText("{}") }

        val pendingPaths = listOf(
            "temporary/task.part",
            "temporary/子目录/处理中.part",
            "import-staging/import.part",
            "web-uploads/upload.part",
        )
        val protectedTemporary = protectedStagingPaths(
            root = temporaryRoot.toPath(),
            relativePaths = pendingPaths,
            prefix = "temporary/",
            resolve = { File(cacheRoot, it).toPath() },
        )
        val protectedStaging = protectedStagingPaths(
            root = stagingRoot.toPath(),
            relativePaths = pendingPaths,
            prefix = "import-staging/",
            resolve = { File(filesRoot, it).toPath() },
        )
        val protectedWeb = protectedStagingPaths(
            root = webRoot.toPath(),
            relativePaths = pendingPaths,
            prefix = "web-uploads/",
            resolve = { File(filesRoot, it).toPath() },
        ) + protectedActiveWebUploadPaths(webRoot.toPath(), setOf(activeUploadId))

        assertTrue(clearDirectoryWithProtection(temporaryRoot.toPath(), protectedTemporary))
        assertTrue(clearDirectoryWithProtection(stagingRoot.toPath(), protectedStaging))
        assertTrue(clearDirectoryWithProtection(webRoot.toPath(), protectedWeb))

        assertTrue(temporaryRoot.isDirectory && stagingRoot.isDirectory && webRoot.isDirectory)
        assertTrue(activeLegacy.isFile)
        assertTrue(activeLegacyReady.isFile)
        assertTrue(nested.isDirectory)
        assertTrue(nestedActive.isFile)
        assertTrue(nestedReady.isFile)
        assertFalse(orphanLegacy.exists())
        assertFalse(finishedLegacy.exists())
        assertFalse(nestedOrphan.exists())

        assertTrue(activeStaging.isFile)
        assertTrue(activeStagingReady.isFile)
        assertFalse(stagingOrphan.exists())

        assertTrue(activeWeb.isFile)
        assertTrue(activeWebReady.isFile)
        assertTrue(activeUploadPart.isFile)
        assertTrue(activeUploadJournal.isFile)
        assertTrue(activeUploadJournalPending.isFile)
        assertFalse(webOrphan.exists())
    }

    @Test
    fun `缺失目录视为清理成功而普通文件不是可清理目录`() {
        val root = temporary.newFolder("roots")
        val missing = File(root, "missing").toPath()
        val regularFile = File(root, "not-directory").apply { writeText("x") }
        assertTrue(clearDirectoryWithProtection(missing, emptySet()))
        assertFalse(clearDirectoryWithProtection(regularFile.toPath(), emptySet()))
    }

    private fun directoryWithFile(root: File, directoryName: String, fileName: String, size: Int): File {
        val directory = File(root, directoryName).apply { check(mkdirs()) }
        File(directory, fileName).writeBytes(ByteArray(size))
        return directory
    }
}
