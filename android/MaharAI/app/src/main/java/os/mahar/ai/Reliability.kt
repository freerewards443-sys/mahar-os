package os.mahar.ai

import java.security.MessageDigest

/**
 * v2.6 reliability core — pure logic (Android-free) taake har fix unit
 * test ho sake: wake word, net debounce, voice flow, speech cleanup,
 * tool watchdog, tap verify, duplicate guard, login live-check,
 * settings catalog.
 */

// ---------- 1) Wake word ----------
object WakeWord {
    enum class Sensitivity { LOW, NORMAL, HIGH }

    fun sensitivityOf(v: Int): Sensitivity = when (v) {
        0 -> Sensitivity.LOW
        2 -> Sensitivity.HIGH
        else -> Sensitivity.NORMAL
    }

    private val EXACT = setOf("mahar", "mahaar", "مہر", "مہار")
    private val NEAR = setOf("maher", "mehar", "mahr", "maharji",
        "mahar ji", "hey mahar", "hi mahar", "o mahar", "aye mahar",
        "suno mahar", "mahar suno", "mahar bhai",
        // v2.9 Rehan report: "Hello Mahar" bol raha, app nahi khul rahi
        "hello mahar", "hallo mahar", "helo mahar", "hello mahaar",
        "hello maher", "hello mehar", "suno mahaar", "mahar hello",
        "ہیلو مہار", "ہیلو مہر", "سنو مہار")
    /** Baghair space wali garbled shaklein: "hellomahar" waghera. */
    private val JOINED = listOf("hellomahar", "hellomahaar",
        "sunomahar", "maharsuno", "heymahar")

    /**
     * LOW: sirf saaf alag lafz "mahar" (ghalat jagna kam).
     * NORMAL: aam shaklein + jumlay me mahar.
     * HIGH: qareebi garbled shaklein bhi (miss kam, ghalat jagna zyada).
     * Sach: ye dedicated wake engine nahi — recognizer loop hai.
     */
    fun isWake(text: String, s: Sensitivity): Boolean {
        val t = text.lowercase().replace(Regex("[^a-z\\u0600-\\u06FF ]"), " ")
            .replace(Regex("\\s+"), " ").trim()
        if (t.isEmpty()) return false
        val words = t.split(" ")
        if (words.any { it in EXACT }) return true
        val joined = t.replace(" ", "")
        if (JOINED.any { joined.contains(it) }) return true
        if (s == Sensitivity.LOW) return false
        if (NEAR.any { t == it || t.startsWith("$it ") || t.endsWith(" $it") })
            return true
        if (words.any { it in setOf("maher", "mehar", "maharji") })
            return true
        if (s == Sensitivity.NORMAL) return false
        // HIGH: aik harf idhar udhar wali garbled shakl bhi
        return words.any { w ->
            w.length in 4..7 && editDistance(w, "mahar") <= 1
        }
    }

    fun editDistance(a: String, b: String): Int {
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]; dp[0] = i
            for (j in 1..b.length) {
                val tmp = dp[j]
                dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1,
                    prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = tmp
            }
        }
        return dp[b.length]
    }

    /**
     * Recognizer error ke baad dobara sunne ka waqfa (ms); -1 = ruk jao.
     * Pehle har error par 700ms loop tha — permission/network error par
     * bhi ghoomta rehta tha (battery + atakna). Ab: khamoshi par foran,
     * busy/network par backoff, permission par saaf rukna.
     * Error codes SpeechRecognizer ke hain.
     */
    fun restartDelayMs(error: Int, streak: Int): Long = when (error) {
        9 -> -1L // ERROR_INSUFFICIENT_PERMISSIONS
        6, 7 -> if (streak > 12) 2500L else 350L // timeout / no match
        8 -> minOf(8000L, 900L * (streak + 1)) // recognizer busy
        1, 2, 4 -> minOf(30000L, 3000L * (streak + 1)) // network/server
        3, 5 -> minOf(10000L, 1500L * (streak + 1)) // audio/client
        else -> minOf(15000L, 2000L * (streak + 1))
    }
}

// ---------- 2) Online state debounce / guard ----------
/**
 * Network callback baar baar fire hota hai (Wi-Fi/mobile switch, caps
 * change) — pehle har onAvailable par queue drain + risky prompt dobara
 * ban jata tha (loop atakna). Ye guard: sirf offline->online tabdeeli
 * par, aur kam az kam [minIntervalMs] waqfe se, action ki ijazat.
 */
