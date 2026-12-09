package br.com.controlegastos.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job

/** Card "Anotações" (spec ui-mobile/home-note), isolado da home. */
@OptIn(ExperimentalTestApi::class)
class HomeNoteCardUiTest {

    private class Notes(var stored: String = "", var failLoad: Boolean = false, var failSave: Boolean = false) :
        UserNoteGateway {
        val saved = mutableListOf<String>()
        override suspend fun loadUserNote(): UserNoteView {
            if (failLoad) error("offline")
            return UserNoteView(stored)
        }
        override suspend fun saveUserNote(text: String): UserNoteView {
            if (failSave) error("offline")
            saved += text
            stored = text
            return UserNoteView(text)
        }
    }

    private fun controller(gateway: UserNoteGateway) =
        HomeNoteController(gateway, CoroutineScope(Job() + Dispatchers.Unconfined))

    @Test
    fun `shows the note saved on the web`() = runComposeUiTest {
        val controller = controller(Notes("Pagar IPTU dia 10"))
        setContent { VerbasTheme(darkTheme = false) { HomeNoteCard(controller) } }
        waitForIdle()

        onNodeWithText("Pagar IPTU dia 10").assertExists()
    }

    @Test
    fun `without a note shows the empty field with the usage hint`() = runComposeUiTest {
        val controller = controller(Notes())
        setContent { VerbasTheme(darkTheme = false) { HomeNoteCard(controller) } }
        waitForIdle()

        onNodeWithText("Escreva o que quiser lembrar", substring = true).assertExists()
        onNodeWithText("2000 caracteres restantes").assertExists()
    }

    @Test
    fun `load failure shows an error with retry and the field after retrying`() = runComposeUiTest {
        val gateway = Notes("ok", failLoad = true)
        val controller = controller(gateway)
        setContent { VerbasTheme(darkTheme = false) { HomeNoteCard(controller) } }
        waitForIdle()

        onNodeWithText("Não foi possível carregar as anotações.").assertExists()
        gateway.failLoad = false
        onNodeWithText("Tentar novamente").performClick()
        waitForIdle()

        onNodeWithText("ok").assertExists()
    }

    @Test
    fun `typing saves after the debounce and shows Salvo`() = runComposeUiTest {
        val gateway = Notes("A")
        val controller = controller(gateway)
        setContent { VerbasTheme(darkTheme = false) { HomeNoteCard(controller) } }
        waitForIdle()

        mainClock.autoAdvance = false
        onNode(hasSetTextAction()).performTextInput("B")
        mainClock.advanceTimeBy(HOME_NOTE_DEBOUNCE_MS - 100)
        assertTrue(gateway.saved.isEmpty())
        onNodeWithText("Salvando…").assertExists()

        mainClock.advanceTimeBy(200)
        mainClock.autoAdvance = true
        waitForIdle()

        assertEquals(listOf("BA"), gateway.saved) // o teste insere no início do campo
        onNodeWithText("Salvo").assertExists()
    }

    @Test
    fun `failed save shows the error in text and keeps the typed text`() = runComposeUiTest {
        val gateway = Notes("", failSave = true)
        val controller = controller(gateway)
        setContent { VerbasTheme(darkTheme = false) { HomeNoteCard(controller) } }
        waitForIdle()

        onNode(hasSetTextAction()).performTextInput("lembrete")
        mainClock.advanceTimeBy(HOME_NOTE_DEBOUNCE_MS + 100)
        waitForIdle()

        onNodeWithText("Não foi possível salvar. O texto continua aqui.").assertExists()
        assertEquals("lembrete", controller.state.value.text)
    }

    @Test
    fun `status and counter texts`() {
        assertEquals("Salvando…", noteStatusText(NoteSaveStatus.Saving))
        assertEquals("", noteStatusText(NoteSaveStatus.Idle))
        assertEquals("1 caracteres restantes", noteCounterText(1999))
        assertEquals("Limite de 2.000 caracteres atingido", noteCounterText(2000))
    }
}
