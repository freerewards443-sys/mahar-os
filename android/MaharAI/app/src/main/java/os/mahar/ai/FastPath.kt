package os.mahar.ai

import org.json.JSONObject

/**
 * Local fast-path: saade hukum bina LLM call ke foran chal jate hain.
 * Ye speed ka sab se bara faida hai — model ka intezar hi nahi.
 */
object FastPath {

    sealed class Action {
        data class Tool(val json: JSONObject, val doneText: String) : Action()
        data class Search(val query: String) : Action()
        object Time : Action()
    }

    private val COMPLEX = listOf("upload", "bhejo", "bhej", "post", "order",
        "khareed", "likho", "batao ke", "kyun", "kaise", "aur phir", "ke baad")

    fun parse(raw: String): Action? {
        val t = raw.trim().lowercase().removeSuffix(".").removeSuffix("!")
        if (t.isEmpty() || t.length > 80) return null

        // Time — phone ki ghari, foran
        if (t in setOf("time batao", "kya time hai", "abhi kya time hai",
                "time kya hai", "waqt batao", "abhi time batao", "time"))
            return Action.Time

        // Back / Home / Recents / Scroll
        if (t in setOf("back jao", "peeche jao", "back karo", "wapas jao"))
            return tool("press", "key" to "back", "Peeche chala gaya.")
        if (t in setOf("home jao", "home screen", "home karo"))
            return tool("press", "key" to "home", "Home screen par aa gaya.")
        if (t in setOf("recent apps", "recents kholo", "recent kholo"))
            return tool("press", "key" to "recents", "Recent apps khol diye.")
        if (t in setOf("neeche scroll karo", "scroll down", "neeche karo", "scroll karo"))
            return tool("scroll", "direction" to "down", "Neeche scroll kar diya.")
        if (t in setOf("upar scroll karo", "scroll up", "upar karo"))
            return tool("scroll", "direction" to "up", "Upar scroll kar diya.")

        // Search: "X search karo" / "google par X search karo"
        val searchMatch = Regex("""^(?:google (?:par|pe) )?(.+?) (?:search karo|search kar|dhoondo)$""")
            .find(t)
        if (searchMatch != null) {
            val q = searchMatch.groupValues[1].trim()
            if (q.length in 2..60) return Action.Search(q)
        }

        // App kholo: "YouTube kholo" / "kholo YouTube" — sirf saade hukum par,
        // bara kaam (upload/bhejo waghera) LLM+playbook se jayega.
        if (COMPLEX.none { t.contains(it) }) {
            val m1 = Regex("""^(.+?) (?:kholo|open karo|open kar|chalao)$""").find(t)
            val m2 = Regex("""^(?:kholo|open karo) (.+)$""").find(t)
            val name = (m1?.groupValues?.get(1) ?: m2?.groupValues?.get(1))?.trim()
            if (!name.isNullOrBlank() && name.length in 2..30 &&
                !name.contains(" ")) {
                return tool("open_app", "name" to name, "")
            }
            if (!name.isNullOrBlank() && name.length in 2..30 &&
                name.split(" ").size <= 3) {
                return tool("open_app", "name" to name, "")
            }
        }
        return null
    }

    private fun tool(name: String, arg: Pair<String, String>, done: String): Action.Tool {
        val o = JSONObject().put("tool", name).put(arg.first, arg.second)
        return Action.Tool(o, done)
    }
}
