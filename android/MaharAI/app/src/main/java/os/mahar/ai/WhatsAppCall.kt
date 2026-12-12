package os.mahar.ai

import android.app.PendingIntent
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
                   text: String, category: String?,
                   answerIntent: PendingIntent? = null,
                   openIntent: PendingIntent? = null) {
        if (!isWhatsApp(pkg)) return
        if (!looksLikeIncomingCall(title, text, category)) return
        // v2.0: har gate ki wajah log + boli hui — khamoshi khatam
        CallDiag.log(ctx, "WhatsApp", "Incoming WhatsApp call detect hui.")
        if (!CallMode.enabled(ctx) ||
            !FeatureToggles.isOn(ctx, "call_mode")) {
            CallDiag.log(ctx, "WhatsApp",
                "Mode OFF tha, call aam tarah ayi.")
            return
        }
        if (!FeatureToggles.isOn(ctx, "whatsapp_call")) {
            CallDiag.explainMissed(ctx, "WhatsApp",
                "WhatsApp Call Mode toggle OFF hai — Setup check se ON karo.")
            return
        }
        if (handling || CallConversation.active) {
            CallDiag.log(ctx, "WhatsApp",
                "Pehle se aik call handle ho rahi hai, ye chhod di.")
            return
        }
        handling = true
        val caller = callerFrom(title, text)
        CallMode.notify(ctx, "📞 WhatsApp call — $caller",
            "Call Mode ON hai, Mahar AI WhatsApp call uthane ki " +
                "koshish kar raha hai (best-effort). Khud uthana ho " +
                "to WhatsApp khol kar Answer dabao.")
        // Ring delay ke baad Answer dhoondo (numbered/check-then-act)
        handler.postDelayed({
            Thread { tryAnswer(ctx, caller, answerIntent, openIntent) }
                .start()
        }, CallMode.ringDelaySec(ctx) * 1000L)
        // handling kabhi atak na jaye
        handler.postDelayed({ handling = false }, 180_000L)
    }

    private fun fail(ctx: Context, caller: String, reason: String) {
        handling = false
        CallDiag.explainMissed(ctx, "WhatsApp",
            "$reason Khud call uthao ya wapas call karo. " +
                "(Best-effort feature hai, har phone par nahi chalta.)")
    }

    private fun tryAnswer(ctx: Context, caller: String,
                          answerIntent: PendingIntent? = null,
                          openIntent: PendingIntent? = null) {
        // Pehla rasta: notification ka apna Answer action (sab se pakka)
        if (answerIntent != null) {
            try {
                answerIntent.send()
                Thread.sleep(2000)
                val svc0 = MaharAccessibilityService.instance
                val inCall = svc0?.elements()?.any {
                    val l = it.label.lowercase()
                    l.contains("end call") || l.contains("speaker") ||
                        l.contains("mute")
                } ?: false
                if (inCall || svc0 == null) {
                    CallDiag.log(ctx, "WhatsApp",
                        "Notification Answer action se call utha li.")
                    startTalk(ctx, caller)
                    return
                }
                CallDiag.log(ctx, "WhatsApp",
                    "Notification Answer se call nahi uthi, screen " +
                        "par Answer dhoond raha hoon.")
            } catch (e: Exception) {
                CallDiag.log(ctx, "WhatsApp",
                    "Notification Answer action fail: " +
                        e.javaClass.simpleName)
            }
        }
        // Call screen kholo taake Answer button screen par aye
        try { openIntent?.send() } catch (e: Exception) { }
        Thread.sleep(1200)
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
        CallDiag.log(ctx, "WhatsApp", "Screen se Answer daba diya.")
        startTalk(ctx, caller)
    }

    private fun startTalk(ctx: Context, caller: String) {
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
