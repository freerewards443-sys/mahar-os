package os.mahar.ai

import android.content.Context

/**
 * 🔴 LIVE SESSION (v2.7) — Joyride (github.com/fundotinc/joyride, MIT)
 * ki TECHNIQUES se mutasir, code copy nahi, apna likha hai: foreground
 * session service, screen+mic live, QS tile, widget, auto session end,
 * tap-to-stop notification, screen-off par end, single-source status,
 * generation guard, end-reason pill.
 *
 * Honest label: Ye Joyride/Skydive nahi, Mahar AI ka apna Live Session
 * hai, tumhari apni API key se chalta hai. ChatGPT Pro/Skydive access
 * is app ke paas nahi hai.
 *
 * Ye file PURE logic hai (unit-testable) + prefs + single-source status.
 * Asal service LiveSessionService.kt me hai.
 */

enum class LiveState { IDLE, LISTENING, WORKING, PAUSED_SENSITIVE, ENDED }

enum class LiveEndReason {
    USER_TAP, USER_VOICE, AUTO_TIMEOUT, SCREEN_OFF, FEATURE_OFF,
    MIC_PERMISSION, ERROR
}

object LiveSession {
    val DURATIONS_MIN = listOf(5, 10, 20, 30)
    const val DEFAULT_DURATION_MIN = 10

    const val HONEST_LABEL =
        "Ye Joyride/Skydive nahi, Mahar AI ka apna Live Session hai, " +
        "tumhari apni API key se chalta hai."
    const val CREDIT =
        "Live Session techniques Joyride (fundotinc, MIT) se mutasir — " +
        "code copy nahi, apna likha hai."
    const val PRIVACY =
        "🔒 Privacy: screen ka text sirf tumhare apne AI provider ko " +
        "jata hai (jo key tum ne lagayi hai), kisi aur ko nahi. " +
        "Password/PIN/OTP/banking screen par session khud ruk jata hai " +
        "— sunna band, screen parhna band; sirf ye check hota hai ke " +
        "sensitive screen gayi ya nahi (text save/bheja nahi jata). " +
        "Band karna hamesha aik tap hai: pill, notification, tile ya " +
        "widget — jo samne ho."

    // ---------- Duration ----------
    /** Koi bhi number qareeb tareen allowed duration par clamp. */
    fun normalizeDuration(min: Int): Int =
        DURATIONS_MIN.minByOrNull { kotlin.math.abs(it - min) }
            ?: DEFAULT_DURATION_MIN

    /** "10 minute" / "20 min" / "aadha ghanta" -> allowed duration. */
    fun parseDuration(raw: String): Int? {
        val t = raw.lowercase()
        if (t.contains("aadha ghanta") || t.contains("half hour")) return 30
        val m = Regex("(\\d+)\\s*(minute|minutes|min|ghanta|ghante|hour)")
            .find(t) ?: return null
        var n = m.groupValues[1].toIntOrNull() ?: return null
        if (m.groupValues[2].startsWith("ghant") ||
            m.groupValues[2] == "hour") n *= 60
        return normalizeDuration(n)
    }

    // ---------- Time ----------
    fun formatClock(ms: Long): String {
        val totalSec = (ms.coerceAtLeast(0) + 999) / 1000
        val m = totalSec / 60
        val s = totalSec % 60
        return "%d:%02d".format(m, s)
    }

    fun remainingMs(startAtMs: Long, durationMin: Int, nowMs: Long): Long =
        (startAtMs + durationMin * 60_000L - nowMs).coerceAtLeast(0)

    fun elapsedMs(startAtMs: Long, nowMs: Long): Long =
        (nowMs - startAtMs).coerceAtLeast(0)

    /** Auto-stop ON ho aur waqt poora ho jaye to session band. */
    fun shouldAutoStop(startAtMs: Long, durationMin: Int, nowMs: Long,
                       autoStopOn: Boolean): Boolean =
        autoStopOn && startAtMs > 0 &&
            remainingMs(startAtMs, durationMin, nowMs) <= 0L

