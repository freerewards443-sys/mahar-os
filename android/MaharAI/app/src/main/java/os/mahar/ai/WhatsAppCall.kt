package os.mahar.ai

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper

/**
 * WHATSAPP CALL MODE (v1.9, BEST-EFFORT — imandari se label):
 * WhatsApp apni call par pabandi lagata hai; ye tareeqa notification
 * + Accessibility se Answer dabata hai, speaker ON kar ke wahi
 * conversational agent (fix sawal nahi, Uzma awaaz) baat karta hai,
 * aakhir me report save. Answer na mile/call fail ho to user ko
 * FORAN khabar — silent kabhi nahi. Har phone par chale, guarantee
 * nahi — phone test lazmi hai.
 */
object WhatsAppCall {

    @Volatile private var handling = false
    private val handler by lazy { Handler(Looper.getMainLooper()) }

    fun isWhatsApp(pkg: String): Boolean =
        pkg == "com.whatsapp" || pkg == "com.whatsapp.w4b"

    /** Notification incoming WhatsApp call ki hai? Pure — unit test. */
    fun looksLikeIncomingCall(title: String, text: String,
                              category: String?): Boolean {
        val t = (title + " " + text).lowercase()
        if (category == "call") return true
        return listOf("incoming voice call", "incoming video call",
            "incoming call", "voice call", "video call",
            "call kar raha", "call kar rahi").any { t.contains(it) } &&
            !t.contains("missed")
    }

    fun callerFrom(title: String, text: String): String =
        title.trim().ifBlank { text.trim() }.ifBlank { "WhatsApp caller" }
            .take(60)

    /** NotificationListener se bulaya jata hai. */
    fun onIncoming(ctx: Context, pkg: String, title: String,
                   text: String, category: String?) {
        if (!isWhatsApp(pkg)) return
        if (!looksLikeIncomingCall(title, text, category)) return
        if (!FeatureToggles.isOn(ctx, "whatsapp_call")) return
        if (!CallMode.enabled(ctx)) return
        if (handling || CallConversation.active) return
        handling = true
        val caller = callerFrom(title, text)
        CallMode.notify(ctx, "📞 WhatsApp call — $caller",
            "Call Mode ON hai, Mahar AI WhatsApp call uthane ki " +
                "koshish kar raha hai (best-effort). Khud uthana ho " +
                "to WhatsApp khol kar Answer dabao.")
        // Ring delay ke baad Answer dhoondo (numbered/check-then-act)
        handler.postDelayed({
            Thread { tryAnswer(ctx, caller) }.start()
        }, CallMode.ringDelaySec(ctx) * 1000L)
    }

    private fun fail(ctx: Context, caller: String, reason: String) {
        handling = false
        CallMode.notify(ctx, "⚠️ WhatsApp call nahi uthi — $caller",
            "$reason Khud call uthao ya wapas call karo. " +
                "(Best-effort feature hai, har phone par nahi chalta.)",
            urgent = true)
        Voice.speak(ctx, "WhatsApp call nahi uthi. $reason", force = true)
        ClaudeReport.noteStuck("WhatsApp call attend", reason)
    }

    private fun tryAnswer(ctx: Context, caller: String) {
        val svc = MaharAccessibilityService.instance
        if (svc == null) {
            fail(ctx, caller,
                "App Control (Accessibility) OFF hai, Answer nahi daba saka.")
            return
        }
        // Call screen khulne ka wait, phir numbered elements se Answer
        var answered = false
        for (attempt in 1..6) {
            val elements = svc.elements()
            val ans = elements.firstOrNull {
                val l = it.label.lowercase()
                l == "answer" || l.contains("answer") ||
                    l.contains("jawab dein") || l.contains("accept")
            }
            if (ans != null) {
                // Check-then-act: tapNumber live screen verify karta hai
                val abort = svc.tapNumber(ans.number)
                if (abort == null) { answered = true; break }
            }
            Thread.sleep(1500)
        }
        if (!answered) {
            fail(ctx, caller, "Answer wala button screen par nahi mila.")
            return
        }
        Thread.sleep(1200)
        // Speaker ON taake caller Uzma awaaz sune, mic caller ko sune
        try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE)
                as AudioManager
            @Suppress("DEPRECATION") am.isSpeakerphoneOn = true
        } catch (e: Exception) { }
        CallMode.notify(ctx, "📞 WhatsApp call par baat ho rahi hai",
            "$caller se Mahar AI baat kar raha hai. Khud baat karni " +
                "ho to Call Mode band karo.")
        CallConversation.run(ctx, "", caller,
            speak = { text, done ->
                Voice.speak(ctx, text, force = true)
                handler.postDelayed({
                    var waited = 0
                    val check = object : Runnable {
                        override fun run() {
                            waited += 400
                            if (!Voice.isSpeaking() || waited > 30000)
                                done()
                            else handler.postDelayed(this, 400)
                        }
                    }
                    handler.postDelayed(check, 600)
                }, 300)
            },
            listen = { callback ->
                handler.post {
                    Voice.listenOnce(ctx,
                        onState = { state ->
                            if (state.startsWith("error")) callback(null)
                        },
                        onResult = { callback(it) },
                        onPartial = { partial ->
                            if (partial.length > 3 && Voice.isSpeaking() &&
                                !Voice.isEcho(partial,
                                    Voice.currentSpokenText()))
                                Voice.stopSpeaking()
                        })
                }
            },
            hangUp = {
                handling = false
                // End call button numbered/check-then-act se dabao
                Thread {
                    try {
                        val s = MaharAccessibilityService.instance
                        val end = s?.elements()?.firstOrNull {
                            val l = it.label.lowercase()
                            l.contains("end call") || l == "end" ||
                                l.contains("call khatam")
                        }
                        if (s != null && end != null)
                            s.tapNumber(end.number)
                    } catch (e: Exception) { }
                    try {
                        val am = ctx.getSystemService(
                            Context.AUDIO_SERVICE) as AudioManager
                        @Suppress("DEPRECATION")
                        am.isSpeakerphoneOn = false
                    } catch (e: Exception) { }
                }.start()
            })
    }
}
