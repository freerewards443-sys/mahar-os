package os.mahar.ai

import org.json.JSONObject

/** Model ke tool JSON ki parsing — pure logic, unit test hoti hai. */
object ToolProtocol {
    val KNOWN = setOf("browser_search", "browser_open", "browser_read",
        "open_app", "screen_read", "tap_text", "type_text", "scroll",
        "press", "remember")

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

    private val DANGER = listOf("send", "bhejo", "bhej", "pay", "payment",
        "delete", "buy", "khareed", "order", "confirm", "transfer",
        "remove", "uninstall", "place order", "checkout", "submit")

    fun isDangerousTap(target: String): Boolean {
        val lower = target.lowercase()
        return DANGER.any { lower.contains(it) }
    }
}
