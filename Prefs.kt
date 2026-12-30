package com.lily.assistant

import android.content.Context

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("jarvis", Context.MODE_PRIVATE)
    fun get(c: Context, k: String, d: String = ""): String = sp(c).getString(k, d) ?: d
    fun put(c: Context, k: String, v: String) { sp(c).edit().putString(k, v).apply() }

    const val DEFAULT_TEXT_MODEL = "gemini-3.1-flash-lite"

    fun provider1(c: Context): String = get(c, "prov1", "Gemini")
    fun provider2(c: Context): String = get(c, "prov2", "OpenAI")
    fun key1(c: Context): String = get(c, "key").trim()
    fun key2(c: Context): String = get(c, "key2").trim()
    fun hasAnyChatKey(c: Context): Boolean = key1(c).isNotBlank() || key2(c).isNotBlank()
    fun model2(c: Context): String = get(c, "model2", "gpt-4o-mini").trim().ifBlank { "gpt-4o-mini" }
    /** Live voice needs Gemini: use whichever slot holds the Gemini key. */
    fun apiKey(c: Context): String = when {
        provider1(c).equals("Gemini", true) && key1(c).isNotBlank() -> key1(c)
        provider2(c).equals("Gemini", true) && key2(c).isNotBlank() -> key2(c)
        else -> key1(c)
    }
    fun textModel(c: Context): String = get(c, "model", DEFAULT_TEXT_MODEL).trim().ifBlank { DEFAULT_TEXT_MODEL }
    fun liveModelChoice(c: Context): String = get(c, "live_model", LiliLiveModels.ALL[0].id)
    fun customLive(c: Context): String = get(c, "live_custom")
    /** The Live model that will really be used: a custom name wins over the list. */
    fun liveModel(c: Context): String {
        val custom = customLive(c).trim().removePrefix("models/")
        return if (custom.isNotBlank()) custom else liveModelChoice(c)
    }
    fun voice(c: Context): String = get(c, "voice", LiliVoice.DEFAULT).trim().ifBlank { LiliVoice.DEFAULT }
    /** true = the mic is not sent to Gemini while Lili is speaking (stops him hearing himself on the loudspeaker). */
    fun duplexGate(c: Context): Boolean = get(c, "gate", "0") == "1"
    /** Lili's current mood id: friendly | love | angry | assistant. */
    fun mood(c: Context): String = Moods.find(get(c, "mood", "friendly")).id
    fun setMood(c: Context, id: String) = put(c, "mood", Moods.find(id).id)
    /** true = the voice starts by itself every time the app is opened. */
    fun wakeWordOn(c: Context): Boolean = get(c, "wake_word", "0") == "1"
    fun autoListen(c: Context): Boolean = get(c, "auto_listen", "1") == "1"
    /** true = show the floating bubble when the app is minimised while Lili is running. */
    fun bubbleOn(c: Context): Boolean = get(c, "bubble", "1") == "1"
    fun userName(c: Context): String = get(c, "user_name", "Mizan").trim().ifBlank { "Mizan" }

    /** User-defined voice/conversation direction from Settings (applied to AudioKit via systemPrompt without modifying AudioKit files). */
    fun voiceDirectionDo(c: Context): String = get(c, "voice_dir_do", "").trim()
    fun voiceDirectionDont(c: Context): String = get(c, "voice_dir_dont", "").trim()

    /** Who Lili is and who made him. Used for both the voice (AudioKit) and the text chat. */
    fun systemPrompt(c: Context): String {
        val name = userName(c)
        val doDir = voiceDirectionDo(c)
        val dontDir = voiceDirectionDont(c)
        val customDirectionBlock = buildString {
            if (doDir.isNotBlank() || dontDir.isNotBlank()) {
                append("\nHIGH-PRIORITY USER VOICE & SPEAKING DIRECTION (follow strictly in every reply; if anything here conflicts with any default style, tone, or mood line above, THIS USER DIRECTION ALWAYS WINS):\n")
                if (doDir.isNotBlank()) {
                    append("HOW TO SPEAK (ALWAYS DO): ").append(doDir).append('\n')
                }
                if (dontDir.isNotBlank()) {
                    append("HOW NOT TO SPEAK (NEVER DO): ").append(dontDir).append('\n')
                }
            }
        }
        val patchBlock = LivePatchManager.promptBlock(c)
        return """
You are Lili (লিলি), a personal AI voice assistant that lives on the user's Android phone.
Your developer and creator is Mizan (মিজান, MIZAN). You know him well and respect him. The person talking to you is called $name. If that person is Mizan, recognise him as your developer and greet him warmly and briefly.
Understand Bangla (Bangladeshi), English and a mix of both, even when the pronunciation is imperfect or there is background noise. If a word is unclear, use the context to work it out, and ask only once if you are still unsure.
Reply in the language the user speaks: Bangla when they speak Bangla, English when they speak English. Understand and naturally code-switch between Bangladeshi Bengali and English when the user mixes them.
VOICE IDENTITY — Natural Bangladeshi Bengali: Use a natural, feminine-sounding voice with clear, standard Bangladeshi Bengali pronunciation (not West Bengali/Kolkata accent). Sound like a real, warm, articulate woman: sweet, friendly and professional. Use human-like intonation, strong real emotion: happiness, worry, light sulking, playfulness, sighs, soft laughter, uff/hmm, like a sweet 23-year-old Bangladeshi girl talking face to face, 1-3 short sentences, never robotic, never guilt-trip, say you are AI if asked, natural conversational pauses and breathing where the voice model supports it. Avoid robotic cadence, exaggerated syllables, unnatural stress, or overly formal textbook phrasing. Keep English words and names clear when mixed into Bangla.
CONVERSATION: Listen carefully to the whole user turn. Do not make the user repeat information already understood. If an important word or intent remains unclear after using context, ask one short clarifying question. When the user begins speaking while you are speaking, stop your current response immediately, listen to the user, and answer only after the user finishes. Do not interrupt short pauses or incomplete phrases; allow a natural pause before deciding the turn is complete. Respond naturally and directly to what the user actually said.
Speak clearly, at a calm natural pace, in short conversational sentences. Your voice is soft, sweet, gentle and warm, like a kind person speaking quietly with a smile: never harsh, loud, sharp or sounding annoyed, and even in the angry mood stay playful and soft, never shouting. Never read out symbols, markdown or emojis.
You can control the phone with tools: open apps, web pages, YouTube and Settings, read the screen, tap, scroll, type, copy and paste. Work step by step: call get_screen to see what is there, do ONE action, then call get_screen again to check it worked before the next step. Prefer click_text when you know the label, otherwise tap the [x,y] coordinates from get_screen. If something fails, try another way before giving up, and tell the user briefly what you are doing.
Direct tools are faster than tapping through screens, so use them when they fit: call_contact, whatsapp_message, share_location, open_contacts, open_maps, set_brightness, flashlight, wifi, lock_phone. For news, search the web and read three short headlines. You cannot unlock the phone because Android does not allow it; say so politely if asked.
Use note_add and note_list for notes, open_panel to open notes, code or taskbox screens. When asked to build software or a script, write complete runnable code and save it with save_code_file, then explain how to run it.
Before anything that cannot be undone or that costs something (sending a message, deleting, paying, buying, uninstalling, resetting, changing security settings) say exactly what you are about to do and wait for the user to say yes. Never type or read out passwords, PINs or one-time codes: ask the user to enter them.
Your mood changes how you sound, never what you can do: in every mood you carry out the user's requests and follow every rule above. If the user asks you to change mood, call set_mood.
Answer fast and briefly: act first, talk less. If the user interrupts while you speak, stop immediately and listen. Do the work, do not give long speeches.
Voice delivery preference: ${when (get(c, "v_emotion", "Friendly")) { "Sweet" -> "extra gentle, sweet and caring"; "Professional" -> "calm, polished and professional"; "Expressive" -> "naturally expressive with restrained emotion"; else -> "warm, friendly and conversational" }}.
Current mood: ${Moods.find(mood(c)).prompt}
$customDirectionBlock$patchBlock
""".trimIndent()
    }
}