    // ---------- State machine ----------
    enum class Event {
        START, COMMAND_SENT, WORK_DONE, SENSITIVE_ON, SENSITIVE_OFF, END
    }

    fun transition(current: LiveState, event: Event): LiveState = when {
        event == Event.END ->
            if (current == LiveState.IDLE) LiveState.IDLE else LiveState.ENDED
        current == LiveState.IDLE && event == Event.START ->
            LiveState.LISTENING
        current == LiveState.ENDED && event == Event.START ->
            LiveState.LISTENING
        current == LiveState.LISTENING && event == Event.COMMAND_SENT ->
            LiveState.WORKING
        current == LiveState.WORKING && event == Event.WORK_DONE ->
            LiveState.LISTENING
        (current == LiveState.LISTENING || current == LiveState.WORKING) &&
            event == Event.SENSITIVE_ON -> LiveState.PAUSED_SENSITIVE
        current == LiveState.PAUSED_SENSITIVE &&
            event == Event.SENSITIVE_OFF -> LiveState.LISTENING
        else -> current
    }

    fun isActive(state: LiveState): Boolean =
        state == LiveState.LISTENING || state == LiveState.WORKING ||
            state == LiveState.PAUSED_SENSITIVE

    // ---------- Sensitive pause ----------
    /**
     * Sensitive screen (JarvisClone gate) + pause setting ON = ruk jao.
     * Apni app ki screen par pause nahi (settings me lafz "password"
     * likha ho sakta hai, wo asal password screen nahi).
     */
    fun shouldPause(screenText: String, pauseEnabled: Boolean,
                    currentPackage: String, ownPackage: String): Boolean =
        pauseEnabled && currentPackage != ownPackage &&
            JarvisClone.isSensitiveScreen(screenText)

    // ---------- Generation guard ----------
    /**
     * Screen signature: app package + sensitive flag. Text ka hash nahi
     * lete — video title/clock badalne se har hukum cancel ho jata.
     * App badle ya sensitive screen aye to generation++ aur purani
     * generation ka hukum reject (purana input cancel).
     */
    fun screenSignature(pkg: String, screenText: String): String =
        pkg + "|" + if (JarvisClone.isSensitiveScreen(screenText)) "S" else "N"

    class GenerationGuard {
        var generation: Long = 0
            private set
        private var signature: String = ""

        /** Nayi signature dekho; badli ho to generation++ aur true. */
        @Synchronized
        fun observe(sig: String): Boolean {
            if (sig == signature) return false
            signature = sig
            generation++
            return true
        }

        @Synchronized fun stamp(): Long = generation

        /** Hukum sirf tab qabool jab generation wahi ho jo sunte waqt thi. */
        @Synchronized
        fun accept(stampedGeneration: Long): Boolean =
            stampedGeneration == generation

        @Synchronized
        fun reset(sig: String) {
            signature = sig
            generation++
        }
    }

    // ---------- Voice hukum pehchan ----------
    private fun hasLiveWord(t: String): Boolean =
        t.contains("live") || t.contains("session")

    /** "live session shuru karo" / "live chalao" — aam "video chalao" nahi. */
    fun isStartCommand(raw: String): Boolean {
        val t = raw.lowercase().trim()
        if (!hasLiveWord(t)) return false
        return listOf("shuru", "start", "chalao", "chala do", "on karo",
            "on kar do", "lagao").any { t.contains(it) }
    }

    /** "session band karo" / "live band" — "video band karo" nahi. */
    fun isStopCommand(raw: String): Boolean {
        val t = raw.lowercase().trim()
        if (!hasLiveWord(t)) return false
        return listOf("band", "khatam", "roko", "rok do", "stop",
            "off karo", "off kar do", "bas karo").any { t.contains(it) }
    }

    // ---------- End reason + summary ----------
    fun endReasonText(reason: LiveEndReason): String = when (reason) {
        LiveEndReason.USER_TAP -> "tum ne band kiya"
        LiveEndReason.USER_VOICE -> "tumhare kehne par band kiya"
        LiveEndReason.AUTO_TIMEOUT -> "waqt poora ho gaya (auto band)"
        LiveEndReason.SCREEN_OFF -> "screen band ho gayi, is liye band"
        LiveEndReason.FEATURE_OFF -> "feature OFF kar diya gaya"
        LiveEndReason.MIC_PERMISSION -> "microphone permission nahi mili"
        LiveEndReason.ERROR -> "masla aya, mehfooz tareeqay se band"
    }

