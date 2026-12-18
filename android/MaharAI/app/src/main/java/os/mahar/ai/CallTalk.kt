package os.mahar.ai

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper

/**
 * CALL TALK FIX (v2.4) — Rehan report: "call pick kar raha hai,
 * baat nahi kar raha shayad". Wajahen jo code me mili:
 * 1) Greeting online Edge TTS se jati thi — synthesis ki dair me
 *    caller ko khamoshi, aur USAGE_ASSISTANT awaaz call/speaker
 *    route par hamesha nahi jati.
 * 2) Speaker on kar ke verify nahi hota tha, volume stream chhota
 *    reh sakta tha, audio focus manga hi nahi jata tha.
 * 3) Bolna fail ho to khamoshi — na wajah, na retry, na status.
 * Fix: offline TTS pehle (Voice.speakForCall, VOICE_COMMUNICATION),
 * speaker+volume+focus verify, greeting aik retry, har halat live
 * status + notification + log, fail par wajah saaf.
 * Sach: Android call-audio pabandi ki wajah se caller tak awaaz
 * har phone par guarantee nahi — is liye status/report lazmi hai.
 */
object CallTalk {
    @Volatile var liveStatus: String = ""
    @Volatile var statusListener: ((String) -> Unit)? = null

    fun setStatus(ctx: Context, route: String, status: String) {
        liveStatus = status
        try { statusListener?.invoke(status) } catch (e: Exception) { }
        AgentState.updateStatus(status)
        CallDiag.log(ctx, route, status)
    }

    private var savedMusicVol = -1
    private var savedCallVol = -1
    private var focusReq: AudioFocusRequest? = null

    /** Speaker + volume + focus tayyar karo. Return halat ki line. */
    fun prepare(ctx: Context, route: String): String {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        try {
            if (savedMusicVol < 0)
                savedMusicVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (savedCallVol < 0)
                savedCallVol = am.getStreamVolume(AudioManager.STREAM_VOICE_CALL)
            am.setStreamVolume(AudioManager.STREAM_VOICE_CALL,
                am.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL), 0)
            am.setStreamVolume(AudioManager.STREAM_MUSIC,
                am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0)
        } catch (e: Exception) { }
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                val req = AudioFocusRequest.Builder(
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build())
                    .build()
                focusReq = req
                am.requestAudioFocus(req)
            }
        } catch (e: Exception) { }
        var speaker = false
        repeat(3) {
            try {
                @Suppress("DEPRECATION") am.isSpeakerphoneOn = true
            } catch (e: Exception) { }
            speaker = try {
                @Suppress("DEPRECATION") am.isSpeakerphoneOn
            } catch (e: Exception) { false }
            if (speaker) return@repeat
            try { Thread.sleep(250) } catch (e: Exception) { }
        }
        val line = if (speaker)
            "🔊 Speaker ON verify ho gaya, volume full — bolne ke liye tayyar"
        else
            "⚠️ Speaker ON verify nahi hua — awaaz earpiece se ja sakti hai, " +
            "caller ko shayad na sunay. Phone speaker ke qareeb rakho."
        setStatus(ctx, route, line)
        return line
    }

    /** Purana interface — SIM fallback + WhatsApp (ab fix wala rasta). */
    fun speakFn(ctx: Context): (String, () -> Unit) -> Unit =
        { text, done -> speakOnCall(ctx, "CALL", text,
            isGreeting = text.contains("assistant")) { done() } }

    fun listenFn(ctx: Context): ((String?) -> Unit) -> Unit =
        { callback ->
            setStatus(ctx, "CALL", "👂 Sun raha hoon…")
            Handler(Looper.getMainLooper()).post {
                Voice.listenOnce(ctx,
                    onState = { state ->
                        if (state.startsWith("error")) callback(null)
                    },
                    onResult = { callback(it) },
                    onPartial = { partial ->
                        // Barge-in: caller bole ya "ruko" kahe to main
                        // foran chup — apni awaaz ki echo par nahi rukta
                        if (Voice.isSpeaking() &&
                            (Voice.isStopCommand(partial) ||
                                (partial.length > 3 &&
                                    !Voice.isEcho(partial,
                                        Voice.currentSpokenText()))))
                            Voice.stopSpeaking()
                    })
            }
        }

    fun speaker(ctx: Context, on: Boolean) {
        if (on) prepare(ctx, "CALL") else release(ctx)
    }

    fun release(ctx: Context) {
        try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            @Suppress("DEPRECATION") am.isSpeakerphoneOn = false
            if (savedMusicVol >= 0) am.setStreamVolume(
                AudioManager.STREAM_MUSIC, savedMusicVol, 0)
            if (savedCallVol >= 0) am.setStreamVolume(
                AudioManager.STREAM_VOICE_CALL, savedCallVol, 0)
            if (Build.VERSION.SDK_INT >= 26) focusReq?.let {
                am.abandonAudioFocusRequest(it)
            }
        } catch (e: Exception) { }
        savedMusicVol = -1; savedCallVol = -1; focusReq = null
        liveStatus = ""
    }

    /**
     * Call par bolo: status -> speakForCall -> fail ho to aik retry ->
     * phir bhi fail to wajah notification+log, khamoshi kabhi nahi.
     */
    fun speakOnCall(ctx: Context, route: String, text: String,
                    isGreeting: Boolean = false, done: () -> Unit) {
        setStatus(ctx, route,
            if (isGreeting) "📞 Call utha li — greeting bol raha hoon…"
            else "🗣️ Bol raha hoon…")
        Voice.speakForCall(ctx, text) { ok, why ->
            if (ok) {
                setStatus(ctx, route, "👂 Sun raha hoon — caller ki baari")
                done()
            } else {
                setStatus(ctx, route,
                    "⚠️ Bolna fail hua ($why) — dobara try kar raha hoon…")
                Handler(Looper.getMainLooper()).postDelayed({
                    Voice.speakForCall(ctx, text) { ok2, why2 ->
                        if (ok2) {
                            setStatus(ctx, route,
                                "👂 Sun raha hoon — caller ki baari")
                        } else {
                            val reason = "Call par awaaz nahi gayi: $why2. " +
                                "Speaker/volume/TTS check karo (Setup check), " +
                                "ya khud baat kar lo."
                            setStatus(ctx, route, "❌ $reason")
                            CallMode.notify(ctx,
                                "📞 Call Mode: awaaz nahi gayi", reason,
                                urgent = true)
                        }
                        done()
                    }
                }, 600)
            }
        }
    }
}