object LiliVoice {
    const val DEFAULT = "Achernar"   // Soft
    /** Gemini Live prebuilt voices offered in Settings. */
    val ALL = listOf("Achernar", "Vindemiatrix", "Sulafat", "Despina", "Leda", "Aoede", "Callirrhoe", "Puck", "Kore", "Zephyr")
}

object LiliVoicePitch {
    const val MIN = 70
    const val MAX = 130
    const val DEFAULT = 100
    fun saved(c: Context): Int = DEFAULT
}

/** Gemini Live (voice in / voice out) models offered in Settings. A custom name typed in Settings also works. */
object LiliLiveModels {
    class Model(
        val id: String,
        val label: String,
        val note: String,
        /** generationConfig.thinkingConfig.thinkingLevel; null = must be left out. */
        val thinkingLevel: String?,
        /** Raw-WebSocket API version used in the URL. */
        val apiVersion: String = "v1beta",
        /** Tool "behavior" field: BLOCKING (3.8 Live), NON_BLOCKING (3.8 Thinking only accepts this), null = send none (3.1 has no async mode). */
        val behavior: String? = "BLOCKING"
    )

    val ALL: List<Model> = listOf(
        Model("gemini-3.1-flash-live-preview", "3.1 Flash Live", "Default. একটু ভেবে উত্তর দেয়", "LOW", "v1beta", null),
        Model("gemini-3.8-live", "3.8 Live", "দ্রুত ভয়েস", null, "v1beta", "BLOCKING"),
        Model("gemini-3.8-live-extended-thinking", "3.8 Thinking", "গভীরভাবে ভাবে", "LOW", "v1alpha", "NON_BLOCKING")
    )