class NetGuard(private val minIntervalMs: Long = 4000L) {
    private var lastOnline: Boolean? = null
    private var lastActAt = 0L

    @Synchronized
    fun onState(online: Boolean, now: Long): Boolean {
        val prev = lastOnline
        lastOnline = online
        if (!online) return false
        val transition = prev != true
        if (!transition) return false
        if (now - lastActAt < minIntervalMs) return false
        lastActAt = now
        return true
    }

    @Synchronized fun reset() { lastOnline = null; lastActAt = 0L }
}

// ---------- 3) Voice-to-text cleanup (garbled Roman Urdu) ----------
object SpeechCleanup {
    private val PHRASES = listOf(
        "whats app" to "whatsapp", "what's app" to "whatsapp",
        "wats app" to "whatsapp", "you tube" to "youtube",
        "face book" to "facebook", "insta gram" to "instagram",
        "tick tock" to "tiktok", "tik tok" to "tiktok",
        "play store" to "play store", "screen shot" to "screenshot",
        "flash light" to "torch", "call karo" to "call karo",
        "video call" to "video call", "voice note" to "voice note",
        "khul jao" to "kholo", "band kar do" to "band karo",
        "bhej do" to "bhejo", "laga do" to "lagao",
        "chala do" to "chalao", "dekh lo" to "dekho",
        "sun lo" to "suno", "kar do" to "karo"
    )

    private val WORDS = mapOf(
        // apps / platforms (garbled shaklein)
        "yutub" to "youtube", "yutube" to "youtube", "utube" to "youtube",
        "youtub" to "youtube", "watsap" to "whatsapp",
        "whatsap" to "whatsapp", "whtsapp" to "whatsapp",
        "fesbuk" to "facebook", "facebuk" to "facebook",
        "fb" to "facebook", "insta" to "instagram",
        "instagaram" to "instagram", "tiktak" to "tiktok",
        "telgram" to "telegram", "telegramm" to "telegram",
        "gugal" to "google", "goggle" to "google",
        "krome" to "chrome", "crome" to "chrome",
        "gimel" to "gmail", "gmail" to "gmail", "emell" to "email",
        "kamra" to "camera", "camra" to "camera",
        "galri" to "gallery", "gallary" to "gallery",
        "seting" to "settings", "setting" to "settings",
        "setings" to "settings",
        // hukum wale alfaaz
        "kholoo" to "kholo", "kholu" to "kholo", "kholo" to "kholo",
        "kolo" to "kholo", "khol" to "kholo",
        "bando" to "band karo", "bandh" to "band",
        "bheju" to "bhejo", "bhejoo" to "bhejo", "bejo" to "bhejo",
        "apload" to "upload", "uplod" to "upload", "applod" to "upload",
        "vedio" to "video", "vdo" to "video", "vidio" to "video",
        "foto" to "photo", "tasver" to "tasveer", "tasvir" to "tasveer",
        "mesg" to "message", "massege" to "message",
        "mesage" to "message", "paigham" to "message",
        "kaal" to "call", "kol" to "call",
        "serch" to "search", "sarch" to "search",
        "torc" to "torch", "torchh" to "torch",
        "batri" to "battery", "battri" to "battery",
        "bataoo" to "batao", "bata" to "batao",
        "karoo" to "karo", "karu" to "karo",
        "jalaoo" to "jalao", "bujao" to "bujhao",
        "awaaz" to "awaz", "awaj" to "awaz",
        "tezz" to "tez", "ziyada" to "zyada", "jada" to "zyada",
        "mahr" to "mahar", "mahaar" to "mahar", "maher" to "mahar",
        "suno" to "suno", "sunoo" to "suno",
        "ruko" to "ruko", "rukoo" to "ruko",
        "chalao" to "chalao", "chala" to "chalao",
        "lagaoo" to "lagao", "dalo" to "dalo", "daalo" to "dalo",
        "nikalo" to "nikalo", "hatao" to "hatao",
        "dikhao" to "dikhao", "dekho" to "dekho",
        "likho" to "likho", "likhoo" to "likho",
        "parho" to "parho", "padho" to "parho",
        "khelo" to "khelo", "game" to "game",
        "waqt" to "time", "tame" to "time", "taim" to "time",
        "tariq" to "tariq", "tarikh" to "tariq",
        "paisa" to "paisa", "paise" to "paise", "paisay" to "paise",
        "shukria" to "shukriya", "shukriya" to "shukriya",
        "theek" to "theek", "thik" to "theek",
        "acha" to "acha", "accha" to "acha",
        "nahin" to "nahi", "nhi" to "nahi",
        "haan" to "haan", "han" to "haan",
        "abhi" to "abhi", "abi" to "abhi",
        "jaldi" to "jaldi", "foran" to "foran", "forun" to "foran"
    )

