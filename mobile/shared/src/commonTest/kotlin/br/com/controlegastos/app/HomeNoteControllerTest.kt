package br.com.controlegastos.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job

class HomeNoteControllerTest {

    private class FakeNotes(var stored: String = "", var failLoad: Boolean = false, var failSave: Boolean = false) :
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

    private fun controller(gateway: UserNoteGateway) = HomeNoteController(gateway, CoroutineScope(Job() + Dispatchers.Unconfined))

    @Test
    fun `load shows the note from the api`() = runSuspend {
        val controller = controller(FakeNotes("Pagar IPTU dia 10"))

        controller.load()

        assertTrue(controller.state.value.loaded)
        assertEquals("Pagar IPTU dia 10", controller.state.value.text)
        assertEquals(NoteSaveStatus.Idle, controller.state.value.status)
    }

    @Test
    fun `load failure is reported and a retry recovers`() = runSuspend {
        val gateway = FakeNotes("ok", failLoad = true)
        val controller = controller(gateway)

        controller.load()
        assertTrue(controller.state.value.loadFailed)
        assertFalse(controller.state.value.loaded)

        gateway.failLoad = false
        controller.load()
        assertEquals("ok", controller.state.value.text)
        assertFalse(controller.state.value.loadFailed)
    }

    @Test
    fun `edit marks saving and save sends only the latest text`() = runSuspend {
        val gateway = FakeNotes("A")
        val controller = controller(gateway)
        controller.load()

        controller.edit("AB")
        controller.edit("ABC")
        assertEquals(NoteSaveStatus.Saving, controller.state.value.status)
        controller.save()

        assertEquals(listOf("ABC"), gateway.saved)
        assertEquals(NoteSaveStatus.Saved, controller.state.value.status)
    }

    @Test
    fun `save without pending edit does not call the api`() = runSuspend {
        val gateway = FakeNotes("A")
        val controller = controller(gateway)
        controller.load()

        controller.save()

        assertTrue(gateway.saved.isEmpty())
    }

    @Test
    fun `failed save keeps the typed text, reports error and retry sends it`() = runSuspend {
        val gateway = FakeNotes("A", failSave = true)
        val controller = controller(gateway)
        controller.load()
        controller.edit("AB")

        controller.save()
        assertEquals(NoteSaveStatus.Error, controller.state.value.status)
        assertEquals("AB", controller.state.value.text)

        gateway.failSave = false
        controller.save()
        assertEquals(listOf("AB"), gateway.saved)
        assertEquals(NoteSaveStatus.Saved, controller.state.value.status)
    }

    @Test
    fun `reload never replaces text the person already typed`() = runSuspend {
        val gateway = FakeNotes("do servidor")
        val controller = controller(gateway)
        controller.load()
        controller.edit("digitado")

        controller.load()

        assertEquals("digitado", controller.state.value.text)
    }

    @Test
    fun `text is limited to 2000 characters`() = runSuspend {
        val controller = controller(FakeNotes())
        controller.load()

        controller.edit("a".repeat(2500))

        assertEquals(USER_NOTE_MAX_LENGTH, controller.state.value.text.length)
    }

    @Test
    fun `flush in background sends the pending text`() = runSuspend {
        val gateway = FakeNotes("A")
        val controller = controller(gateway)
        controller.load()
        controller.edit("AB")

        controller.flushInBackground()

        assertEquals(listOf("AB"), gateway.saved)
    }
}
