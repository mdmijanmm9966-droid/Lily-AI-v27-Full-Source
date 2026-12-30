package com.lily.assistant

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Notes and user-created code-file tools. Store-management tools are intentionally not part of Lily. */
object NotesCodeTools {
    fun declare(arr: JSONArray, behavior: String?) {
        fun f(n: String, d: String, p: Map<String, Pair<String, String>> = emptyMap(), r: List<String> = emptyList()) =
            PhoneTools.fn(n, d, behavior, p, r)
        arr.put(f("note_add", "Write a note into the Notes pad of the app.", mapOf("text" to ("STRING" to "the note text")), listOf("text")))
        arr.put(f("note_list", "Read the saved notes."))
        arr.put(f("save_code_file", "Save complete source code as a real file in Code files.", mapOf(
            "filename" to ("STRING" to "file name with extension"), "code" to ("STRING" to "complete source code")), listOf("filename", "code")))
        arr.put(f("open_panel", "Open one of Lily's screens: notes, code or taskbox.", mapOf("name" to ("STRING" to "notes|code|taskbox")), listOf("name")))
    }

    fun handle(ctx: Context, name: String, a: JSONObject): JSONObject? = when (name) {
        "note_add" -> if (a.optString("text").isBlank()) err("empty note") else {
            NotesStore.add(ctx, a.optString("text").trim()); ok("note saved")
        }
        "note_list" -> ok(NotesStore.listText(ctx))
        "save_code_file" -> if (a.optString("code").isBlank()) err("no code given") else
            ok("saved as ${CodeStore.save(ctx, a.optString("filename"), a.optString("code"))} in Code files")
        "open_panel" -> {
            val n = a.optString("name").lowercase().trim()
            if (n !in setOf("notes", "code", "taskbox", "friends")) err("name must be notes, code, taskbox or friends")
            else {
                AppState.openPanel.value = n
                try { ctx.startActivity(android.content.Intent(ctx, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)) } catch (_: Exception) {}
                ok("opened $n")
            }
        }
        else -> null
    }
    private fun ok(s: String) = JSONObject().put("result", s)
    private fun err(s: String) = JSONObject().put("error", s)
}
