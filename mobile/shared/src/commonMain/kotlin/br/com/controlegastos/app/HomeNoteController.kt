package br.com.controlegastos.app

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class NoteSaveStatus { Idle, Saving, Saved, Error }

data class HomeNoteState(
    val text: String = "",
    val loaded: Boolean = false,
    val loadFailed: Boolean = false,
    val status: NoteSaveStatus = NoteSaveStatus.Idle,
    /** Sobe a cada carga que trouxe texto do servidor, para a tela refletir o campo. */
    val revision: Int = 0,
)

/**
 * Anotação da home (spec ui-mobile/home-note). A tela espera a pessoa parar de digitar
 * e chama [flushInBackground]; o [scope] precisa viver mais que a tela, para que a
 * gravação pendente não se perca ao sair dela.
 */
class HomeNoteController(
    private val gateway: UserNoteGateway,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(HomeNoteState())
    val state: StateFlow<HomeNoteState> = _state

    private val writes = Mutex()
    private var dirty = false
    private var editSeq = 0

    /** Carrega a nota; o que a pessoa já digitou e ainda não foi gravado tem prioridade. */
    suspend fun load() {
        runCatching { gateway.loadUserNote() }
            .onSuccess { note ->
                _state.value = if (dirty) {
                    _state.value.copy(loaded = true, loadFailed = false)
                } else {
                    _state.value.copy(
                        text = note.text,
                        loaded = true,
                        loadFailed = false,
                        revision = _state.value.revision + 1,
                    )
                }
            }
            .onFailure { _state.value = _state.value.copy(loadFailed = true) }
    }

    fun edit(text: String) {
        dirty = true
        editSeq++
        _state.value = _state.value.copy(text = text.take(USER_NOTE_MAX_LENGTH), status = NoteSaveStatus.Saving)
    }

    /** Envia a versão mais recente; gravações são serializadas para a última edição vencer. */
    suspend fun save() = writes.withLock {
        if (!dirty) return@withLock
        dirty = false
        val seq = editSeq
        runCatching { gateway.saveUserNote(_state.value.text) }
            .onSuccess {
                // Houve edição durante o envio: o próximo salvamento decide o estado.
                if (seq == editSeq) _state.value = _state.value.copy(status = NoteSaveStatus.Saved)
            }
            .onFailure {
                dirty = true
                if (seq == editSeq) _state.value = _state.value.copy(status = NoteSaveStatus.Error)
            }
    }

    fun flushInBackground() {
        if (dirty) scope.launch { save() }
    }
}
