package os.mahar.ai

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Saara local data: settings, encrypted API keys (Android Keystore AES-GCM),
 * chats, memory aur app allowlist. Keys kabhi log/print nahi hoti.
 */
object Prefs {
    private fun sp(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences("mahar_ai", Context.MODE_PRIVATE)

    // ---------- Providers ----------
    val PROVIDERS = listOf("gemini", "groq", "openrouter")
    fun providerName(id: String): String = when (id) {
        "gemini" -> "Gemini"; "groq" -> "Groq"; else -> "OpenRouter"
    }
    fun defaultModel(id: String): String = when (id) {
        "gemini" -> "gemini-3.5-flash-lite"
        "groq" -> "openai/gpt-oss-120b"
        else -> "openrouter/free"
    }
    fun keyPageUrl(id: String): String = when (id) {
        "gemini" -> "https://aistudio.google.com/apikey"
        "groq" -> "https://console.groq.com/keys"
        else -> "https://openrouter.ai/keys"
    }

    fun model(ctx: Context, provider: String): String =
        sp(ctx).getString("model_$provider", null)?.takeIf { it.isNotBlank() }
            ?: defaultModel(provider)

    fun setModel(ctx: Context, provider: String, model: String) {
        sp(ctx).edit().putString("model_$provider", model.trim()).apply()
    }

    fun primaryProvider(ctx: Context): String =
        sp(ctx).getString("primary_provider", "gemini") ?: "gemini"

    fun setPrimaryProvider(ctx: Context, id: String) {
        // commit(): process band ho jaye to bhi save pakka rahe
        sp(ctx).edit().putString("primary_provider", id).commit()
    }

    /** Fallback chain: primary pehle, baqi jin ki key mojood hai. */
    fun providerChain(ctx: Context): List<String> {
        val primary = primaryProvider(ctx)
        val ordered = listOf(primary) + PROVIDERS.filter { it != primary }
        return ordered.filter { apiKey(ctx, it).isNotBlank() }
    }

    fun hasAnyKey(ctx: Context): Boolean = PROVIDERS.any { apiKey(ctx, it).isNotBlank() }

    /** Onboarding sirf tab, jab koi key save hi na ho. */
    fun shouldShowOnboarding(hasAnyKey: Boolean): Boolean = !hasAnyKey

    // ---------- Encrypted keys ----------
    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry("mahar_ai_keys", null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder("mahar_ai_keys",
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    /**
     * Key pakki save karo: commit() (apply nahi, taake app band/kill ho to
     * bhi rahe) + save ke baad parh kar verify. Keystore kisi phone par
     * fail ho to purani alias hata kar dobara try; phir bhi fail ho to
     * app-private storage me encoded save — key ghayab nahi hogi.
     * Return: asal me save+verify hua ya nahi.
     */
    fun setApiKey(ctx: Context, provider: String, key: String): Boolean {
        val clean = key.trim()
        if (clean.isEmpty()) {
            return sp(ctx).edit().remove("key_$provider").commit()
        }
        for (attempt in 0..1) {
            try {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, secretKey())
                val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
                val ct = Base64.encodeToString(
                    cipher.doFinal(clean.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
                val ok = sp(ctx).edit().putString("key_$provider", "$iv:$ct").commit()
                if (ok && apiKey(ctx, provider) == clean) return true
            } catch (e: Exception) {
                // Kharab/invalidated Keystore alias hata kar aik dafa phir try
                try {
                    val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                    ks.deleteEntry("mahar_ai_keys")
                } catch (e2: Exception) { }
            }
        }
        // Aakhri rasta: sirf is app ki private storage, encoded shakal me.
        val encoded = "v2:" + Base64.encodeToString(
            clean.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val ok = sp(ctx).edit().putString("key_$provider", encoded).commit()
        return ok && apiKey(ctx, provider) == clean
    }

    fun deleteApiKey(ctx: Context, provider: String): Boolean =
        sp(ctx).edit().remove("key_$provider").commit()

    fun apiKey(ctx: Context, provider: String): String {
        val stored = sp(ctx).getString("key_$provider", null) ?: return ""
        if (stored.startsWith("v2:")) {
            return try {
                String(Base64.decode(stored.removePrefix("v2:"), Base64.NO_WRAP),
                    Charsets.UTF_8)
            } catch (e: Exception) { "" }
        }
        return try {
            val parts = stored.split(":", limit = 2)
            if (parts.size != 2) return ""
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(),
                GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)))
            String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), Charsets.UTF_8)
        } catch (e: Exception) { "" }
    }

    fun maskedKey(ctx: Context, provider: String): String {
        val k = apiKey(ctx, provider)
        if (k.isEmpty()) return ""
        return if (k.length <= 8) "••••" else k.take(4) + "••••" + k.takeLast(4)
    }