    fun summary(commands: Int, elapsedMs: Long,
                reason: LiveEndReason): String =
        "🔴 Live Session khatam — $commands hukum, " +
            "${formatClock(elapsedMs)} der chala. " +
            "Wajah: ${endReasonText(reason)}."

    fun pillText(state: LiveState, remainingMs: Long,
                 partial: String = "", actionLine: String = ""): String {
        if (actionLine.isNotBlank())
            return "🔴 LIVE ${formatClock(remainingMs)} $actionLine"
        return when (state) {
        LiveState.PAUSED_SENSITIVE -> "🔒 Ruka hua — sensitive screen"
        LiveState.WORKING -> "🔴 LIVE ${formatClock(remainingMs)} ⏳ kaam…"
        LiveState.LISTENING ->
            if (partial.isNotBlank())
                "🔴 LIVE ${formatClock(remainingMs)} 🎙️ $partial"
            else "🔴 LIVE ${formatClock(remainingMs)} ⏹"
        LiveState.ENDED -> "⚪ Live Session khatam"
        LiveState.IDLE -> "⚪ Live Session band hai"
        }
    }
}

/** Live Session settings — session khud default OFF, feature default ON. */
object LiveSessionPrefs {
    private fun sp(ctx: Context) =
        ctx.getSharedPreferences("mahar_live_session", Context.MODE_PRIVATE)

    fun durationMin(ctx: Context): Int = LiveSession.normalizeDuration(
        sp(ctx).getInt("duration_min", LiveSession.DEFAULT_DURATION_MIN))
    fun setDurationMin(ctx: Context, min: Int) {
        sp(ctx).edit().putInt("duration_min",
            LiveSession.normalizeDuration(min)).apply()
    }
    fun autoStop(ctx: Context): Boolean =
        sp(ctx).getBoolean("auto_stop", true)
    fun setAutoStop(ctx: Context, on: Boolean) {
        sp(ctx).edit().putBoolean("auto_stop", on).apply()
    }
    fun sensitivePause(ctx: Context): Boolean =
        sp(ctx).getBoolean("sensitive_pause", true)
    fun setSensitivePause(ctx: Context, on: Boolean) {
        sp(ctx).edit().putBoolean("sensitive_pause", on).apply()
    }
    fun lastSummary(ctx: Context): String =
        sp(ctx).getString("last_summary", "") ?: ""
    fun setLastSummary(ctx: Context, s: String) {
        sp(ctx).edit().putString("last_summary", s).apply()
    }
}

/**
 * Session status — SINGLE SOURCE OF TRUTH (AgentState jaisa pattern).
 * Service likhta hai; pill/notification/tile/widget/chip/settings sab
 * yahin se parhte hain, koi apni copy nahi rakhta.
 */
object LiveSessionStatus {
    data class Snapshot(
        val state: LiveState = LiveState.IDLE,
        val remainingMs: Long = 0,
        val partial: String = "",
        val commands: Int = 0,
        val endSummary: String = "",
        /** Pill par dikhne wali action/result/fail line. */
        val actionLine: String = ""
    )

    @Volatile private var snap = Snapshot()
    private val listeners =
        java.util.concurrent.CopyOnWriteArraySet<(Snapshot) -> Unit>()

    fun snapshot(): Snapshot = snap
    fun isActive(): Boolean = LiveSession.isActive(snap.state)

    fun addListener(l: (Snapshot) -> Unit) {
        listeners.add(l)
        try { l(snap) } catch (e: Exception) { }
    }
    fun removeListener(l: (Snapshot) -> Unit) { listeners.remove(l) }

    @Synchronized
    fun publish(next: Snapshot) {
        if (next == snap) return
        snap = next
        for (l in listeners) try { l(snap) } catch (e: Exception) { }
    }
}