    /**
     * Suna hua text saaf karo: phrase pehle, phir lafz-ba-lafz dictionary,
     * dohraye hue hukum alfaaz aik dafa. Asal jumla bigaadna nahi —
     * sirf maloom garbled shaklein badalti hain.
     */
    fun clean(raw: String): String {
        var t = " " + raw.lowercase().trim()
            .replace(Regex("\\s+"), " ") + " "
        for ((from, to) in PHRASES) t = t.replace(" $from ", " $to ")
        val words = t.trim().split(" ").filter { it.isNotEmpty() }
            .map { w ->
                val bare = w.trim('.', ',', '!', '?')
                WORDS[bare] ?: w
            }
        val out = mutableListOf<String>()
        for (w in words) {
            // "video video kholo" jaisi dohrai aik dafa
            if (out.lastOrNull() == w && w.length > 2) continue
            out.add(w)
        }
        return out.joinToString(" ").trim()
    }

    /** Alternatives me se behtareen: confidence + hukum alfaaz score,
     *  pehle garbled cleanup. Voice.pickBestAlternative yahi chalata hai. */
    fun pickBest(alternatives: List<String>,
                 confidences: FloatArray?): String {
        if (alternatives.isEmpty()) return ""
        val commandWords = listOf("kholo", "upload", "bhejo", "bhej", "karo",
            "youtube", "whatsapp", "facebook", "instagram", "tiktok",
            "video", "search", "batao", "ruko", "band", "game", "torch",
            "time", "photo", "message", "call", "lagao", "dalo", "post",
            "share", "chalao", "jalao", "awaz", "battery", "settings",
            "screenshot", "camera", "gallery", "mahar", "suno")
        val cleaned = alternatives.map { clean(it) }
        var best = cleaned.first().trim()
        var bestScore = -1.0
        cleaned.forEachIndexed { i, alt ->
            val tx = alt.lowercase()
            var score = (confidences?.getOrNull(i)?.toDouble() ?: 0.5) * 2
            score += commandWords.count { tx.contains(it) } * 1.5
            if (tx.length in 4..80) score += 0.5
            if (score > bestScore) { bestScore = score; best = alt.trim() }
        }
        return best
    }
}

// ---------- Voice flow state machine (mic -> box -> send) ----------
/**
 * Composer voice ka pakka flow. Pehle bug: partial sirf hint me tha,
 * final seedha sendMessage (busy ho to khamoshi se ghayab), timeout par
 * suna hua hukum cancel, Enter newline tha. Ab ye machine har halat me
 * batati hai kya karna hai — suna hua hukum KABHI ghayab nahi hota.
 */
object VoiceFlow {
    enum class State { IDLE, LISTENING, HEARD, ERROR }
    enum class Action {
        START_LISTEN, SHOW_PARTIAL, SEND_NOW, KEEP_IN_BOX,
        STOP_LISTEN, SHOW_ERROR, NOTHING
    }

    data class Result(val state: State, val action: Action,
                      val text: String = "", val message: String = "")

    /** Mic tap: sun nahi raha to suno; sun raha hai aur kuch suna hai
     *  to wahi bhej do (tap = "bas, bhej do"); kuch nahi suna to band. */
    fun onMicTap(state: State, heardSoFar: String): Result = when {
        state != State.LISTENING ->
            Result(State.LISTENING, Action.START_LISTEN)
        heardSoFar.trim().length >= 3 ->
            Result(State.HEARD, Action.SEND_NOW, heardSoFar.trim())
        else -> Result(State.IDLE, Action.STOP_LISTEN)
    }

