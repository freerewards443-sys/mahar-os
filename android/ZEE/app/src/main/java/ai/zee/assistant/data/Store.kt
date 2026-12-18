package ai.zee.assistant.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

data class ChatMessage(val fromUser: Boolean, val text: String, val time: Long = System.currentTimeMillis())
data class ZeeTask(val id: Long, var title: String, var dueAt: Long, var done: Boolean = false)

/**
 * ZEE local persistence: SharedPreferences + JSON.
 * Chosen over Room/DataStore for v1.0 build reliability; all data stays
 * on-device. API keys are NOT stored here (see SecureKey / Keystore).
 */
class Store(context: Context) {
    private val p: SharedPreferences =
        context.getSharedPreferences("zee_store", Context.MODE_PRIVATE)

    // ---- settings ----
    var darkTheme: Boolean
        get() = p.getBoolean("dark", true); set(v) = p.edit().putBoolean("dark", v).apply()
    var voiceSpeed: Float
        get() = p.getFloat("speed", 1.0f); set(v) = p.edit().putFloat("speed", v).apply()
    var voicePitch: Float
        get() = p.getFloat("pitch", 1.05f); set(v) = p.edit().putFloat("pitch", v).apply()
    var femaleVoice: Boolean
        get() = p.getBoolean("female", true); set(v) = p.edit().putBoolean("female", v).apply()
    var urduLanguage: Boolean
        get() = p.getBoolean("urdu", false); set(v) = p.edit().putBoolean("urdu", v).apply()
    var wakeMode: Boolean
        get() = p.getBoolean("wake", false); set(v) = p.edit().putBoolean("wake", v).apply()
    var memoryOn: Boolean
        get() = p.getBoolean("memory_on", true); set(v) = p.edit().putBoolean("memory_on", v).apply()
    /** Primary provider id: gemini | groq | openrouter (Mahar AI pattern) */
    var aiProvider: String
        get() = p.getString("provider", "gemini") ?: "gemini"
        set(v) = p.edit().putString("provider", v).apply()
    var onboardingDone: Boolean
        get() = p.getBoolean("onboarding_done", false)
        set(v) = p.edit().putBoolean("onboarding_done", v).apply()

    fun modelFor(provider: String): String =
        p.getString("model_$provider", null)?.takeIf { it.isNotBlank() }
            ?: ai.zee.assistant.ai.OnlineAi.defaultModel(provider)

    fun setModel(provider: String, model: String) =
        p.edit().putString("model_$provider", model.trim()).apply()
    var gamingNotes: String
        get() = p.getString("gaming_notes", "") ?: ""
        set(v) = p.edit().putString("gaming_notes", v).apply()
    var gamingSessionStart: Long
        get() = p.getLong("gaming_start", 0L); set(v) = p.edit().putLong("gaming_start", v).apply()

    // ---- conversation history ----
    fun loadHistory(): MutableList<ChatMessage> {
        val out = mutableListOf<ChatMessage>()
        try {
            val arr = JSONArray(p.getString("history", "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(ChatMessage(o.optBoolean("u"), o.optString("t"), o.optLong("ts")))
            }
        } catch (e: Exception) { /* corrupted history -> start fresh */ }
        return out
    }

    fun saveHistory(list: List<ChatMessage>) {
        val arr = JSONArray()
        list.takeLast(200).forEach {
            arr.put(JSONObject().put("u", it.fromUser).put("t", it.text).put("ts", it.time))
        }
        p.edit().putString("history", arr.toString()).apply()
    }

    fun clearHistory() = p.edit().remove("history").apply()

    // ---- tasks ----
    fun loadTasks(): MutableList<ZeeTask> {
        val out = mutableListOf<ZeeTask>()
        try {
            val arr = JSONArray(p.getString("tasks", "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(ZeeTask(o.optLong("id"), o.optString("title"), o.optLong("due"), o.optBoolean("done")))
            }
        } catch (e: Exception) { }
        return out
    }

    fun saveTasks(list: List<ZeeTask>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("id", it.id).put("title", it.title)
                .put("due", it.dueAt).put("done", it.done))
        }
        p.edit().putString("tasks", arr.toString()).apply()
    }

    // ---- memory (user-approved preferences / facts) ----
    fun loadMemory(): MutableList<String> {
        val out = mutableListOf<String>()
        try {
            val arr = JSONArray(p.getString("memory", "[]"))
            for (i in 0 until arr.length()) out.add(arr.optString(i))
        } catch (e: Exception) { }
        return out
    }

    fun saveMemory(list: List<String>) {
        val arr = JSONArray(); list.forEach { arr.put(it) }
        p.edit().putString("memory", arr.toString()).apply()
    }

    fun clearMemory() = p.edit().remove("memory").apply()

    // ---- social publishing log ----
    fun loadSocialLog(): MutableList<String> {
        val out = mutableListOf<String>()
        try {
            val arr = JSONArray(p.getString("social_log", "[]"))
            for (i in 0 until arr.length()) out.add(arr.optString(i))
        } catch (e: Exception) { }
        return out
    }

    fun addSocialLog(entry: String) {
        val list = loadSocialLog(); list.add(0, entry)
        val arr = JSONArray(); list.take(50).forEach { arr.put(it) }
        p.edit().putString("social_log", arr.toString()).apply()
    }
}
