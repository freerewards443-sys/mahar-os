package os.mahar.ai

import org.json.JSONObject

/** Model ke tool JSON ki parsing — pure logic, unit test hoti hai. */
object ToolProtocol {
    val KNOWN = setOf("browser_search", "browser_open", "browser_read",
        "browser_click", "open_app", "screen_read", "tap_text",
        "tap_number", "batch_tap", "screen_look", "fb_caption",
        "type_text", "scroll", "press", "remember", "share_latest_video",
        "share_media")

    fun parse(reply: String): JSONObject? {
        var t = reply.trim()
        if (t.startsWith("```")) {
            t = t.removePrefix("```json").removePrefix("```").trim()
            if (t.endsWith("```")) t = t.dropLast(3).trim()
        }
        // Model kabhi JSON se pehle/baad me text bhi likh deta hai —
        // pehla balanced {...} nikaal kar try karo.
        val start = t.indexOf('{')
        if (start < 0) return null
        var depth = 0; var inStr = false; var esc = false; var end = -1
        for (i in start until t.length) {
            val c = t[i]
            when {
                esc -> esc = false
                c == '\\' && inStr -> esc = true
                c == '"' -> inStr = !inStr
                !inStr && c == '{' -> depth++
                !inStr && c == '}' -> { depth--; if (depth == 0) { end = i; break } }
            }
        }
        if (end < 0) return null
        return try {
            val obj = JSONObject(t.substring(start, end + 1))
            val tool = obj.optString("tool")
            if (tool.isBlank() || tool !in KNOWN) null else obj
        } catch (e: Exception) { null }
    }

    /**
     * Multi-step plan: {"plan":[{tool...},{tool...}]} — model aik hi jawab me
     * poora plan deta hai, app locally chalati hai. Har step ki screen verify
     * hoti hai; step fail ho to plan ruk kar model dobara sochta hai.
     * Is se LLM round-trips 6-8 se ghat kar 1-2 reh jate hain.
     */
    fun parsePlan(reply: String): List<JSONObject>? {
        val obj = extractObject(reply) ?: return null
        val arr = obj.optJSONArray("plan") ?: return null
        if (arr.length() == 0) return null
        val out = mutableListOf<JSONObject>()
        for (i in 0 until minOf(arr.length(), 10)) {
            val step = arr.optJSONObject(i) ?: return null
            val tool = step.optString("tool")
            if (tool.isBlank() || tool !in KNOWN) return null
            out.add(step)
        }
        return out
    }

    /**
     * Plan salvage: aik step ghalat/unknown ho to poora plan phenkne ke
     * bajaye sahi steps chala lo. Pehle aisa hone par raw JSON hi jawab
     * ban jata tha aur kaam ruk jata tha — user ko "trained nahi" lagta tha.
     */
    fun parsePlanSalvage(reply: String): List<JSONObject>? {
        val obj = extractObject(reply) ?: return null
        val arr = obj.optJSONArray("plan") ?: return null
        val out = mutableListOf<JSONObject>()
        for (i in 0 until minOf(arr.length(), 10)) {
            val step = arr.optJSONObject(i) ?: continue
            val tool = step.optString("tool")
            if (tool.isNotBlank() && tool in KNOWN) out.add(step)
        }
        return if (out.isEmpty()) null else out
    }

    /** Jawab tool-JSON jaisa lagta hai lekin parse nahi hua? */
    fun looksLikeToolJson(reply: String): Boolean {
        val t = reply.trim()
        return t.contains("\"tool\"") || t.contains("\"plan\"")
    }

    internal fun extractObject(reply: String): JSONObject? {
        var t = reply.trim()
        if (t.startsWith("```")) {
            t = t.removePrefix("```json").removePrefix("```").trim()
            if (t.endsWith("```")) t = t.dropLast(3).trim()
        }
        val start = t.indexOf('{')
        if (start < 0) return null
        var depth = 0; var inStr = false; var esc = false; var end = -1
        for (i in start until t.length) {
            val c = t[i]
            when {
                esc -> esc = false
                c == '\\' && inStr -> esc = true
                c == '"' -> inStr = !inStr
                !inStr && c == '{' -> depth++
                !inStr && c == '}' -> { depth--; if (depth == 0) { end = i; break } }
            }
        }
        if (end < 0) return null
        return try { JSONObject(t.substring(start, end + 1)) } catch (e: Exception) { null }
    }

    // Risk label (OpenPhoneUse pattern): money/security/delete/send/
    // change = confirmation. Upload/Post user ke hukum ki ijazat se
    // hai — SAFE hai, confirmation NAHI.
    fun riskOf(target: String): PhoneHarness.Risk =
        PhoneHarness.riskOf(target)

    fun isDangerousTap(target: String): Boolean =
        PhoneHarness.needsConfirm(PhoneHarness.riskOf(target))
}