    fun onPartial(partial: String): Result =
        if (partial.isBlank()) Result(State.LISTENING, Action.NOTHING)
        else Result(State.LISTENING, Action.SHOW_PARTIAL, partial.trim())

    /** Final result: busy na ho to auto-send; busy ho to box me mehfooz
     *  (ghayab nahi) — kaam khatam ho to Enter/send se jayega. */
    fun onFinal(text: String, busy: Boolean): Result {
        val t = text.trim()
        if (t.isEmpty()) return Result(State.IDLE, Action.NOTHING)
        return if (busy) Result(State.HEARD, Action.KEEP_IN_BOX, t,
            "Kaam chal raha hai — hukum box me mehfooz hai, " +
                "khatam hote hi Enter dabao, bhej doon ga.")
        else Result(State.HEARD, Action.SEND_NOW, t)
    }

    /** Timeout/error: kuch suna tha to wahi hukum mukammal karo
     *  (cancel nahi); kuch nahi suna to wajah + retry. */
    fun onTimeoutOrError(heardSoFar: String, busy: Boolean,
                         errorMessage: String): Result {
        val t = heardSoFar.trim()
        if (t.length >= 3) return onFinal(t, busy)
        return Result(State.ERROR, Action.SHOW_ERROR, "",
            errorMessage.ifBlank { "Kuch suna nahi — dobara bolo 🎙️" })
    }

    /** Enter/send: box me text hai to bhejo (busy ho to pehle rukna
     *  nahi — text mehfooz, wajah batao). Shift+Enter = nayi line. */
    fun onEnter(boxText: String, busy: Boolean,
                shiftPressed: Boolean): Result {
        if (shiftPressed) return Result(State.IDLE, Action.NOTHING)
        val t = boxText.trim()
        if (t.isEmpty()) return Result(State.IDLE, Action.NOTHING)
        return if (busy) Result(State.HEARD, Action.KEEP_IN_BOX, t,
            "Kaam chal raha hai — hukum box me hai, khatam hote hi " +
                "Enter dabao.")
        else Result(State.HEARD, Action.SEND_NOW, t)
    }
}

// ---------- 5) Tool timeout / watchdog ----------
object ToolGuard {
    /** Har tool ki had (ms) — lambe task freeze nahi honge. */
    fun timeoutMs(tool: String): Long = when (tool) {
        "browser_search", "browser_open" -> 60_000L
        "browser_read", "browser_click" -> 45_000L
        "screen_look" -> 60_000L
        "share_latest_video", "share_media" -> 45_000L
        "open_app" -> 30_000L
        "batch_tap" -> 90_000L
        "tap_text", "tap_number", "type_text", "scroll", "press",
        "screen_read" -> 30_000L
        else -> 45_000L
    }

    /** Watchdog: heartbeat ruke ya had guzre to stale. */
    fun isStale(startedAt: Long, lastBeatAt: Long, now: Long,
                timeoutMs: Long, heartbeatMs: Long = 20_000L): Boolean =
        now - startedAt > timeoutMs || now - lastBeatAt > heartbeatMs

    fun progressNote(tool: String, elapsedMs: Long): String =
        "⏳ $tool chal raha hai… ${elapsedMs / 1000}s " +
            "(atak jaye to khud ruk kar wajah doon ga)"
}

// ---------- 6) Tap verify (screen desync) ----------
object TapVerify {
    fun norm(s: String): String = s.lowercase()
        .replace(Regex("\\s+"), " ").trim()

    enum class Match { EXACT, UNIQUE_CONTAINS, AMBIGUOUS, NONE }

    /** Label candidates me pakka match hai ya nahi. Ambiguous par tap
     *  NAHI — ghalat jagah dabne se behtar rukna hai. */
    fun matchOf(wanted: String, candidateLabels: List<String>): Match {
        val w = norm(wanted)
        if (w.isEmpty()) return Match.NONE
        val labels = candidateLabels.map { norm(it) }
        val exact = labels.count { it == w }
        if (exact == 1) return Match.EXACT
        if (exact > 1) return Match.AMBIGUOUS
        val contains = labels.count { it.contains(w) || w.contains(it) && it.length >= 3 }
        return when {
            contains == 1 -> Match.UNIQUE_CONTAINS
            contains > 1 -> Match.AMBIGUOUS
            else -> Match.NONE
        }
    }

