package com.privateplayer.feature.settings

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.privateplayer.core.common.di.IoDispatcher
import com.privateplayer.domain.model.OperationOutcome
import com.privateplayer.domain.model.TrashEntry
import com.privateplayer.domain.model.TrashRetention
import com.privateplayer.domain.repository.SettingsRepository
import com.privateplayer.domain.repository.TrashRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class TrashMessage(@StringRes val res: Int, val args: List<String> = emptyList())

data class TrashUiState(
    val entries: List<TrashEntry> = emptyList(),
    val retention: TrashRetention = TrashRetention.FOURTEEN_DAYS,
    val working: Boolean = false,
    val messageRes: Int? = null,
    val messageArgs: List<String> = emptyList(),
)

@HiltViewModel
class TrashViewModel @Inject constructor(
    private val trashRepository: TrashRepository,
    settingsRepository: SettingsRepository,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {
    private data class Local(val working: Boolean = false, val message: TrashMessage? = null)

    private val local = MutableStateFlow(Local())

    val uiState: StateFlow<TrashUiState> = combine(
        trashRepository.observeEntries(),
        settingsRepository.observeSettings().map { it.storage.trashRetention },
        local,
    ) { entries, retention, localState ->
        TrashUiState(
            entries = entries,
            retention = retention,
            working = localState.working,
            messageRes = localState.message?.res,
            messageArgs = localState.message?.args.orEmpty(),
        )
    }
        .flowOn(ioDispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TrashUiState())

    fun consumeMessage() {
        local.value = local.value.copy(message = null)
    }

    fun restore(entry: TrashEntry) = perform(
        success = TrashMessage(R.string.trash_restore_done),
        action = { trashRepository.restore(entry.id) },
    )

    fun deletePermanently(entry: TrashEntry) = perform(
        success = TrashMessage(R.string.trash_delete_done),
        action = { trashRepository.deletePermanently(entry.id) },
    )

    fun empty() = perform(
        success = TrashMessage(R.string.trash_empty_done),
        action = { trashRepository.empty() },
    )

    private fun perform(success: TrashMessage, action: suspend () -> OperationOutcome) {
        if (local.value.working) return
        local.value = local.value.copy(working = true)
        viewModelScope.launch {
            val message = try {
                when (val outcome = withContext(ioDispatcher) { action() }) {
                    is OperationOutcome.Success -> success
                    is OperationOutcome.Failure -> TrashMessage(R.string.trash_action_failed, listOf(outcome.message))
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                TrashMessage(R.string.trash_action_failed, listOf(error.message.orEmpty()))
            }
            local.value = Local(working = false, message = message)
        }
    }
}
