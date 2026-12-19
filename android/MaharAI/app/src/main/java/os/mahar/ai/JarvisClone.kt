package os.mahar.ai

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.provider.Settings
import android.view.KeyEvent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * JARVIS CLONE (v2.4) — GitHub Jarvis repos ke IDEAS, code copy nahi
 * (AnaaySampat/jarvis MIT, patil-shubham-dev/Jarvis-Ai MIT patterns;
 * GPL/CC repos ka code bilkul copy nahi kiya).
 * Control 4 layer: instant local -> harness numbered -> planner
 * limits -> safety gate. Lehja: calm, short, result-first.
 */
object JarvisClone {

    // ---------- Planner limits (pure) ----------
    const val MAX_STEPS = 15
    const val MAX_RETRY_SAME = 2
    const val NO_PROGRESS_MS = 120_000L

    fun plannerStopReason(steps: Int, sameRetry: Int,
                          lastProgressMs: Long, nowMs: Long): String? = when {
        steps >= MAX_STEPS ->
            "15 steps poore ho gaye, kaam abhi pura nahi hua — " +
            "yahan ruk raha hoon taake galat jagah na jaon. Batao aage kya karoon?"
        sameRetry > MAX_RETRY_SAME ->
            "Wahi qadam 2 dafa fail ho gaya — ruk raha hoon, wajah screen par hai."
        nowMs - lastProgressMs > NO_PROGRESS_MS ->
            "2 minute se aage nahi badha — ruk kar wajah bata raha hoon, andha try nahi karoon ga."
        else -> null
    }

    // ---------- Sensitive screen gate (pure) ----------
    private val SENSITIVE = listOf("password", "pin code", "enter pin",
        "otp", "one-time", "card number", "cvv", "bank account",
        "easypaisa pin", "jazzcash pin", "mpin", "secret code")
    fun isSensitiveScreen(screenText: String): Boolean {
        val t = screenText.lowercase()
        return SENSITIVE.any { t.contains(it) }
    }
    const val SENSITIVE_MSG =
        "🔒 Ye password/PIN/OTP wali screen hai — yahan main ruk gaya hoon. " +
        "Ye hissa tum khud likho, phir mujhe wapas de do."

    // ---------- Multi-command ek saans (pure) ----------
    fun splitCommands(raw: String): List<String> = MultiTask.split(raw)