    /** Element hila hai? (scroll/loading ke baad jagah badli) */
    fun moved(oldCx: Int, oldCy: Int, newCx: Int, newCy: Int,
              thresholdPx: Int = 120): Boolean =
        kotlin.math.abs(newCx - oldCx) >= thresholdPx ||
            kotlin.math.abs(newCy - oldCy) >= thresholdPx

    private val LOADING = listOf("loading", "please wait", "uploading",
        "processing", "saving", "publishing", "posting…", "posting...",
        "intezaar", "load ho raha", "upload ho raha")

    fun looksLoading(screenText: String): Boolean {
        val s = screenText.lowercase()
        return LOADING.any { s.contains(it) } ||
            Regex("\\b\\d{1,3}%\\b").containsMatchIn(s) &&
                (s.contains("upload") || s.contains("load"))
    }

    /** Screen settle: lagataar do signature aik jaise = ruk gayi. */
    fun isSettled(signatures: List<String>): Boolean {
        if (signatures.size < 2) return false
        val last = signatures.last()
        return last.isNotBlank() && last == signatures[signatures.size - 2]
    }
}

// ---------- 7) Duplicate guard — ALL platforms ----------
object PublishGuard {
    const val WINDOW_MS = 48L * 3600 * 1000

    /** Package se platform pehchano — guard har platform par hai. */
    fun platformOf(pkg: String): String {
        val p = pkg.lowercase()
        return when {
            p.contains("facebook") || p.contains("katana") -> "facebook"
            p.contains("instagram") -> "instagram"
            p.contains("youtube") -> "youtube"
            p.contains("tiktok") || p.contains("musically") -> "tiktok"
            p.contains("whatsapp") -> "whatsapp"
            p.contains("telegram") -> "telegram"
            p.contains("twitter") || p == "com.twitter.android" -> "x"
            p.contains("snapchat") -> "snapchat"
            p.contains("linkedin") -> "linkedin"
            p.isBlank() -> "unknown"
            else -> p
        }
    }

    private val PUBLISH_WORDS = listOf("post", "share", "publish",
        "upload", "send", "tweet", "lagao", "bhejo")

    /** Ye tap publish wala hai? (Post/Share/Publish/Upload/Send…) */
    fun isPublishTap(pkg: String, label: String): Boolean {
        if (pkg.isBlank()) return false
        val l = label.lowercase().trim()
        return PUBLISH_WORDS.any { l == it || l.startsWith("$it ") ||
            l.endsWith(" $it") }
    }

    /** Caption + file pehchan ka hash, platform ke saath. */
    fun contentHash(platform: String, caption: String,
                    fileKey: String): String {
        val norm = platform.lowercase().trim() + "|" +
            caption.lowercase().replace(Regex("\\s+"), " ").trim() +
            "|" + fileKey.lowercase().trim()
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(norm.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }

    /** File pehchan: naam + size + date — wahi file dobara pakri jaye. */
    fun fileKey(name: String, size: Long, dateAdded: Long): String =
        name.lowercase().trim() + ":" + size + ":" + dateAdded

    fun isDuplicateAt(recordedAt: Long, now: Long): Boolean =
        recordedAt > 0 && now - recordedAt in 0 until WINDOW_MS
}

// ---------- 8) Login state — live-check, cache se daawa nahi ----------
object LoginState {
    enum class Verdict { LOGGED_IN, LOGGED_OUT, UNKNOWN }

    private val OUT_MARKERS = listOf("log in", "login", "sign in",
        "forgot password", "create new account",
        "mobile number or email", "password bhool", "sign up")
    private val IN_MARKERS = listOf("what's on your mind",
        "create post", "write something", "create story",
        "friend requests", "notifications", "stories", "reels",
        "profile", "menu", "home", "search")

    /**
     * Sirf TAAZA live screen se faisla. Cache/purani maloomat se
     * "login expire ho gaya" KABHI nahi — live text na ho ya purana
     * ho to UNKNOWN (pehle live check karo).
     */
    fun assess(liveText: String?, liveAtMs: Long, nowMs: Long,
               freshMs: Long = 15_000L): Verdict {
        if (liveText.isNullOrBlank()) return Verdict.UNKNOWN
        if (liveAtMs <= 0 || nowMs - liveAtMs > freshMs)
            return Verdict.UNKNOWN
        val s = liveText.lowercase()
        val outHits = OUT_MARKERS.count { s.contains(it) }
        val inHits = IN_MARKERS.count { s.contains(it) }
        return when {
            inHits >= 2 && outHits <= 1 -> Verdict.LOGGED_IN
            outHits >= 2 && inHits == 0 -> Verdict.LOGGED_OUT
            else -> Verdict.UNKNOWN
        }
    }

