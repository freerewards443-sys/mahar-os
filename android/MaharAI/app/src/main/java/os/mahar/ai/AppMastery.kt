package os.mahar.ai

/**
 * App mastery — har app kholna pehchanna, Roman Urdu ghalat spelling samait.
 * "yutub", "watsap", "fesbuk" jaisi awaaz-se-likhi shaklein bhi chalti hain.
 * Pure logic hai, unit test hoti hai.
 */
object AppMastery {

    /** Roman Urdu / boli hui shakl -> asal app naam (lowercase). */
    val ALIASES = mapOf(
        "yutub" to "youtube", "youtub" to "youtube", "yu tube" to "youtube",
        "yt" to "youtube", "you tube" to "youtube",
        "yt studio" to "youtube studio", "studio" to "youtube studio",
        "creator studio" to "youtube studio",
        "watsap" to "whatsapp", "whatsap" to "whatsapp", "watsapp" to "whatsapp",
        "whats app" to "whatsapp", "wa" to "whatsapp",
        "fesbuk" to "facebook", "facebuk" to "facebook", "fb" to "facebook",
        "face book" to "facebook",
        "insta" to "instagram", "instagaram" to "instagram", "ig" to "instagram",
        "tik tok" to "tiktok", "tiktak" to "tiktok",
        "darazpk" to "daraz", "daraj" to "daraz",
        "gimail" to "gmail", "g mail" to "gmail", "mail" to "gmail",
        "galri" to "gallery", "gallary" to "gallery", "tasveerein" to "gallery",
        "photos" to "gallery", "photo" to "gallery",
        "kemra" to "camera", "camra" to "camera",
        "seting" to "settings", "setting" to "settings", "setings" to "settings",
        "playstor" to "play store", "play store" to "play store",
        "chrome" to "chrome", "browser" to "chrome",
        "map" to "maps", "naqsha" to "maps", "google maps" to "maps",
        "fons" to "phone", "call" to "phone", "dialer" to "phone",
        "ghari" to "clock", "alarm" to "clock",
        "calculator" to "calculator", "hisab" to "calculator",
        "file" to "files", "files" to "files", "download" to "files",
        "mesaj" to "messages", "message" to "messages", "sms" to "messages"
    )

    fun normalize(s: String): String =
        s.lowercase().trim()
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ").trim()

    /** Alias laga kar canonical naam. */
    fun canonical(raw: String): String {
        val n = normalize(raw)
        ALIASES[n]?.let { return it }
        // "yutub app" / "whatsapp wala" jaisi shaklein
        val stripped = n.removeSuffix(" app").removeSuffix(" wala").trim()
        return ALIASES[stripped] ?: stripped
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
            }
            prev = cur
        }
        return prev[b.length]
    }

    /** 0..100 score: kitna match hai. */
    fun score(query: String, label: String): Int {
        val q = canonical(query)
        val l = normalize(label)
        if (q.isBlank() || l.isBlank()) return 0
        if (q == l) return 100
        val qCompact = q.replace(" ", "")
        val lCompact = l.replace(" ", "")
        if (qCompact == lCompact) return 98
        if (l.startsWith(q) || q.startsWith(l)) return 90
        if (l.contains(q) || q.contains(l)) return 82
        // Pehla lafz match (misal "google photos" vs "photos")
        if (l.split(" ").any { it == q } || q.split(" ").any { it == l }) return 78
        val dist = levenshtein(qCompact, lCompact)
        val maxLen = maxOf(qCompact.length, lCompact.length)
        if (maxLen == 0) return 0
        val sim = 100 - (dist * 100 / maxLen)
        // Chhote naamon par sakhti, lambe par narmi
        return if (sim >= 62) sim - 8 else 0
    }

    /**
     * Installed apps (label to package) me se behtareen match.
     * Threshold se neeche ho to null — ghalat app kholne se behtar poochhna hai.
     */
    fun bestMatch(query: String,
                  apps: List<Pair<String, String>>): Pair<String, String>? {
        var best: Pair<String, String>? = null
        var bestScore = 0
        for (app in apps) {
            val s = score(query, app.first)
            if (s > bestScore) { bestScore = s; best = app }
        }
        return if (bestScore >= 55) best else null
    }

    /** Mashhoor apps ke package — deep link / share target ke liye. */
    val KNOWN_PACKAGES = mapOf(
        "youtube" to "com.google.android.youtube",
        "youtube studio" to "com.google.android.apps.youtube.creator",
        "whatsapp" to "com.whatsapp",
        "facebook" to "com.facebook.katana",
        "instagram" to "com.instagram.android",
        "tiktok" to "com.zhiliaoapp.musically",
        "daraz" to "com.daraz.android",
        "gmail" to "com.google.android.gm",
        "chrome" to "com.android.chrome",
        "play store" to "com.android.vending",
        "maps" to "com.google.android.apps.maps",
        "telegram" to "org.telegram.messenger",
        "snapchat" to "com.snapchat.android",
        "x" to "com.twitter.android",
        "twitter" to "com.twitter.android"
    )

    fun knownPackage(raw: String): String? = KNOWN_PACKAGES[canonical(raw)]
}
