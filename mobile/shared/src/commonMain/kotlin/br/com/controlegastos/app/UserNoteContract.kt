package br.com.controlegastos.app

/** Anotação livre da conta (spec identity/home-note); a mesma nota aparece no web. */
data class UserNoteView(val text: String)

const val USER_NOTE_MAX_LENGTH = 2000

interface UserNoteGateway {
    suspend fun loadUserNote(): UserNoteView

    /** Substitui a nota inteira; a última gravação vence. */
    suspend fun saveUserNote(text: String): UserNoteView
}
