package com.lily.ai.skills

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class LilySkill(
    val id: String,
    val name: String,
    val instruction: String,
    val isEnabled: Boolean = true
)

/**
 * ভবিষ্যতে মিজান বসের নতুন নতুন Skills যোগ, বন্ধ/চালু ও ডিলিট করার সিস্টেম।
 */
object LilySkillsManager {
    private const val PREF_NAME = "lily_skills_prefs"
    private const val KEY_SKILLS = "saved_skills_json"

    fun getAllSkills(context: Context): MutableList<LilySkill> {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_SKILLS, null) ?: return defaultSkills()
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<LilySkill>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    LilySkill(
                        id = obj.optString("id"),
                        name = obj.optString("name"),
                        instruction = obj.optString("instruction"),
                        isEnabled = obj.optBoolean("isEnabled", true)
                    )
                )
            }
            list
        } catch (_: Exception) {
            defaultSkills()
        }
    }

    fun addSkill(context: Context, name: String, instruction: String) {
        val list = getAllSkills(context)
        val newSkill = LilySkill(
            id = "skill_${System.currentTimeMillis()}",
            name = name.trim(),
            instruction = instruction.trim(),
            isEnabled = true
        )
        list.add(newSkill)
        saveSkills(context, list)
    }

    fun deleteSkill(context: Context, skillId: String) {
        val list = getAllSkills(context).filterNot { it.id == skillId }
        saveSkills(context, list)
    }

    fun toggleSkill(context: Context, skillId: String, enabled: Boolean) {
        val list = getAllSkills(context).map {
            if (it.id == skillId) it.copy(isEnabled = enabled) else it
        }
        saveSkills(context, list)
    }

    fun getSkillsPromptBlock(context: Context): String {
        val enabled = getAllSkills(context).filter { it.isEnabled }
        if (enabled.isEmpty()) return ""
        return buildString {
            append("তোমার সক্রিয় Skills (কাজের নিয়মাবলি):\n")
            enabled.forEachIndexed { index, skill ->
                append("${index + 1}. [${skill.name}]: ${skill.instruction}\n")
            }
        }
    }

    private fun saveSkills(context: Context, list: List<LilySkill>) {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(JSONObject().apply {
                put("id", s.id)
                put("name", s.name)
                put("instruction", s.instruction)
                put("isEnabled", s.isEnabled)
            })
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SKILLS, arr.toString())
            .apply()
    }

    private fun defaultSkills(): MutableList<LilySkill> = mutableListOf(
        LilySkill(
            id = "skill_ten_action",
            name = "Ten Action জার্সি শপ হেল্পার",
            instruction = "মিজান যখন জার্সির দোকান Ten Action বা কাস্টমার নিয়ে কথা বলবে, তখন আন্তরিক ও ব্যবসায়িক পরামর্শ দেবে।",
            isEnabled = true
        )
    )
}