    // ---------- Contact nickname/typo match (pure) ----------
    fun levenshtein(a: String, b: String): Int {
        val dp = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) dp[i][0] = i
        for (j in 0..b.length) dp[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) {
            dp[i][j] = minOf(dp[i - 1][j] + 1, dp[i][j - 1] + 1,
                dp[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        }
        return dp[a.length][b.length]
    }

    /** Return: (best name or null, ambiguous names). Shak = ek sawal. */
    fun matchContact(query: String, names: List<String>):
            Pair<String?, List<String>> {
        val q = query.lowercase().trim()
        if (q.isBlank() || names.isEmpty()) return null to emptyList()
        val exact = names.filter { it.lowercase() == q }
        if (exact.size == 1) return exact[0] to emptyList()
        if (exact.size > 1) return null to exact
        val scored = names.map { name ->
            val n = name.lowercase()
            val score = when {
                n.startsWith(q) || q.startsWith(n) -> 0
                n.split(" ").any { it.startsWith(q) } -> 1
                else -> levenshtein(q, n)
            }
            name to score
        }.sortedBy { it.second }
        val best = scored.first()
        if (best.second > 2) return null to emptyList()
        val ties = scored.filter { it.second == best.second }.map { it.first }
        return if (ties.size == 1) best.first to emptyList()
               else null to ties
    }

    // ---------- Personality / lehja ----------
    private fun sp(ctx: Context) =
        ctx.getSharedPreferences("mahar_jarvis_clone", Context.MODE_PRIVATE)
    fun personality(ctx: Context): String =
        sp(ctx).getString("personality", "brief_classic") ?: "brief_classic"
    fun setPersonality(ctx: Context, v: String) {
        sp(ctx).edit().putString("personality", v).apply()
    }
    fun isEnglish(text: String): Boolean {
        val t = " ${text.lowercase()} "
        val urdu = listOf(" karo", " hai", " mujhe", " batao", " kholo",
            " bhejo", " nahi", " kya ", " mera ", " lagao")
        return urdu.none { t.contains(it) } &&
            listOf(" please", " open", " turn", " set ", " what", " play")
                .any { t.contains(it) }
    }
    /** Result-first short lehja. Detail screen par rehti hai. */
    fun lehja(ctx: Context, result: String, english: Boolean = false): String {
        val name = Prefs.userName(ctx).ifBlank { "Rehan" }
        return when (personality(ctx)) {
            "friendly" -> if (english) "Done, $name! $result"
                          else "Ho gaya $name ✔ $result"
            "coach" -> if (english) "Done. Next step is yours, $name. $result"
                       else "Ho gaya. Agla qadam tumhara, $name. $result"
            else -> if (english) "Done, $name. $result"
                    else "Ho gaya $name ✔ $result"
        }
    }

    // ---------- Learned phrasings: 2 dafa apne alfaaz = seekh liya ----------
    fun notePhrase(ctx: Context, phrase: String, actionKey: String): Boolean {
        val key = "phrase_" + phrase.lowercase().trim().take(60)
        val count = sp(ctx).getInt(key, 0) + 1
        sp(ctx).edit().putInt(key, count)
            .putString("action_" + key, actionKey).apply()
        return count >= 2
    }
    fun learnedAction(ctx: Context, phrase: String): String? {
        val key = "phrase_" + phrase.lowercase().trim().take(60)
        return if (sp(ctx).getInt(key, 0) >= 2)
            sp(ctx).getString("action_" + key, null) else null
    }

    // ---------- Specialist agents (naam routing) ----------
    fun specialistFor(text: String): String {
        val t = text.lowercase()
        return when {
            listOf("search", "research", "khabar", "rate", "price")
                .any { t.contains(it) } -> "Research"
            listOf("whatsapp", "call", "message", "facebook", "youtube",
                "instagram", "tiktok").any { t.contains(it) } -> "Phone"
            listOf("file", "document", "pdf", "photo", "video folder")
                .any { t.contains(it) } -> "Files"
            listOf("alarm", "reminder", "timer", "routine", "calendar")
                .any { t.contains(it) } -> "Scheduler"
            listOf("caption", "title", "seo", "post likho", "script")
                .any { t.contains(it) } -> "Content"
            else -> "Mahar"
        }
    }

    // ---------- Instant local commands (bina internet/AI key) ----------
    fun handleInstant(ctx: Context, raw: String): String? {
        if (!FeatureToggles.isOn(ctx, "jarvis")) return null
        val t = raw.lowercase().trim()
        val en = isEnglish(raw)
        fun done(ur: String, eng: String) = lehja(ctx, if (en) eng else ur, en)
        return when {
            t.contains("screenshot") -> {
                val svc = MaharAccessibilityService.instance
                if (svc == null)
                    "❌ Screenshot ke liye App Control (Accessibility) " +
                        "ON karo — Settings > Accessibility > Mahar AI."
                else svc.saveScreenshot(ctx)
            }
            t.contains("camera") &&
                (t.contains("pic") || t.contains("photo") ||
                 t.contains("tasveer") || t.contains("nikalo")) ->
                cameraPhoto(ctx)
            t.contains("camera") && t.contains("kholo") ->
                openKnownApp(ctx, "camera") ?: cameraPhoto(ctx)
            (t.contains("kholo") || t.endsWith(" open") ||
                t.startsWith("open ")) ->
                openAppFromCommand(ctx, t)
            t.contains("volume") && (t.contains("barhao") || t.contains("up") ||
                t.contains("zyada") || t.contains("tez")) ->
                adjustVolume(ctx, 2)?.let { done("Volume barha diya, ab $it%.",
                    "Volume up, now $it%.") }
            t.contains("volume") && (t.contains("kam") || t.contains("down") ||
                t.contains("halka")) ->
                adjustVolume(ctx, -2)?.let { done("Volume kam kar diya, ab $it%.",
                    "Volume down, now $it%.") }
            t.contains("mute") || t.contains("awaaz band") ->
                adjustVolume(ctx, -100)?.let { done("Awaaz band kar di.",
                    "Muted.") }
            t.contains("brightness") && (t.contains("barhao") ||
                t.contains("up") || t.contains("zyada")) ->
                adjustBrightness(ctx, 40)
            t.contains("brightness") && (t.contains("kam") ||
                t.contains("down")) -> adjustBrightness(ctx, -40)
            (t.contains("music") || t.contains("gana") || t.contains("song")) &&
                (t.contains("pause") || t.contains("roko") ||
                 t.contains("band")) ->
                mediaKey(ctx, KeyEvent.KEYCODE_MEDIA_PAUSE)
                    .let { done("Music rok diya.", "Music paused.") }
            (t.contains("music") || t.contains("gana") || t.contains("song")) &&
                (t.contains("play") || t.contains("chalao") ||
                 t.contains("shuru")) ->
                mediaKey(ctx, KeyEvent.KEYCODE_MEDIA_PLAY)
                    .let { done("Music chala diya.", "Music playing.") }
            t.contains("next song") || t.contains("agla gana") ->
                mediaKey(ctx, KeyEvent.KEYCODE_MEDIA_NEXT)
                    .let { done("Agla gana laga diya.", "Next track.") }
            t in setOf("date batao", "aaj ki date", "tariq batao",
                "what is the date", "date") ->
                done("Aaj " + SimpleDateFormat("EEEE, d MMMM yyyy",
                    Locale.ENGLISH).format(Date()) + " hai.",
                    "Today is " + SimpleDateFormat("EEEE, d MMMM yyyy",
                        Locale.ENGLISH).format(Date()) + ".")
            t.contains("personality") && t.contains("friendly") -> {
                setPersonality(ctx, "friendly")
                done("Lehja Friendly kar diya.", "Personality set to Friendly.")
            }
            t.contains("personality") && t.contains("coach") -> {
                setPersonality(ctx, "coach")
                done("Lehja Coach kar diya.", "Personality set to Coach.")
            }
            t.contains("personality") -> {
                setPersonality(ctx, "brief_classic")
                done("Lehja Brief+Classic kar diya.",
                    "Personality set to Brief+Classic.")
            }
            t.contains("presence") && (t.contains("on") ||
                t.contains("chalao")) -> Presence.setEnabled(ctx, true)
            t.contains("presence") && (t.contains("off") ||
                t.contains("band")) -> Presence.setEnabled(ctx, false)
            t.contains("setup check") || t.contains("setup checker") ->
                CallDiag.summaryText(ctx)
            else -> null
        }
    }

    private fun cameraPhoto(ctx: Context): String {
        return try {
            val i = Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
            Thread.sleep(1800)
            val svc = MaharAccessibilityService.instance
            val tapped = svc?.let {
                listOf("Shutter", "Capture", "Take photo", "Photo")
                    .any { label -> it.tapTextVerified(label) == "ok" }
            } ?: false
            if (tapped) "📷 Camera khola aur pic nikal li."
            else "📷 Camera khol diya — shutter tum dabao " +
                "(auto shutter is phone par nahi mila)."
        } catch (e: Exception) {
            "❌ Camera nahi khula (${e.javaClass.simpleName})."
        }
    }

    private fun openKnownApp(ctx: Context, name: String): String? {
        val pkg = AppMastery.knownPackage(name) ?: return null
        val launch = ctx.packageManager.getLaunchIntentForPackage(pkg)
            ?: return "❌ $name app install nahi hai."
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            ctx.startActivity(launch)
            Thread.sleep(900)
            "📱 $name khol diya."
        } catch (e: Exception) {
            "❌ $name nahi khula (${e.javaClass.simpleName})."
        }
    }

