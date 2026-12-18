package ai.zee.assistant.ai

/**
 * ZEE offline-first command router.
 * Pure Kotlin (no Android imports) so it is unit-testable in CI.
 * Understands English + Roman Urdu mixed commands.
 */
enum class CommandKind {
    OPEN_APP, VOLUME_UP, VOLUME_DOWN, VOLUME_MUTE,
    TORCH_ON, TORCH_OFF, BATTERY, STORAGE, TIME, DATE,
    REMINDER, NAVIGATE, GAMING_ON, GAMING_OFF, DND_SETTINGS,
    WEB_SEARCH, HELP, GREETING, WHO_ARE_YOU, THANKS, STOP_SPEAKING,
    RECENT_VIDEOS, DOWNLOADS, UNKNOWN
}

data class ZeeCommand(val kind: CommandKind, val arg: String = "", val raw: String = "")

object CommandRouter {

    /** alias -> canonical app key (package resolution lives in DeviceControl) */
    val APP_ALIASES: Map<String, String> = mapOf(
        "youtube" to "youtube", "you tube" to "youtube",
        "capcut" to "capcut", "cap cut" to "capcut",
        "pubg" to "pubg", "pubg mobile" to "pubg", "bgmi" to "pubg",
        "whatsapp" to "whatsapp", "whats app" to "whatsapp",
        "facebook" to "facebook", "fb" to "facebook",
        "instagram" to "instagram", "insta" to "instagram",
        "tiktok" to "tiktok", "tik tok" to "tiktok",
        "pinterest" to "pinterest", "threads" to "threads",
        "telegram" to "telegram", "gmail" to "gmail", "email" to "gmail",
        "chrome" to "chrome", "browser" to "chrome",
        "play store" to "playstore", "playstore" to "playstore",
        "settings" to "settings", "setting" to "settings",
        "camera" to "camera", "gallery" to "gallery", "photos" to "gallery",
        "downloads" to "downloads", "download folder" to "downloads",
        "vn" to "vn", "vn editor" to "vn", "kinemaster" to "kinemaster",
        "maps" to "maps", "clock" to "clock", "calculator" to "calculator",
        "files" to "files", "file manager" to "files"
    )

    private val SCREENS = mapOf(
        "gaming" to "gaming", "game mode" to "gaming", "gaming assistant" to "gaming",
        "video studio" to "studio", "studio" to "studio",
        "social" to "social", "social media" to "social",
        "tasks" to "tasks", "task manager" to "tasks", "reminders" to "tasks",
        "file manager" to "files", "my files" to "files",
        "settings screen" to "settings", "zee settings" to "settings",
        "home" to "home", "dashboard" to "home"
    )

    fun normalize(input: String): String =
        input.lowercase()
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .removePrefix("hey zee ").removePrefix("zee ").removePrefix("ok zee ")
            .trim()

