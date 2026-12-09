package br.com.controlegastos.app

import org.json.JSONObject

internal fun readUserNote(json: JSONObject) = UserNoteView(text = json.getString("text"))

internal fun userNoteJson(text: String): String = JSONObject().put("text", text).toString()