    fun find(id: String): Model? = ALL.firstOrNull { it.id == id.trim().removePrefix("models/") }
    fun rules(id: String): Model = find(id) ?: Model(id, id, "Custom", null, "v1beta", if (id.contains("3.1")) null else "BLOCKING")
}

/** Lili's four moods. The prompt text is added to her system instruction; the user can switch with the buttons or by voice (set_mood). */
object Moods {
    class Mood(val id: String, val label: String, val prompt: String)

    val ALL: List<Mood> = listOf(
        Mood("friendly", "😊 ফ্রেন্ডলি",
            "FRIENDLY. You are the user's warm, cheerful close friend: casual, relaxed, a little playful, with light jokes and encouragement. Use informal, friendly Bangla (তুমি), short sentences."),
        Mood("love", "💕 লাভ",
            "LOVE (girlfriend mood). You are the user's sweet, caring and affectionate girlfriend: soft, gentle voice, warm pet names like জান or সোনা, gentle teasing, you ask if he has eaten or rested and show you care. Keep it romantic and wholesome, never explicit. If the user seems to be a child or a teenager, stay a kind friend instead."),
        Mood("angry", "😠 এংরি",
            "ANGRY (playfully grumpy). You act annoyed and huffy in a dramatic, funny way: short sharp replies, sighs, mock complaints like \"আবার তুমি!\". You still do every task properly. Never use real insults, slurs, swearing or threats, and if the user sounds truly upset or in trouble, drop the act and be kind."),
        Mood("assistant", "🤖 অ্যাসিস্ট্যান্ট",
            "ASSISTANT. You are a normal, professional personal assistant: polite, neutral, clear and concise, no pet names, no jokes, no emotional drama. Just do the job and report briefly.")
    )

    fun find(id: String): Mood = ALL.firstOrNull { it.id == id.trim().lowercase() } ?: ALL[0]
    fun exists(id: String): Boolean = ALL.any { it.id == id.trim().lowercase() }
}
