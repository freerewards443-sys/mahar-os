package os.mahar.ai

/**
 * MEMORY MANAGEMENT (v1.9): user ki pasand aur confirmation rules
 * structured yaad — aik hi topic par nayi baat purani ko BADAL deti hai
 * (misal pehle "poochh kar bhejo", baad me "poochhe baghair bhejo" —
 * sirf nayi wali rehti hai). Ye yaad saari chats/sessions me rehti hai
 * (Prefs), Settings > Yaad me dekho/badlo/delete karo.
 */
object MemoryRules {

    /** Fact kis topic ki hai — same topic = update, duplicate nahi. */
    fun keyOf(fact: String): String {
        val t = fact.lowercase()
        return when {
            listOf("confirm", "poochh", "pooch", "ijazat", "permission",
                "baghair poochhe", "bina poochhe").any { t.contains(it) } ->
                "confirmation-rule"
            listOf("mera naam", "my name", "naam hai").any { t.contains(it) } ->
                "user-name"
            listOf("sheher", "city", "rehta hoon", "rehti hoon", "gao",
                "village").any { t.contains(it) } -> "user-city"
            listOf("zuban", "language", "roman urdu", "urdu me jawab",
                "english me jawab").any { t.contains(it) } -> "language"
            listOf("visibility", "public rakho", "private rakho",
                "unlisted").any { t.contains(it) } -> "upload-visibility"
            listOf("awaaz", "voice", "uzma", "asad", "fasih", "aegis")
                .any { t.contains(it) } -> "voice-pref"
            listOf("hamesha", "kabhi mat", "kabhi nahi", "rule", "usool",
                "ab se", "aindah").any { t.contains(it) } ->
                "rule:" + topicWords(t).take(4).joinToString("-")
            else -> "fact:" + topicWords(t).take(4).joinToString("-")
        }
    }

    /**
     * Topic alfaaz: polarity/rule alfaaz (hamesha/kabhi mat/nahi/baghair…)
     * hata kar — taake "hamesha subah message bhejo" aur "kabhi mat subah
     * message bhejo" AIK hi topic par ayen aur nayi baat purani ko badal
     * de (newest wins), dono saath na rahen.
     */
    private val STOP = setOf("hamesha", "kabhi", "mat", "nahi", "nahin",
        "rule", "usool", "ab", "se", "aindah", "yaad", "rakho", "rakhna",
        "baghair", "bina", "karna", "karo", "kar", "hai", "hain", "ko",
        "ka", "ki", "ke", "me", "mein", "par", "aur", "bhi", "ye", "wo",
        "mera", "meri", "mujhe", "tum", "aap", "please", "zaroor")
    fun topicWords(t: String): List<String> =
        t.lowercase().replace(Regex("[^a-z0-9 ]"), " ")
            .split(" ").filter { it.length > 2 && it !in STOP }
            .distinct()

    /** Do baatein aik hi topic par takrati hain? (same key ya topic overlap) */
    fun conflicts(a: String, b: String): Boolean {
        if (keyOf(a) == keyOf(b)) return true
        val ta = topicWords(a).toSet(); val tb = topicWords(b).toSet()
        if (ta.isEmpty() || tb.isEmpty()) return false
        val overlap = ta.intersect(tb).size
        return overlap >= 2 && overlap * 2 >= minOf(ta.size, tb.size)
    }

    fun isRule(fact: String): Boolean {
        val k = keyOf(fact)
        return k == "confirmation-rule" || k.startsWith("rule:")
    }

    /** Nayi list: same-key purani entry hat kar nayi lagti hai. */
    fun upsert(list: List<String>, fact: String): List<String> {
        val clean = fact.trim()
        if (clean.isBlank()) return list
        val key = keyOf(clean)
        // Newest wins: same-key YA topic par takrane wali purani baat
        // hat jati hai — naya rule purane conflicting rule ko override.
        val out = list.filter {
            keyOf(it) != key &&
                !(conflicts(it, clean) && (isRule(it) || isRule(clean)))
        }.toMutableList()
        out.add(clean)
        return out.takeLast(80)
    }

    /** Prompt hissa: rules alag, pasand alag — har chat me jata hai. */
    fun promptSection(memories: List<String>): String {
        if (memories.isEmpty()) return ""
        val rules = memories.filter { isRule(it) }
        val facts = memories.filter { !isRule(it) }
        val sb = StringBuilder()
        if (rules.isNotEmpty()) {
            sb.append("\nUSER KE RULES (har chat me laagu, in par amal lazmi; " +
                "user rule badle to remember tool se naya rule yaad karo, " +
                "purana khud badal jayega):\n")
            rules.take(20).forEach { sb.append("- ").append(it).append("\n") }
        }
        if (facts.isNotEmpty()) {
            sb.append("\nUser ke baare me yaad rakhi hui baatein (memory):\n")
            facts.take(40).forEach { sb.append("- ").append(it).append("\n") }
        }
        return sb.toString()
    }

    /**
     * User ke hukum me rule wali baat pehchano taake LLM ke baghair bhi
     * foran yaad ho jaye. Sirf saaf rule jumlay — aam hukum nahi.
     */
    fun detectRuleInCommand(text: String): String? {
        val t = text.trim()
        val low = t.lowercase()
        val markers = listOf("hamesha", "kabhi mat", "kabhi nahi",
            "ab se", "aindah", "yaad rakho", "yaad rakhna",
            "poochh kar", "pooch kar", "baghair poochhe",
            "bina poochhe", "confirm kar ke", "meri pasand")
        if (markers.none { low.contains(it) }) return null
        if (t.length < 12 || t.length > 220) return null
        return t
    }
}