    // ---------- Settings ----------
    fun themeMode(ctx: Context): String = sp(ctx).getString("theme", "light") ?: "system"
    fun setThemeMode(ctx: Context, v: String) { sp(ctx).edit().putString("theme", v).apply() }
    fun accent(ctx: Context): Int = sp(ctx).getInt("accent", Ui.ACCENTS[0].second)
    fun setAccent(ctx: Context, v: Int) { sp(ctx).edit().putInt("accent", v).apply() }
    fun ttsOn(ctx: Context): Boolean = sp(ctx).getBoolean("tts", true)
    fun setTtsOn(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("tts", v).apply() }
    // Voice rule (v1.9): app ke andar jawab sirf TEXT (default OFF),
    // dusri apps par bubble/popup me awaaz ON. Call Mode alag hai.
    fun inAppVoice(ctx: Context): Boolean =
        sp(ctx).getBoolean("voice_in_app", false)
    fun setInAppVoice(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("voice_in_app", v).apply() }
    fun popupVoice(ctx: Context): Boolean =
        sp(ctx).getBoolean("voice_popup", true)
    fun setPopupVoice(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("voice_popup", v).apply() }
    /** Jawab bolna hai ya nahi — app foreground hai ya bubble? */
    fun shouldSpeakReply(ctx: Context, appForeground: Boolean): Boolean =
        ttsOn(ctx) && if (appForeground) inAppVoice(ctx)
                       else popupVoice(ctx)
    fun ttsVoiceName(ctx: Context): String =
        sp(ctx).getString("tts_voice", "") ?: ""
    fun setTtsVoiceName(ctx: Context, v: String) {
        sp(ctx).edit().putString("tts_voice", v).apply()
    }
    /** Natural default: 0.97 raftaar (na tez, na sust), pitch asal. */
    const val DEFAULT_TTS_RATE = 0.97f
    const val DEFAULT_TTS_PITCH = 1.0f
    fun ttsRate(ctx: Context): Float =
        sp(ctx).getFloat("tts_rate", DEFAULT_TTS_RATE).coerceIn(0.7f, 1.3f)
    fun piperDefault(ctx: Context): Boolean =
        sp(ctx).getBoolean("piper_default", false)
    fun setPiperDefault(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("piper_default", v).apply()
    }
    /** Chuni hui Piper awaaz: aegis (aurat Urdu) / fasih (mard Urdu) / jenny (English) */
    fun piperVoice(ctx: Context): String =
        sp(ctx).getString("piper_voice", "aegis") ?: "aegis"
    fun setPiperVoice(ctx: Context, v: String) {
        sp(ctx).edit().putString("piper_voice", v).apply()
    }
    /**
     * Awaaz ka intekhab: uzma (Microsoft online aurat, DEFAULT) /
     * asad (Microsoft online mard) / piper (offline neural) /
     * google (phone ki awaaz). Online fail ho to offline khud lagti hai.
     */
    fun voiceChoice(ctx: Context): String =
        sp(ctx).getString("voice_choice", "uzma") ?: "uzma"
    fun setVoiceChoice(ctx: Context, v: String) {
        sp(ctx).edit().putString("voice_choice", v).apply()
    }
    /** Azure Speech region (user ki apni free key ke saath). */
    fun azureRegion(ctx: Context): String =
        sp(ctx).getString("azure_region", "") ?: ""
    fun setAzureRegion(ctx: Context, v: String) {
        sp(ctx).edit().putString("azure_region", v.trim().lowercase()).apply()
    }
    /** Aakhri dafa kaun si awaaz asal me chali — Settings me dikhta hai. */
    fun voiceStatus(ctx: Context): String =
        sp(ctx).getString("voice_status", "") ?: ""
    fun setVoiceStatus(ctx: Context, v: String) {
        sp(ctx).edit().putString("voice_status", v).apply()
    }
    fun ttsPitch(ctx: Context): Float =
        sp(ctx).getFloat("tts_pitch", DEFAULT_TTS_PITCH).coerceIn(0.7f, 1.4f)
    fun setTtsPitch(ctx: Context, v: Float) {
        sp(ctx).edit().putFloat("tts_pitch", v.coerceIn(0.7f, 1.4f)).apply()
    }
    /** Blocklist: user jin apps ko rokna chahe, sirf wahi band. Baaki sab khuli. */
    fun blocklist(ctx: Context): MutableSet<String> =
        HashSet(sp(ctx).getStringSet("blocklist", emptySet()) ?: emptySet())
    fun setBlocked(ctx: Context, pkg: String, blocked: Boolean) {
        val set = blocklist(ctx)
        if (blocked) set.add(pkg) else set.remove(pkg)
        sp(ctx).edit().putStringSet("blocklist", set).apply()
    }
    fun setTtsRate(ctx: Context, v: Float) {
        sp(ctx).edit().putFloat("tts_rate", v.coerceIn(0.7f, 1.3f)).apply()
    }
    fun researchDefault(ctx: Context): Boolean = sp(ctx).getBoolean("research", false)
    fun setResearchDefault(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("research", v).apply() }
    fun onboarded(ctx: Context): Boolean = sp(ctx).getBoolean("onboarded", false)
    fun setOnboarded(ctx: Context) { sp(ctx).edit().putBoolean("onboarded", true).commit() }
    /** Bubble mic toggle — OFF ho to speech recognition bilkul nahi chalti. */
    fun micEnabled(ctx: Context): Boolean = sp(ctx).getBoolean("mic_enabled", false)
    fun setMicEnabled(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("mic_enabled", v).apply() }
    /** Data Bachao: ON ho to online awaaz band + bari download sirf Wi-Fi par. */
    fun dataBachao(ctx: Context): Boolean = sp(ctx).getBoolean("data_bachao", false)
    fun setDataBachao(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("data_bachao", v).apply() }
    /** Upload defaults — autonomy: sawal kam, kaam zyada. Settings se badlo. */
    fun defaultVisibility(ctx: Context): String =
        sp(ctx).getString("upload_visibility", "Public") ?: "Public"
    fun setDefaultVisibility(ctx: Context, v: String) {
        sp(ctx).edit().putString("upload_visibility", v).apply()
    }
    fun madeForKids(ctx: Context): Boolean = sp(ctx).getBoolean("made_for_kids", false)
    fun setMadeForKids(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("made_for_kids", v).apply()
    }
    /** Wake word sensitivity: 0 kam (ghalat jagna kam) / 1 darmiyana / 2 zyada (miss kam). */
    fun wakeSensitivity(ctx: Context): Int =
        sp(ctx).getInt("wake_sensitivity", 1).coerceIn(0, 2)
    fun setWakeSensitivity(ctx: Context, v: Int) {
        sp(ctx).edit().putInt("wake_sensitivity", v.coerceIn(0, 2)).apply() }

