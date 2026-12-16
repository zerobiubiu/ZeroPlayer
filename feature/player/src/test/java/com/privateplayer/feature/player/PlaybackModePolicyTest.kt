package com.privateplayer.feature.player

import com.privateplayer.domain.model.AppSettings
import com.privateplayer.domain.model.PlayMode as DomainPlayMode
import com.privateplayer.domain.repository.SettingsRepository
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackModePolicyTest {
    @Test
    fun `PlayMode 与领域枚举统一`() {
        assertEquals(DomainPlayMode.REPEAT_ONE, PlayMode.REPEAT_ONE)
        assertEquals(DomainPlayMode.REPEAT_ALL, PlayMode.REPEAT_ALL)
    }

    @Test
    fun `顺序播放由 autoPlayNext 控制而循环模式不被静默吞掉`() {
        assertEquals(EndedAction.Stop, decideEndedAction(PlayMode.SEQUENTIAL, false, 3, 0) { 0 })
        assertEquals(EndedAction.PlayIndex(1), decideEndedAction(PlayMode.SEQUENTIAL, true, 3, 0) { 0 })
        assertEquals(EndedAction.Stop, decideEndedAction(PlayMode.SEQUENTIAL, true, 3, 2) { 0 })

        assertEquals(EndedAction.RepeatCurrent, decideEndedAction(PlayMode.REPEAT_ONE, false, 3, 1) { 0 })
        assertEquals(EndedAction.PlayIndex(0), decideEndedAction(PlayMode.REPEAT_ALL, false, 3, 2) { 0 })
        assertEquals(EndedAction.PlayIndex(2), decideEndedAction(PlayMode.REPEAT_ALL, false, 3, 1) { 0 })
        assertEquals(EndedAction.PlayIndex(2), decideEndedAction(PlayMode.SHUFFLE, false, 3, 0) { 2 })
        assertEquals(EndedAction.Stop, decideEndedAction(PlayMode.REPEAT_ALL, false, 0, 0) { 0 })
    }

    @Test
    fun `队列首尾项的上下集可用性按模式计算`() {
        val queue = listOf(QueueItem(1L, "a.mp4"), QueueItem(2L, "b.mp4"))
        val last = PlayerUiState(queue = queue, queueIndex = 1, playMode = PlayMode.SEQUENTIAL)
        assertFalse(last.hasNext)
        assertTrue(last.hasPrevious)

        val first = last.copy(queueIndex = 0)
        assertTrue(first.hasNext)
        assertFalse(first.hasPrevious)

        val repeatAll = last.copy(playMode = PlayMode.REPEAT_ALL)
        assertTrue(repeatAll.hasNext)
        assertTrue(repeatAll.hasPrevious)

        val singleRepeatAll = repeatAll.copy(queue = queue.take(1), queueIndex = 0)
        assertFalse(singleRepeatAll.hasNext)
        assertFalse(singleRepeatAll.hasPrevious)
    }

    @Test
    fun `选择播放模式会同步写入设置仓库`() = runBlocking {
        val saved = CompletableDeferred<PlayMode>()
        val repository = Proxy.newProxyInstance(
            SettingsRepository::class.java.classLoader,
            arrayOf(SettingsRepository::class.java),
        ) { _, method, args ->
            when (method.name) {
                "setPlayMode" -> {
                    saved.complete(args!![0] as PlayMode)
                    Unit
                }
                "observeSettings" -> emptyFlow<AppSettings>()
                "toString" -> "FakeSettingsRepository"
                "hashCode" -> 0
                "equals" -> false
                else -> Unit
            }
        } as SettingsRepository
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        var error: Exception? = null

        persistPlayMode(scope, repository, PlayMode.REPEAT_ALL) { error = it }

        assertEquals(PlayMode.REPEAT_ALL, withTimeout(1_000L) { saved.await() })
        assertNull(error)
    }
}
