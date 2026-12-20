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
    /** Aakhri bolna kamyab hua? Route fail par SMS fallback ke liye. */
    @Volatile var lastSpeakOk: Boolean = true
    /** Route ki asal halat: speaker/mic/mode/volume — status me dikhti hai. */
    @Volatile var routeState: String = ""
    @Volatile var routeOk: Boolean = false
    /** Barge-in: caller beech me bola, us ki baat yahan mehfooz —
     *  agla listen yahi pehle uthata hai, baat ghayab nahi hoti. */
    @Volatile var bargedText: String? = null
    private var cancelBargeWatch: (() -> Unit)? = null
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

    private var savedMode = -1
    private var savedMicMute: Boolean? = null

    /**
     * Speaker→mic route tayyar + VERIFY (v2.8 diagnose):
     * caller tak awaaz isi raste jati hai — TTS speaker se nikle,
     * mic pakde, call uplink caller tak le jaye. Is liye lazmi:
     * speakerphone ON verify, mic UNMUTE verify, MODE_IN_COMMUNICATION
     * (echo cancellation isi mode me sahi kaam karta hai — apni
     * awaaz hukum nahi banti, caller tak phir bhi jati hai), volume
     * max, audio focus. Har cheez routeState me saaf dikhti hai;
     * fail ho to wajah status me, khamoshi nahi.
     * Sach: Android call-audio pabandi — kuch phones par speaker ki
     * awaaz mic/uplink tak nahi jati, guarantee koi app nahi de sakti.
     */
    fun prepare(ctx: Context, route: String): String {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        try { Voice.initTts(ctx) } catch (e: Exception) { }
        try {
            if (savedMusicVol < 0)
                savedMusicVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (savedCallVol < 0)
                savedCallVol = am.getStreamVolume(AudioManager.STREAM_VOICE_CALL)
            if (savedMode < 0) savedMode = am.mode
            if (savedMicMute == null) savedMicMute = am.isMicrophoneMute
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            am.isMicrophoneMute = false
            am.setStreamVolume(AudioManager.STREAM_VOICE_CALL,
                am.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL), 0)
            am.setStreamVolume(AudioManager.STREAM_MUSIC,
                am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0)
        } catch (e: Exception) { }
        var focus = false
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
                focus = am.requestAudioFocus(req) ==
                    AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            } else {
                @Suppress("DEPRECATION")
                focus = am.requestAudioFocus(null,
                    AudioManager.STREAM_VOICE_CALL,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT) ==
                    AudioManager.AUDIOFOCUS_REQUEST_GRANTED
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
        val micMuted = try { am.isMicrophoneMute } catch (e: Exception) { true }
        val modeOk = try {
            am.mode == AudioManager.MODE_IN_COMMUNICATION
        } catch (e: Exception) { false }
        val callVol = try {
            "${am.getStreamVolume(AudioManager.STREAM_VOICE_CALL)}/" +
                "${am.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL)}"
        } catch (e: Exception) { "?" }
        routeOk = speaker && !micMuted
        routeState = "speaker " + (if (speaker) "ON ✅" else "ON nahi hua ❌") +
            " · mic " + (if (micMuted) "MUTE ❌" else "unmute ✅") +
            " · mode " + (if (modeOk) "communication ✅" else "aam ⚠️") +
            " · call volume $callVol" +
            " · focus " + (if (focus) "mila ✅" else "nahi mila ⚠️")
        val line = if (routeOk)
            "🔊 Route tayyar: $routeState — awaaz speaker→mic se caller tak jani chahiye"
        else
            "⚠️ Route masla: $routeState — caller ko awaaz shayad na jaye. " +
            "Phone speaker ke qareeb rakho, ya khud baat kar lo."
        setStatus(ctx, route, line)
        return line
    }

    /** Purana interface — SIM fallback + WhatsApp (ab fix wala rasta). */
    fun speakFn(ctx: Context): (String, () -> Unit) -> Unit =
        { text, done -> speakOnCall(ctx, "CALL", text,
            isGreeting = text.contains("assistant")) { done() } }

    fun listenFn(ctx: Context, route: String = "CALL"): ((String?) -> Unit) -> Unit =
        { callback ->
            val barged = bargedText
            if (!barged.isNullOrBlank()) {
                bargedText = null
                setStatus(ctx, route,
                    "👂 Caller beech me bola tha — wahi suna: $barged")
                callback(barged)
            } else {
            setStatus(ctx, route, "👂 Sun raha hoon…")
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
        }

    fun speaker(ctx: Context, on: Boolean) {
        if (on) prepare(ctx, "CALL") else release(ctx)
    }

    fun release(ctx: Context) {
        try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            @Suppress("DEPRECATION") am.isSpeakerphoneOn = false
            if (savedMode >= 0) am.mode = savedMode
            savedMicMute?.let { am.isMicrophoneMute = it }
            if (savedMusicVol >= 0) am.setStreamVolume(
                AudioManager.STREAM_MUSIC, savedMusicVol, 0)
            if (savedCallVol >= 0) am.setStreamVolume(
                AudioManager.STREAM_VOICE_CALL, savedCallVol, 0)
            if (Build.VERSION.SDK_INT >= 26) focusReq?.let {
                am.abandonAudioFocusRequest(it)
            }
        } catch (e: Exception) { }
        savedMusicVol = -1; savedCallVol = -1; focusReq = null
        savedMode = -1; savedMicMute = null; routeState = ""; routeOk = false
        liveStatus = ""
    }

    /**
     * Barge-in watch (v2.8 turn-taking): bolte hue bhi suno. Caller
     * beech me bole to FORAN chup — lekin apni speaker awaaz ki echo
     * par nahi (echo gate: apni boli baat hukum nahi banti, caller
     * tak speaker→mic se phir bhi jati hai). Caller ki baat
     * bargedText me save, agla turn wahi se shuru.
     */
    private fun startBargeWatch(ctx: Context, route: String) {
        stopBargeWatch()
        Handler(Looper.getMainLooper()).post {
            try {
                cancelBargeWatch = Voice.listenOnce(ctx,
                    onState = { },
                    onResult = { heard ->
                        if (Voice.isSpeaking() &&
                            !Voice.isEcho(heard,
                                Voice.currentSpokenText())) {
                            bargedText = heard
                            Voice.stopSpeaking()
                            setStatus(ctx, route,
                                "👂 Caller beech me bola — main chup, " +
                                "sun raha hoon.")
                        }
                    },
                    onPartial = { partial ->
                        if (Voice.isSpeaking() &&
                            (Voice.isStopCommand(partial) ||
                                (partial.length > 4 &&
                                    !Voice.isEcho(partial,
                                        Voice.currentSpokenText())))) {
                            if (!Voice.isStopCommand(partial))
                                bargedText = partial
                            Voice.stopSpeaking()
                            setStatus(ctx, route,
                                "👂 Caller beech me bola — main chup, " +
                                "sun raha hoon.")
                        }
                    })
            } catch (e: Exception) { }
        }
    }

    private fun stopBargeWatch() {
        try { cancelBargeWatch?.invoke() } catch (e: Exception) { }
        cancelBargeWatch = null
    }

    /**
     * Call par bolo: status -> speakForCall -> fail ho to aik retry ->
     * phir bhi fail to wajah notification+log, khamoshi kabhi nahi.
     */
    fun speakOnCall(ctx: Context, route: String, rawText: String,
                    isGreeting: Boolean = false, done: () -> Unit) {
        val text = CallMode.shortenForCall(rawText)
        setStatus(ctx, route,
            (if (isGreeting) "📞 Call utha li — greeting bol raha hoon…"
            else "🗣️ Bol raha hoon…") +
            if (routeState.isNotBlank()) " ($routeState)" else "")
        startBargeWatch(ctx, route)
        Voice.speakForCall(ctx, text) { ok, why ->
            if (ok) {
                lastSpeakOk = true
                stopBargeWatch()
                setStatus(ctx, route, "👂 Sun raha hoon — caller ki baari")
                done()
            } else {
                setStatus(ctx, route,
                    "⚠️ Bolna fail hua ($why) — dobara try kar raha hoon…")
                Handler(Looper.getMainLooper()).postDelayed({
                    Voice.speakForCall(ctx, text) { ok2, why2 ->
                        lastSpeakOk = ok2
                        if (ok2) {
                            stopBargeWatch()
                            setStatus(ctx, route,
                                "👂 Sun raha hoon — caller ki baari")
                        } else {
                            val reason = "Call par awaaz nahi gayi: $why2. " +
                                "Speaker/volume/TTS check karo (Setup check), " +
                                "ya khud baat kar lo."
                            setStatus(ctx, route, "❌ $reason")
                            stopBargeWatch()
                            CallMode.notify(ctx,
                                "📞 Call Mode: awaaz nahi gayi", reason,
                                urgent = true, key = "voice_fail")
                        }
                        done()
                    }
                }, 600)
            }
        }
    }
}