    fun parse(input: String): ZeeCommand {
        val t = normalize(input)
        if (t.isEmpty()) return ZeeCommand(CommandKind.UNKNOWN, raw = input)

        fun has(vararg phrases: String) = phrases.any { t.contains(it) }

        // Stop / barge-in
        if (has("stop", "ruk jao", "band karo bolna", "chup", "quiet") &&
            !has("gaming", "torch", "awaz", "volume", "music")
        ) return ZeeCommand(CommandKind.STOP_SPEAKING, raw = input)

        // Gaming mode on/off (before generic open)
        if (has("gaming mode", "game mode") && has("on", "activate", "start", "chalao", "lagao"))
            return ZeeCommand(CommandKind.GAMING_ON, raw = input)
        if (has("gaming mode", "game mode") && has("off", "stop", "band", "deactivate"))
            return ZeeCommand(CommandKind.GAMING_OFF, raw = input)

        // Navigation to ZEE sections
        if (has("video studio", "social media manager", "social manager", "task manager", "gaming assistant") ||
            (has("open", "kholo", "show", "dikhao", "go to") && SCREENS.keys.any { t.contains(it) } &&
                !APP_ALIASES.keys.any { t.contains(it) })
        ) {
            val screen = SCREENS.entries.firstOrNull { t.contains(it.key) }?.value
            if (screen != null) return ZeeCommand(CommandKind.NAVIGATE, screen, input)
        }

        // Reminder / task
        if (has("remind me", "reminder", "yaad dilao", "yaad dilana", "task banao", "task add", "add task")) {
            var text = t
            for (p in listOf("remind me to", "remind me", "reminder lagao", "reminder set karo",
                "reminder", "yaad dilao ke", "yaad dilao", "yaad dilana", "task banao", "task add karo",
                "add task", "please", "zee")) text = text.replace(p, " ")
            text = text.replace(Regex("\\s+"), " ").trim()
            return ZeeCommand(CommandKind.REMINDER, text.ifEmpty { "Reminder" }, input)
        }

        // Volume
        if (has("volume up", "awaz barhao", "awaz tez", "sound barhao", "volume barhao", "awaz zyada"))
            return ZeeCommand(CommandKind.VOLUME_UP, raw = input)
        if (has("volume down", "awaz kam", "sound kam", "volume kam", "awaz halki"))
            return ZeeCommand(CommandKind.VOLUME_DOWN, raw = input)
        if (has("mute", "awaz band", "sound band", "volume band", "silent karo"))
            return ZeeCommand(CommandKind.VOLUME_MUTE, raw = input)

        // Torch
        if (has("torch") && has("on", "jalao", "chalao", "lagao", "open"))
            return ZeeCommand(CommandKind.TORCH_ON, raw = input)
        if (has("torch") && has("off", "bujao", "band", "close"))
            return ZeeCommand(CommandKind.TORCH_OFF, raw = input)
        if (t == "torch") return ZeeCommand(CommandKind.TORCH_ON, raw = input)

        // Device info
        if (has("battery")) return ZeeCommand(CommandKind.BATTERY, raw = input)
        if (has("storage", "space kitni", "memory kitni", "free space"))
            return ZeeCommand(CommandKind.STORAGE, raw = input)
        if (has("time kya", "waqt", "what time", "time batao", "kitne baje", "current time"))
            return ZeeCommand(CommandKind.TIME, raw = input)
        if (has("date kya", "aaj ki date", "what date", "tarikh", "today date"))
            return ZeeCommand(CommandKind.DATE, raw = input)

        // DND
        if (has("do not disturb", "dnd")) return ZeeCommand(CommandKind.DND_SETTINGS, raw = input)

        // Recent videos / downloads
        if (has("recent video", "meri video", "latest video", "recent videos"))
            return ZeeCommand(CommandKind.RECENT_VIDEOS, raw = input)
        if (has("downloads folder", "download folder kholo"))
            return ZeeCommand(CommandKind.DOWNLOADS, raw = input)

        // Web search
        if (has("search karo", "search for", "google karo", "google par", "search")) {
            var q = t
            for (p in listOf("search karo", "search for", "google karo", "google par", "search", "please"))
                q = q.replace(p, " ")
            q = q.replace(Regex("\\s+"), " ").trim()
            if (q.isNotEmpty()) return ZeeCommand(CommandKind.WEB_SEARCH, q, input)
        }

        // Open app (longest alias first so "pubg mobile" beats "pubg")
        val openVerb = has("open", "kholo", "chalao", "launch", "start karo", "shuru karo")
        val alias = APP_ALIASES.keys.sortedByDescending { it.length }
            .firstOrNull { t == it || t.contains(it) }
        if (alias != null && (openVerb || t == alias || t.startsWith(alias))) {
            return ZeeCommand(CommandKind.OPEN_APP, APP_ALIASES[alias]!!, input)
        }

        // Social / help / identity / greeting
        if (has("help", "madad", "kya kar sakti", "kya kar sakte", "what can you do", "commands", "features"))
            return ZeeCommand(CommandKind.HELP, raw = input)
        if (has("who are you", "tum kon ho", "tum kaun ho", "apna naam", "your name"))
            return ZeeCommand(CommandKind.WHO_ARE_YOU, raw = input)
        if (has("thank", "shukriya", "shukria"))
            return ZeeCommand(CommandKind.THANKS, raw = input)
        if (has("hello", "hi zee", "salam", "assalam", "hey", "good morning", "good evening") && t.length < 30)
            return ZeeCommand(CommandKind.GREETING, raw = input)

        return ZeeCommand(CommandKind.UNKNOWN, t, input)
    }

    const val HELP_TEXT: String =
        "Main ye kar sakti hoon:\n" +
        "• Apps kholna — \"YouTube kholo\", \"CapCut open karo\", \"PUBG launch karo\"\n" +
        "• Awaz — \"awaz barhao\", \"awaz kam karo\", \"mute karo\"\n" +
        "• Torch — \"torch jalao\" / \"torch bujao\"\n" +
        "• Info — \"battery kitni hai\", \"storage\", \"time kya hai\"\n" +
        "• Reminder — \"yaad dilao video upload karna hai\"\n" +
        "• Gaming — \"gaming mode on karo\"\n" +
        "• Sections — \"video studio kholo\", \"social media\", \"tasks\"\n" +
        "• Search — \"search karo PUBG sensitivity\"\n" +
        "Online AI chat ke liye Settings mein apni Gemini/Groq/OpenRouter key add karein — bina key ke bhi ye sab offline chalta hai."
}
