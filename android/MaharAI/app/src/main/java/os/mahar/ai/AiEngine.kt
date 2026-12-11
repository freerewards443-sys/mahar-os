package os.mahar.ai

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.UnknownHostException

/**
 * AI brain — user ki apni free API key se online model.
 * Gemini (generateContent) + Groq/OpenRouter (OpenAI-compatible).
 * Aik provider fail/limit ho to agla khud chal jata hai.
 */
object AiEngine {

    data class Turn(val role: String, val text: String) // user / assistant
    class AiError(val urdu: String, val retryable: Boolean = true) : Exception(urdu)

    /** Chat jawab. Background thread se call karo. */
    fun chat(ctx: Context, system: String, history: List<Turn>): String {
        val chain = Prefs.providerChain(ctx)
        if (chain.isEmpty()) throw AiError(
            "API key nahi lagi. Settings mein ja kar Gemini ki free key lagao, phir main kaam shuru karoon ga.",
            retryable = false)
        var last: AiError? = null
        for (provider in chain) {
            try {
                return callProvider(ctx, provider, Prefs.apiKey(ctx, provider),
                    Prefs.model(ctx, provider), system, history)
            } catch (e: AiError) {
                last = e
                // Key ghalat ho to dusra provider phir bhi try karo (us ki key sahi ho sakti hai)
            }
        }
        throw last ?: AiError("Jawab nahi mila. Dobara try karo.")
    }

    /** Key test — onboarding/settings ke liye chhoti si live call. */
    fun testKey(provider: String, key: String, model: String): String {
        val ctxlessHistory = listOf(Turn("user", "Sirf 'OK' likho."))
        // Chhota maxTokens — free quota test par zaya na ho
        return when (provider) {
            "gemini" -> gemini(key, model, "Tum test assistant ho.", ctxlessHistory, 32)
            "groq" -> openAiCompat("https://api.groq.com/openai/v1/chat/completions",
                key, model, "Tum test assistant ho.", ctxlessHistory, null, 32)
            else -> openAiCompat("https://openrouter.ai/api/v1/chat/completions",
                key, model, "Tum test assistant ho.", ctxlessHistory,
                mapOf("HTTP-Referer" to "https://github.com/freerewards443-sys/mahar-os",
                      "X-Title" to "Mahar AI"), 32)
        }
    }

    /** Gemini ke usool: turns alternate hon, aakhri turn user ho. */
    internal fun normalizeHistory(history: List<Turn>): List<Turn> {
        val out = mutableListOf<Turn>()
        for (t in history.takeLast(30)) {
            val role = if (t.role == "assistant") "assistant" else "user"
            if (out.isEmpty() && role == "assistant") continue
            if (out.isNotEmpty() && out.last().role == role) {
                val prev = out.removeAt(out.lastIndex)
                out.add(Turn(role, prev.text + "\n" + t.text))
            } else out.add(Turn(role, t.text))
        }
        if (out.isEmpty() || out.last().role != "user")
            out.add(Turn("user", "Jawab do."))
        return out
    }

    internal fun buildGeminiBody(system: String, history: List<Turn>,
                                 maxTokens: Int): JSONObject {
        val body = JSONObject()
        body.put("systemInstruction", JSONObject().put("parts",
            JSONArray().put(JSONObject().put("text", system))))
        val contents = JSONArray()
        for (t in normalizeHistory(history)) {
            val role = if (t.role == "assistant") "model" else "user"
            contents.put(JSONObject().put("role", role).put("parts",
                JSONArray().put(JSONObject().put("text", t.text))))
        }
        body.put("contents", contents)
        body.put("generationConfig", JSONObject()
            .put("temperature", 0.7).put("maxOutputTokens", maxTokens))
        return body
    }

    private fun callProvider(ctx: Context, provider: String, key: String, model: String,
                             system: String, history: List<Turn>): String {
        return when (provider) {
            "gemini" -> gemini(key, model, system, history, 3072)
            // Groq free TPM sirf 8K hai — output chhota rakho warna 429
            "groq" -> openAiCompat("https://api.groq.com/openai/v1/chat/completions",
                key, model, system, history, null, 1536)
            else -> openAiCompat("https://openrouter.ai/api/v1/chat/completions",
                key, model, system, history,
                mapOf("HTTP-Referer" to "https://github.com/freerewards443-sys/mahar-os",
                      "X-Title" to "Mahar AI"), 3072)
        }
    }

