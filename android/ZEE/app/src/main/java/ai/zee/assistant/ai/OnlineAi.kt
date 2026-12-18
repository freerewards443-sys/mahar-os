package ai.zee.assistant.ai

import android.content.Context
import ai.zee.assistant.data.Store
import ai.zee.assistant.security.SecureKey
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * Online AI brain — user's OWN API key, exactly like Mahar AI:
 * Gemini / Groq / OpenRouter, sensible free defaults, editable model,
 * fallback chain (primary first, then other providers that have a key).
 * No key = offline router still handles all device commands.
 * Keys are read from Keystore-encrypted storage and never logged.
 */
object OnlineAi {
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

    fun hasAnyKey(context: Context): Boolean = PROVIDERS.any { SecureKey.has(context, it) }

    /** Primary first, then remaining providers that have a saved key. */
    fun providerChain(context: Context, store: Store): List<String> {
        val primary = store.aiProvider
        val ordered = listOf(primary) + PROVIDERS.filter { it != primary }
        return ordered.filter { SecureKey.has(context, it) }
    }

    private const val SYSTEM_PROMPT =
        "You are ZEE, a premium female AI personal assistant on the user's Android phone. " +
        "Reply in the user's language: if they write Roman Urdu, reply in Roman Urdu; " +
        "if English, reply in English. Be warm, concise and helpful. " +
        "Never claim you performed a phone action you did not perform."

    /** Blocking call — run on IO dispatcher. Returns reply or throws with honest error. */
    fun chat(context: Context, store: Store, userText: String, history: List<Pair<Boolean, String>>): String {
        val chain = providerChain(context, store)
        if (chain.isEmpty()) throw IllegalStateException("No API key saved")
        var lastError: Exception? = null
        for (provider in chain) {
            try {
                val key = SecureKey.load(context, provider) ?: continue
                val model = store.modelFor(provider)
                return when (provider) {
                    "gemini" -> gemini(key, model, userText, history)
                    "groq" -> openAiCompat(
                        "https://api.groq.com/openai/v1/chat/completions",
                        key, model, userText, history
                    )
                    else -> openAiCompat(
                        "https://openrouter.ai/api/v1/chat/completions",
                        key, model, userText, history
                    )
                }
            } catch (e: Exception) {
                lastError = e // try next provider in fallback chain
            }
        }
        throw lastError ?: IllegalStateException("All providers failed")
    }

    /** Honest test-connection: tiny real request, reports success/failure. */
    fun testConnection(context: Context, store: Store, provider: String): String {
        val key = SecureKey.load(context, provider)
            ?: return "FAIL: ${providerName(provider)} ki key save nahi hai."
        return try {
            val model = store.modelFor(provider)
            val reply = when (provider) {
                "gemini" -> gemini(key, model, "Reply with exactly: OK", emptyList())
                "groq" -> openAiCompat(
                    "https://api.groq.com/openai/v1/chat/completions",
                    key, model, "Reply with exactly: OK", emptyList()
                )
                else -> openAiCompat(
                    "https://openrouter.ai/api/v1/chat/completions",
                    key, model, "Reply with exactly: OK", emptyList()
                )
            }
            "OK: ${providerName(provider)} ($model) connected. Jawab: ${reply.take(60)}"
        } catch (e: Exception) {
            "FAIL: ${providerName(provider)} — ${e.message?.take(160) ?: "unknown error"}"
        }
    }

    private fun postJson(url: String, headers: Map<String, String>, body: JSONObject): JSONObject {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20000
            readTimeout = 45000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.let {
            BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText()
        } ?: ""
        if (code !in 200..299) {
            // Surface provider error message (never the key)
            val msg = try {
                JSONObject(text).optJSONObject("error")?.optString("message") ?: text.take(160)
            } catch (e: Exception) { text.take(160) }
            throw IllegalStateException("HTTP $code: $msg")
        }
        return JSONObject(text)
    }

    private fun gemini(
        key: String, model: String, userText: String, history: List<Pair<Boolean, String>>
    ): String {
        val contents = JSONArray()
        history.takeLast(10).forEach { (fromUser, text) ->
            contents.put(
                JSONObject().put("role", if (fromUser) "user" else "model")
                    .put("parts", JSONArray().put(JSONObject().put("text", text)))
            )
        }
        contents.put(
            JSONObject().put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", userText)))
        )
        val body = JSONObject()
            .put("systemInstruction", JSONObject()
                .put("parts", JSONArray().put(JSONObject().put("text", SYSTEM_PROMPT))))
            .put("contents", contents)
        val resp = postJson(
            "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent",
            mapOf("x-goog-api-key" to key), body
        )
        val parts = resp.optJSONArray("candidates")?.optJSONObject(0)
            ?.optJSONObject("content")?.optJSONArray("parts")
        val sb = StringBuilder()
        if (parts != null) for (i in 0 until parts.length()) {
            sb.append(parts.optJSONObject(i)?.optString("text") ?: "")
        }
        val out = sb.toString().trim()
        if (out.isEmpty()) throw IllegalStateException("Gemini ne khaali jawab diya")
        return out
    }

    private fun openAiCompat(
        url: String, key: String, model: String,
        userText: String, history: List<Pair<Boolean, String>>
    ): String {
        val messages = JSONArray()
        messages.put(JSONObject().put("role", "system").put("content", SYSTEM_PROMPT))
        history.takeLast(10).forEach { (fromUser, text) ->
            messages.put(
                JSONObject().put("role", if (fromUser) "user" else "assistant")
                    .put("content", text)
            )
        }
        messages.put(JSONObject().put("role", "user").put("content", userText))
        val body = JSONObject().put("model", model).put("messages", messages)
        val resp = postJson(url, mapOf("Authorization" to "Bearer $key"), body)
        val out = resp.optJSONArray("choices")?.optJSONObject(0)
            ?.optJSONObject("message")?.optString("content")?.trim() ?: ""
        if (out.isEmpty()) throw IllegalStateException("Provider ne khaali jawab diya")
        return out
    }
}