    fun userName(ctx: Context): String = sp(ctx).getString("user_name", "") ?: ""
    fun setUserName(ctx: Context, v: String) { sp(ctx).edit().putString("user_name", v.trim()).apply() }

    // ---------- Allowlist ----------
    fun allowlist(ctx: Context): MutableSet<String> =
        HashSet(sp(ctx).getStringSet("allowlist", emptySet()) ?: emptySet())

    fun setAllowed(ctx: Context, pkg: String, allowed: Boolean) {
        val set = allowlist(ctx)
        if (allowed) set.add(pkg) else set.remove(pkg)
        sp(ctx).edit().putStringSet("allowlist", set).apply()
    }

    fun isAllowed(ctx: Context, pkg: String): Boolean = !blocklist(ctx).contains(pkg)

    // ---------- Memory ----------
    fun memories(ctx: Context): MutableList<String> {
        val raw = sp(ctx).getString("memories", "[]") ?: "[]"
        val out = mutableListOf<String>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) out.add(arr.getString(i))
        } catch (e: Exception) { }
        return out
    }

    fun saveMemories(ctx: Context, list: List<String>) {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        sp(ctx).edit().putString("memories", arr.toString()).apply()
    }

    fun addMemory(ctx: Context, fact: String) {
        // v1.9: same topic ki nayi baat purani ko badal deti hai
        // (pasand/rule update), duplicate nahi banta.
        if (fact.isNotBlank())
            saveMemories(ctx, MemoryRules.upsert(memories(ctx), fact))
    }

    // ---------- Chats ----------
    data class Msg(val role: String, val text: String, val ts: Long)
    data class Chat(val id: String, var title: String, val msgs: MutableList<Msg>, var updated: Long)

    fun loadChats(ctx: Context): MutableList<Chat> {
        val raw = sp(ctx).getString("chats", "[]") ?: "[]"
        val out = mutableListOf<Chat>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val msgs = mutableListOf<Msg>()
                val ma = o.optJSONArray("msgs") ?: JSONArray()
                for (j in 0 until ma.length()) {
                    val m = ma.getJSONObject(j)
                    msgs.add(Msg(m.optString("r"), m.optString("t"), m.optLong("ts")))
                }
                out.add(Chat(o.optString("id"), o.optString("title", "Chat"), msgs,
                    o.optLong("updated")))
            }
        } catch (e: Exception) { }
        return out.sortedByDescending { it.updated }.toMutableList()
    }

    fun saveChats(ctx: Context, chats: List<Chat>) {
        // Sirf aakhri 60 chats, har chat ke aakhri 200 messages — storage halka rahe.
        val arr = JSONArray()
        for (c in chats.sortedByDescending { it.updated }.take(60)) {
            val o = JSONObject()
            o.put("id", c.id); o.put("title", c.title); o.put("updated", c.updated)
            val ma = JSONArray()
            for (m in c.msgs.takeLast(200)) {
                val mo = JSONObject()
                mo.put("r", m.role); mo.put("t", m.text); mo.put("ts", m.ts)
                ma.put(mo)
            }
            o.put("msgs", ma); arr.put(o)
        }
        sp(ctx).edit().putString("chats", arr.toString()).apply()
    }
}