    private fun openAppFromCommand(ctx: Context, t: String): String? {
        val name = t.removeSuffix("kholo").removePrefix("open ")
            .removeSuffix(" open").trim()
            .removeSuffix("app").trim()
        if (name.isBlank()) return null
        return openKnownApp(ctx, name)
    }

    private fun adjustVolume(ctx: Context, deltaSteps: Int): Int? = try {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val next = (cur + deltaSteps).coerceIn(0, max)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, next,
            AudioManager.FLAG_SHOW_UI)
        (next * 100 / max.coerceAtLeast(1))
    } catch (e: Exception) { null }

    private fun adjustBrightness(ctx: Context, delta: Int): String {
        if (!Settings.System.canWrite(ctx)) {
            return "Brightness ke liye aik ijazat chahiye — Settings > " +
                "Mahar AI > Modify system settings ON karo, phir kaho."
        }
        return try {
            val cur = Settings.System.getInt(ctx.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS, 128)
            val next = (cur + delta).coerceIn(10, 255)
            Settings.System.putInt(ctx.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(ctx.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS, next)
            lehja(ctx, "Brightness ${next * 100 / 255}% kar di.")
        } catch (e: Exception) {
            "Brightness nahi badli (${e.javaClass.simpleName})."
        }
    }

    private fun mediaKey(ctx: Context, code: Int) {
        try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        } catch (e: Exception) { }
    }

    /** Locked phone: wake + unlock kaho, khud unlock kabhi nahi. */
    fun lockedMessage(): String =
        "🔒 Phone locked hai — main screen jaga sakta hoon, unlock tum " +
        "khud karo (PIN/fingerprint tumhara hai), phir hukum do."
}
