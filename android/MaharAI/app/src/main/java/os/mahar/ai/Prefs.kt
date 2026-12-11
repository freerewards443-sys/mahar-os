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
        sp(ctx).edit().putString("primary_provider", id).apply()
    }

    /** Fallback chain: primary pehle, baqi jin ki key mojood hai. */
    fun providerChain(ctx: Context): List<String> {
        val primary = primaryProvider(ctx)
        val ordered = listOf(primary) + PROVIDERS.filter { it != primary }
        return ordered.filter { apiKey(ctx, it).isNotBlank() }
    }

    fun hasAnyKey(ctx: Context): Boolean = PROVIDERS.any { apiKey(ctx, it).isNotBlank() }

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

    fun setApiKey(ctx: Context, provider: String, key: String) {
        val clean = key.trim()
        if (clean.isEmpty()) {
            sp(ctx).edit().remove("key_$provider").apply(); return
        }
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
            val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
            val ct = Base64.encodeToString(
                cipher.doFinal(clean.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
            sp(ctx).edit().putString("key_$provider", "$iv:$ct").apply()
        } catch (e: Exception) {
            // Keystore fail ho to key save hi nahi karte — plain kabhi nahi.
            sp(ctx).edit().remove("key_$provider").apply()
        }
    }

    fun apiKey(ctx: Context, provider: String): String {
        val stored = sp(ctx).getString("key_$provider", null) ?: return ""
        return try {
            val parts = stored.split(":")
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
    fun themeMode(ctx: Context): String = sp(ctx).getString("theme", "system") ?: "system"
    fun setThemeMode(ctx: Context, v: String) { sp(ctx).edit().putString("theme", v).apply() }
    fun accent(ctx: Context): Int = sp(ctx).getInt("accent", Ui.ACCENTS[0].second)
    fun setAccent(ctx: Context, v: Int) { sp(ctx).edit().putInt("accent", v).apply() }
    fun ttsOn(ctx: Context): Boolean = sp(ctx).getBoolean("tts", false)
    fun setTtsOn(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("tts", v).apply() }
    fun researchDefault(ctx: Context): Boolean = sp(ctx).getBoolean("research", false)
    fun setResearchDefault(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("research", v).apply() }
    fun onboarded(ctx: Context): Boolean = sp(ctx).getBoolean("onboarded", false)
    fun setOnboarded(ctx: Context) { sp(ctx).edit().putBoolean("onboarded", true).apply() }
    /** Bubble mic toggle — OFF ho to speech recognition bilkul nahi chalti. */
    fun micEnabled(ctx: Context): Boolean = sp(ctx).getBoolean("mic_enabled", false)
    fun setMicEnabled(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean("mic_enabled", v).apply() }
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

    fun isAllowed(ctx: Context, pkg: String): Boolean = allowlist(ctx).contains(pkg)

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
        val list = memories(ctx)
        if (fact.isNotBlank() && !list.contains(fact.trim())) {
            list.add(fact.trim()); saveMemories(ctx, list)
        }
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