    // ---------- Gemini ----------
    private fun gemini(key: String, model: String, system: String,
                       history: List<Turn>, maxTokens: Int): String {
        val safeModel = model.trim().replace(Regex("[^A-Za-z0-9._-]"), "")
        val url = "https://generativelanguage.googleapis.com/v1beta/models/" +
            safeModel + ":generateContent"
        val body = buildGeminiBody(system, history, maxTokens)
        val resp = post(url, body.toString(), mapOf("x-goog-api-key" to key))
        val json = try { JSONObject(resp) } catch (e: Exception) {
            throw AiError("Gemini ka jawab samajh nahi aya. Dobara try karo.")
        }
        val candidates = json.optJSONArray("candidates")
        if (candidates == null || candidates.length() == 0) {
            val block = json.optJSONObject("promptFeedback")?.optString("blockReason")
            throw AiError(if (!block.isNullOrBlank())
                "Gemini ne ye sawal rok diya ($block). Sawal badal kar poochho."
            else "Gemini se khaali jawab aya. Dobara try karo.")
        }
        val parts = candidates.getJSONObject(0).optJSONObject("content")
            ?.optJSONArray("parts") ?: JSONArray()
        val sb = StringBuilder()
        for (i in 0 until parts.length()) sb.append(parts.getJSONObject(i).optString("text"))
        val out = sb.toString().trim()
        if (out.isEmpty()) throw AiError("Gemini se khaali jawab aya. Dobara try karo.")
        return out
    }

    // ---------- Groq / OpenRouter ----------
    private fun openAiCompat(url: String, key: String, model: String, system: String,
                             history: List<Turn>, extraHeaders: Map<String, String>?,
                             maxTokens: Int): String {
        val msgs = JSONArray()
        msgs.put(JSONObject().put("role", "system").put("content", system))
        for (t in normalizeHistory(history)) {
            msgs.put(JSONObject().put("role", t.role).put("content", t.text))
        }
        val body = JSONObject()
            .put("model", model)
            .put("messages", msgs)
            .put("temperature", 0.7)
            .put("max_tokens", maxTokens)
        val headers = HashMap<String, String>()
        headers["Authorization"] = "Bearer $key"
        if (extraHeaders != null) headers.putAll(extraHeaders)
        val resp = post(url, body.toString(), headers)
        val json = try { JSONObject(resp) } catch (e: Exception) {
            throw AiError("Model ka jawab samajh nahi aya. Dobara try karo.")
        }
        val choices = json.optJSONArray("choices")
        if (choices == null || choices.length() == 0)
            throw AiError("Model se khaali jawab aya. Dobara try karo.")
        val out = choices.getJSONObject(0).optJSONObject("message")
            ?.optString("content")?.trim() ?: ""
        if (out.isEmpty()) throw AiError("Model se khaali jawab aya. Dobara try karo.")
        return out
    }

    // ---------- HTTP ----------
    private fun post(urlStr: String, jsonBody: String, headers: Map<String, String>): String {
        var conn: HttpURLConnection? = null
        try {
            conn = URL(urlStr).openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 20000
            conn.readTimeout = 90000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            for ((k, v) in headers) conn.setRequestProperty(k, v)
            conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = if (stream != null)
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            else ""
            if (code in 200..299) return text
            throw mapError(code, text)
        } catch (e: AiError) {
            throw e
        } catch (e: UnknownHostException) {
            throw AiError("Internet nahi mil raha. Wi-Fi/data check kar ke dobara try karo.")
        } catch (e: Exception) {
            throw AiError("Connection mein masla aya (${e.javaClass.simpleName}). Dobara try karo.")
        } finally {
            conn?.disconnect()
        }
    }

    private fun mapError(code: Int, body: String): AiError {
        val lower = body.lowercase()
        return when {
            code == 400 && (lower.contains("api key") || lower.contains("api_key")) ->
                AiError("API key ghalat lagti hai. Settings mein key dobara check karo.", false)
            code == 401 || code == 403 ->
                AiError("API key qabool nahi hui (ghalat ya band hai). Settings mein nayi free key lagao.", false)
            code == 404 ->
                AiError("Model nahi mila. Settings mein model ka naam check karo — shayad purana ho gaya hai.", false)
            code == 429 ->
                AiError("Free limit khatam ho gayi hai is provider ki. Dusra provider try kar raha hoon, warna kuch dair baad/kal dobara hoga.")
            code >= 500 ->
                AiError("Server ki taraf masla hai ($code). Thodi dair baad dobara try karo.")
            else -> AiError("Jawab nahi mila (error $code). Dobara try karo.")
        }
    }
}