    /** User ko kya kehna hai — UNKNOWN par expiry ka daawa mana hai. */
    fun claimUrdu(v: Verdict): String = when (v) {
        Verdict.LOGGED_IN -> "Login hai ✅ (live check kiya)"
        Verdict.LOGGED_OUT -> "Login nahi hai — login page live dekha hai"
        Verdict.UNKNOWN ->
            "Login ki halat pakki nahi — pehle live check karoon ga, " +
                "andaze se expire nahi kahoon ga"
    }
}

// ---------- 10) Settings categories + search ----------
object SettingsCatalog {
    data class Category(val id: String, val title: String,
                        val keywords: String)

    val CATEGORIES = listOf(
        Category("apps", "📱 Apps", "apps allowlist blocklist konsi app chala"),
        Category("network", "📶 Network / Data", "network data bachao offline queue internet wifi"),
        Category("voice", "🎙️ Voice", "voice awaaz mic wake word tts uzma asad piper speaker sunna"),
        Category("live", "🔴 Live Session", "live session joyride screen mic sunna tile widget countdown"),
        Category("notifications", "🔔 Notifications", "notifications summary urgent khabar"),
        Category("call", "📞 Call", "call mode phone jawab report whatsapp call"),
        Category("browser", "🌐 Browser", "browser website research search page"),
        Category("learning", "🎓 Learning", "seekho skills lessons yaad memory seekhi"),
        Category("safety", "🛡️ Safety / Permissions", "safety permissions ijazat accessibility overlay mic camera"),
        Category("brain", "🔑 Brain / API key", "api key gemini groq openrouter model provider"),
        Category("look", "🎨 Theme", "theme rang accent dark light"),
        Category("chats", "💬 Chats", "chats guftagu history"),
        Category("features", "⚙️ Features", "features on off toggle battery"),
        Category("update", "🔄 Update / About", "update version about report")
    )

    /** Search: title/keywords me lafz mile to category dikhao. */
    fun search(query: String): List<Category> {
        val q = query.lowercase().trim()
        if (q.isEmpty()) return CATEGORIES
        val words = q.split(Regex("\\s+")).filter { it.isNotEmpty() }
        return CATEGORIES.filter { c ->
            val hay = (c.title + " " + c.keywords + " " + c.id).lowercase()
            words.all { hay.contains(it) }
        }
    }

    fun byId(id: String): Category? = CATEGORIES.firstOrNull { it.id == id }
}

// ---------- Popup typing / IME position ----------
object ImeMath {
    /** Patti keyboard ke upar: asal jagah + keyboard height. */
    fun targetY(baseY: Int, imeHeightPx: Int, thresholdPx: Int): Int =
        if (imeHeightPx > thresholdPx) baseY + imeHeightPx else baseY

    /** Chhoti tabdeeli par mat hilo — yahi jump/glitch ki jad thi. */
    fun shouldMove(currentY: Int, targetY: Int, minDeltaPx: Int): Boolean =
        kotlin.math.abs(targetY - currentY) > minDeltaPx

    fun keyboardVisible(imeHeightPx: Int, thresholdPx: Int): Boolean =
        imeHeightPx > thresholdPx
}

// ---------- Mic-off decouple + multi-task ----------
object ExecutionGuard {
    /**
     * Mic OFF ka matlab sirf sunna band. Chal raha hukum KABHI cancel
     * nahi, suna hua hukum dispatch hota hai. Execution mic lifecycle
     * se bilkul alag hai.
     */
    data class MicOff(val dispatchHeard: String?, val cancelRunning: Boolean)
    fun onMicOff(heardSoFar: String, running: Boolean): MicOff {
        val h = heardSoFar.trim()
        return MicOff(if (h.length >= 3) h else null, cancelRunning = false)
    }
}

object MultiTask {
    private val COMMAND_HINTS = listOf("kholo", "nikalo", "lagao",
        "karo", "chalao", "bhejo", "screenshot", "camera", "alarm",
        "torch", "photo", "pic", "open", "band", "batao", "upload",
        "post", "call", "timer", "reminder")

