package br.com.controlegastos.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.json.JSONException
import org.json.JSONObject

class UserNoteJsonTest {

    @Test
    fun `reads the note and ignores updatedAt, null or not`() {
        assertEquals(
            UserNoteView("Pagar IPTU dia 10"),
            readUserNote(JSONObject("""{"text": "Pagar IPTU dia 10", "updatedAt": "2026-11-24T12:00:00Z"}""")),
        )
        assertEquals(UserNoteView(""), readUserNote(JSONObject("""{"text": "", "updatedAt": null}""")))
    }

    @Test
    fun `a resposta sem o campo text falha com JSONException`() {
        assertFailsWith<JSONException> { readUserNote(JSONObject("""{"updatedAt": null}""")) }
    }

    @Test
    fun `saving sends only text, keeping quotes and line breaks intact`() {
        val json = JSONObject(userNoteJson("linha 1\n\"linha\" 2"))

        assertEquals(setOf("text"), json.keys().asSequence().toSet())
        assertEquals("linha 1\n\"linha\" 2", json.getString("text"))
    }
}