    fun looksLikeCommand(part: String): Boolean {
        val t = part.lowercase()
        return COMMAND_HINTS.any { t.contains(it) }
    }

    /**
     * Aik hukum me 2-6 kaam: comma/semicolon/aur/phir se alag.
     * Sirf tab split jab har hissa hukum jaisa lage — aam jumla
     * (comma wala sawal) nahi tootta.
     */
    fun split(raw: String): List<String> {
        val parts = raw.split(Regex(
            "\\s*(?:,|;|\\baur phir\\b|\\bphir\\b|\\baur\\b|\\band then\\b|\\band\\b)\\s*"))
            .map { it.trim().trim('.', ' ') }
            .filter { it.length >= 3 }
        if (parts.size !in 2..6) return listOf(raw.trim())
        if (!parts.all { looksLikeCommand(it) }) return listOf(raw.trim())
        return parts
    }

    data class StepResult(val task: String, val ok: Boolean,
                          val detail: String)

    /** Har kaam alag line: ho gaya / nahi hua + wajah. */
    fun report(results: List<StepResult>): String =
        results.mapIndexed { i, r ->
            "${i + 1}. ${if (r.ok) "✅" else "❌"} ${r.task} — ${r.detail}"
        }.joinToString("\n")

    /**
     * Sequence chalao: aik fail ho to wajah likho, baqi JAARI rakho.
     * runner null/exception de to woh step fail, rukna nahi.
     */
    fun runSequence(tasks: List<String>,
                    runner: (String) -> String?): List<StepResult> {
        val out = mutableListOf<StepResult>()
        for (task in tasks) {
            val r = try { runner(task) } catch (e: Exception) {
                "masla aya (${e.javaClass.simpleName})"
            }
            if (r.isNullOrBlank() || r.startsWith("❌"))
                out.add(StepResult(task, false,
                    r?.removePrefix("❌")?.trim()?.ifBlank {
                        "ye kaam instant nahi ho saka" }
                        ?: "ye kaam instant nahi ho saka — " +
                            "alag se hukum do to online dimaag se karoon ga"))
            else out.add(StepResult(task, true, r))
        }
        return out
    }
}

object RelativeAlarm {
    private val NUMBERS = mapOf("aik" to 1, "ek" to 1, "do" to 2,
        "teen" to 3, "char" to 4, "paanch" to 5, "panch" to 5,
        "chhe" to 6, "saat" to 7, "aath" to 8, "nau" to 9,
        "das" to 10, "pandrah" to 15, "bees" to 20, "tees" to 30,
        "aadha" to -1)

    /**
     * "2 ghante ka alarm" / "30 minute baad alarm" / "do ghante" ->
     * kul minutes. Alarm lafz lazmi; warna null.
     */
    fun parseMinutes(raw: String): Int? {
        val t = " " + raw.lowercase().trim() + " "
        if (!t.contains("alarm")) return null
        var total = 0
        val hourRe = Regex("(\\d+|aik|ek|do|teen|char|paanch|panch|chhe|saat|aath|nau|das)\\s*(ghante|ghanta|ghantay|hour|hours|hr)\\b")
        val minRe = Regex("(\\d+|aik|ek|do|teen|char|paanch|panch|chhe|saat|aath|nau|das|pandrah|bees|tees)\\s*(minute|minutes|min)\\b")
        hourRe.find(t)?.let {
            val n = it.groupValues[1].toIntOrNull()
                ?: NUMBERS[it.groupValues[1]] ?: 0
            total += n * 60
        }
        minRe.find(t)?.let {
            val n = it.groupValues[1].toIntOrNull()
                ?: NUMBERS[it.groupValues[1]] ?: 0
            total += n
        }
        if (total == 0 && t.contains("aadha ghanta")) total = 30
        return if (total > 0) total else null
    }

    /** Ab se minutes baad ka hour/minute (24h). */
    fun targetHourMinute(nowHour: Int, nowMinute: Int,
                         addMinutes: Int): Pair<Int, Int> {
        val total = (nowHour * 60 + nowMinute + addMinutes) % (24 * 60)
        return (total / 60) to (total % 60)
    }
}
