package os.mahar.ai

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice as TtsVoice
import java.util.Locale

/**
 * Voice: bol kar hukum (Urdu/English STT) + bol kar jawab (TTS).
 * Bubble se push-to-talk hota hai — app dobara kholne ki zaroorat nahi.
 * Wake word platform API se reliable nahi, is liye fake toggle nahi —
 * push-to-talk hi asal tareeqa hai (Settings me saaf likha hai).
 */
object Voice {
    private var tts: TextToSpeech? = null
    @Volatile private var ttsReady = false
    @Volatile private var speaking = false
    @Volatile private var spokenText = ""
    @Volatile private var callDone: ((Boolean, String) -> Unit)? = null

    /** A/B preview: har awaaz wahi aik jumla — muqabla saaf ho. */
    const val PREVIEW_TEXT = "Assalam-o-Alaikum, main Mahar AI hoon. " +
        "Ye meri awaaz hai, kaisi lagi?"

    fun isSpeaking(): Boolean = speaking || PiperTts.isSpeaking() ||
        KokoroTts.isSpeaking() ||
        EdgeTts.isSpeaking() || (tts?.isSpeaking == true)
    fun currentSpokenText(): String = spokenText

    data class VoiceInfo(val name: String, val localeTag: String,
                         val quality: Int, val network: Boolean,
                         val label: String)

    /** Voice ka score: Urdu > English, high quality/network sab se upar. */
    fun scoreVoice(name: String, localeTag: String, quality: Int,
                   network: Boolean): Int {
        var score = quality // Android quality 100..500
        val tag = localeTag.lowercase()
        score += when {
            tag.startsWith("ur-pk") -> 1000
            tag.startsWith("ur") -> 900
            tag.startsWith("en") -> 400
            else -> 0
        }
        val n = name.lowercase()
        if (network || n.contains("network") || n.contains("enhanced") ||
            n.contains("wavenet") || n.contains("neural")) score += 250
        if (n.contains("local")) score -= 30
        return score
    }

    fun voiceLabel(name: String, localeTag: String, network: Boolean): String {
        val lang = when {
            localeTag.lowercase().startsWith("ur") -> "Urdu"
            localeTag.lowercase().startsWith("en") -> "English"
            else -> localeTag
        }
        val kind = if (network || name.lowercase().contains("network") ||
            name.lowercase().contains("enhanced")) " • behtareen (network)"
            else ""
        // Naam me aksar gender hint hota hai (female/male ya -f/-m)
        val gender = when {
            name.lowercase().contains("female") ||
                name.lowercase().contains("-f-") -> " • aurat ki awaz"
            name.lowercase().contains("male") ||
                name.lowercase().contains("-m-") -> " • mard ki awaz"
            else -> ""
        }
        return "$lang$gender$kind — $name"
    }

    fun initTts(ctx: Context) {
        if (tts != null) return
        try {
            // Google Speech Services sab se natural hai — mile to wahi
            val googleEngine = try {
                ctx.packageManager.getPackageInfo("com.google.android.tts", 0)
                "com.google.android.tts"
            } catch (e: Exception) { null }
            val listener = TextToSpeech.OnInitListener { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                if (ttsReady) applyBestVoice(ctx)
            }
            tts = if (googleEngine != null) {
                TextToSpeech(ctx.applicationContext, listener, googleEngine)
            } else {
                TextToSpeech(ctx.applicationContext, listener)
            }
        } catch (e: Exception) { tts = null }
    }

    /** Saved pasand, warna sab se achi Urdu/English voice khud chuno. */
    private fun applyBestVoice(ctx: Context) {
        val engine = tts ?: return
        try {
            engine.setPitch(Prefs.ttsPitch(ctx))
            engine.setSpeechRate(Prefs.ttsRate(ctx))
            val voices = try { engine.voices?.toList() ?: emptyList() }
                catch (e: Exception) { emptyList() }
            val saved = Prefs.ttsVoiceName(ctx)
            val chosen = voices.firstOrNull { it.name == saved }
                ?: voices.filter {
                    val tag = it.locale.toLanguageTag().lowercase()
                    tag.startsWith("ur") || tag.startsWith("en")
                }.maxByOrNull {
                    scoreVoice(it.name, it.locale.toLanguageTag(),
                        it.quality, it.isNetworkConnectionRequired)
                }
            if (chosen != null) {
                engine.voice = chosen
            } else {
                val ur = engine.setLanguage(Locale("ur", "PK"))
                if (ur == TextToSpeech.LANG_MISSING_DATA ||
                    ur == TextToSpeech.LANG_NOT_SUPPORTED) {
                    engine.language = Locale.US
                }
            }
            engine.setOnUtteranceProgressListener(
                object : UtteranceProgressListener() {
                    override fun onStart(id: String?) { speaking = true }
                    override fun onDone(id: String?) {
                        if (id == LAST_CHUNK_ID) speaking = false
                        if (id != null && id.startsWith("mahar_call_")) {
                            speaking = false
                            callDone?.invoke(true, "")
                            callDone = null
                        }
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) {
                        speaking = false
                        if (id != null && id.startsWith("mahar_call_")) {
                            callDone?.invoke(false, "TTS error")
                            callDone = null
                        }
                    }
                    override fun onError(id: String?, code: Int) {
                        speaking = false
                        if (id != null && id.startsWith("mahar_call_")) {
                            callDone?.invoke(false, "TTS error $code")
                            callDone = null
                        }
                    }
                })
        } catch (e: Exception) { }
    }

    private const val LAST_CHUNK_ID = "mahar_ai_last"

    /** Settings picker ke liye available Urdu/English voices, behtareen pehle. */
    fun availableVoices(ctx: Context, callback: (List<VoiceInfo>) -> Unit) {
        initTts(ctx)
        Thread {
            var waited = 0
            while (!ttsReady && waited < 4000) { Thread.sleep(200); waited += 200 }
            val list = try {
                (tts?.voices?.toList() ?: emptyList())
                    .filter {
                        val tag = it.locale.toLanguageTag().lowercase()
                        tag.startsWith("ur") || tag.startsWith("en")
                    }
                    .sortedByDescending {
                        scoreVoice(it.name, it.locale.toLanguageTag(),
                            it.quality, it.isNetworkConnectionRequired)
                    }
                    .take(14)
                    .map {
                        VoiceInfo(it.name, it.locale.toLanguageTag(),
                            it.quality, it.isNetworkConnectionRequired,
                            voiceLabel(it.name, it.locale.toLanguageTag(),
                                it.isNetworkConnectionRequired))
                    }
            } catch (e: Exception) { emptyList() }
            android.os.Handler(android.os.Looper.getMainLooper())
                .post { callback(list) }
        }.start()
    }

    fun hasUrduVoice(ctx: Context, callback: (Boolean) -> Unit) {
        availableVoices(ctx) { list ->
            callback(list.any { it.localeTag.lowercase().startsWith("ur") })
        }
    }

    /** Chuni hui voice lagao + preview sunao. */
    fun previewVoice(ctx: Context, voiceName: String) {
        Prefs.setTtsVoiceName(ctx, voiceName)
        applyBestVoice(ctx)
        // Manual preview hamesha bole (force) — in-app text-only rule
        // sirf auto jawabon par hai, user ke dabaye preview par nahi.
        speak(ctx, PREVIEW_TEXT, force = true)
    }

    fun setRate(ctx: Context, rate: Float) {
        Prefs.setTtsRate(ctx, rate)
        try { tts?.setSpeechRate(rate) } catch (e: Exception) { }
    }

    fun setPitch(ctx: Context, pitch: Float) {
        Prefs.setTtsPitch(ctx, pitch)
        try { tts?.setPitch(pitch) } catch (e: Exception) { }
    }

    /** Jumlon me todo — har jumla alag, darmiyan halka waqfa (robotic nahi). */
    fun chunkSentences(text: String): List<String> {
        val sentences = text.split(Regex("(?<=[.!?۔])\\s+"))
            .map { it.trim() }.filter { it.isNotBlank() }
            .ifEmpty { listOf(text.trim()) }
        // Lamba jumla comma/semicolon par todo — pehla hissa foran
        // bajta hai, baaki peeche banta hai (streaming tez shuru).
        val out = mutableListOf<String>()
        for (sentence in sentences) {
            var rest = sentence
            while (rest.length > 170) {
                val cut = rest.take(170).lastIndexOfAny(
                    charArrayOf(',', ';'))
                if (cut < 60) break
                out.add(rest.substring(0, cut + 1).trim())
                rest = rest.substring(cut + 1).trim()
            }
            if (rest.isNotBlank()) out.add(rest)
        }
        return out.ifEmpty { sentences }
    }

    fun speak(ctx: Context, text: String, force: Boolean = false) {
        // Speaker OFF = bilkul khamosh, sirf text (call mode force kar sakta hai)
        if (!force && !Prefs.ttsOn(ctx)) return
        stopSpeaking() // nayi awaaz purani ko kaat ti hai (barge-in saaf)
        initTts(ctx)
        val clean = summarizeForVoice(
            text.replace(Regex("[*#`>_\\[\\]]"), "")
                .replace(Regex("https?://\\S+"), "link"))
        if (clean.isBlank()) return
        // TTS ready hone me dair ho to thoda wait kar ke bolo
        Thread {
            spokenText = clean
            speaking = true
            // Awaaz ka intekhab: default Microsoft online Uzma (natural
            // Pakistani Urdu). Online fail/internet na ho to offline
            // Piper, phir Google — khamoshi kabhi nahi.
            // Data Bachao ON ho to online Edge/Azure awaaz bilkul skip —
            // sirf offline Piper/Kokoro/Google, mobile data mehfooz.
            val dataBachao = DataBachao.isOn(ctx)
            val bachaoNote = if (dataBachao)
                " (Data Bachao ON — online awaaz band)" else ""
            val choice = Prefs.voiceChoice(ctx)
            if (!dataBachao && (choice == "uzma" || choice == "asad")) {
                val voice = if (choice == "asad") EdgeTts.VOICE_ASAD
                    else EdgeTts.VOICE_UZMA
                if (EdgeTts.speak(ctx, clean, voice)) {
                    speaking = false
                    return@Thread
                }
            }
            if (choice == "kokoro" && KokoroTts.isDownloaded(ctx)) {
                if (KokoroTts.speak(ctx, clean)) {
                    Prefs.setVoiceStatus(ctx,
                        "Kokoro Hindi awaaz (offline) ✅" + bachaoNote)
                    speaking = false
                    return@Thread
                }
            }
            if (choice != "google" && PiperTts.isDownloaded(ctx)) {
                if (PiperTts.speak(ctx, clean)) {
                    Prefs.setVoiceStatus(ctx,
                        "Piper offline awaaz (internet ke baghair) ✅" + bachaoNote)
                    speaking = false
                    return@Thread
                }
            }
            Prefs.setVoiceStatus(ctx,
                "Google phone awaaz (offline) ✅" + bachaoNote)
            var waited = 0
            while (!ttsReady && waited < 3000) { Thread.sleep(200); waited += 200 }
            val chunks = chunkSentences(SpeechText.prepare(clean))
            chunks.forEachIndexed { i, chunk ->
                val mode = if (i == 0) TextToSpeech.QUEUE_FLUSH
                    else TextToSpeech.QUEUE_ADD
                val id = if (i == chunks.size - 1) LAST_CHUNK_ID
                    else "mahar_ai_$i"
                tts?.speak(chunk, mode, null, id)
                if (i < chunks.size - 1 && Build.VERSION.SDK_INT >= 21) {
                    tts?.playSilentUtterance(230, TextToSpeech.QUEUE_ADD,
                        "pause_$i")
                }
            }
        }.start()
    }

    /**
     * CALL par bolo (v2.4 fix): offline Google TTS pehle — online
     * Edge synthesis ki dair me caller ko khamoshi milti thi.
     * VOICE_COMMUNICATION usage + VOICE_CALL stream taake awaaz
     * speaker/call route par jaye. Done callback lazmi (ok/why).
     */
    /**
     * Call TTS speed (v2.8, Rehan report: awaaz bahut SLOW thi):
     * user ki slow setting call par OVERRIDE — normal/fast default
     * 1.05, kam se kam 1.0, zyada se zyada 1.15. Pure — unit test.
     */
    fun callSpeechRate(userRate: Float): Float =
        maxOf(userRate, 1.05f).coerceIn(1.0f, 1.15f)

    fun speakForCall(ctx: Context, text: String,
                     done: (Boolean, String) -> Unit) {
        initTts(ctx)
        // Turn-taking cap TTS par bhi enforce: 1-2 jumle max,
        // lambi taqreer call par kabhi nahi (v2.8)
        val clean = CallMode.shortenForCall(
            text.replace(Regex("[*#`>_\\[\\]]"), ""))
        if (clean.isBlank()) { done(false, "bolne ko kuch nahi"); return }
        Thread {
            // Offline TTS foran: sirf 1.2s intezaar, online synthesis
            // ka wait caller ko khamoshi deta tha
            var waited = 0
            while (!ttsReady && waited < 1200) {
                Thread.sleep(100); waited += 100
            }
            val engine = tts
            if (engine == null || !ttsReady) {
                // Offline TTS tayyar nahi — online awaaz aakhri rasta
                val ok = try {
                    EdgeTts.speak(ctx, clean, EdgeTts.VOICE_UZMA)
                } catch (e: Exception) { false }
                android.os.Handler(android.os.Looper.getMainLooper())
                    .post { done(ok, if (ok) "" else "TTS tayyar nahi") }
                return@Thread
            }
            spokenText = clean
            speaking = true
            // v2.8: rate normal/fast (slow setting override), pitch
            // asal, volume full. Offline pehle, online wait nahi.
            try {
                engine.setSpeechRate(callSpeechRate(Prefs.ttsRate(ctx)))
                engine.setPitch(1.0f)
            } catch (e: Exception) { }
            var finished = false
            val main = android.os.Handler(android.os.Looper.getMainLooper())
            fun finish(ok: Boolean, why: String) {
                if (finished) return; finished = true
                speaking = false
                try {
                    engine.setSpeechRate(Prefs.ttsRate(ctx))
                    engine.setPitch(Prefs.ttsPitch(ctx))
                } catch (e: Exception) { }
                main.post { done(ok, why) }
            }
            callDone = { ok, why -> finish(ok, why) }
            try {
                if (Build.VERSION.SDK_INT >= 21) {
                    engine.setAudioAttributes(AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build())
                }
                val params = Bundle().apply {
                    putInt(TextToSpeech.Engine.KEY_PARAM_STREAM,
                        AudioManager.STREAM_VOICE_CALL)
                    putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
                }
                val chunks = chunkSentences(SpeechText.prepare(clean))
                var lastResult = TextToSpeech.SUCCESS
                chunks.forEachIndexed { i, chunk ->
                    val id = if (i == chunks.size - 1)
                        "mahar_call_last" else "mahar_call_$i"
                    lastResult = engine.speak(chunk,
                        if (i == 0) TextToSpeech.QUEUE_FLUSH
                        else TextToSpeech.QUEUE_ADD, params, id)
                    if (i < chunks.size - 1 &&
                        Build.VERSION.SDK_INT >= 21) {
                        engine.playSilentUtterance(110,
                            TextToSpeech.QUEUE_ADD, "call_pause_$i")
                    }
                }
                if (lastResult != TextToSpeech.SUCCESS) {
                    finish(false, "TTS ne bolne se inkaar kiya")
                    return@Thread
                }
                // Timeout: lambai ke hisaab se, phir wajah ke saath fail
                val timeoutMs = 6000L + clean.length * 70L
                main.postDelayed({
                    if (!finished) finish(false,
                        "TTS ${timeoutMs / 1000}s me khatam nahi hua")
                }, timeoutMs)
            } catch (e: Exception) {
                finish(false, e.javaClass.simpleName)
            }
        }.start()
    }

    /** Barge-in: foran chup — queue samet. */
    fun stopSpeaking() {
        speaking = false
        spokenText = ""
        EdgeTts.stop()
        PiperTts.stop()
        KokoroTts.stop()
        try { tts?.stop() } catch (e: Exception) { }
    }

    /**
     * Awaz me chhota khulasa, tafseel screen par — lecture nahi.
     * Pehle 2 jumle / ~260 harf, baaki ho to bata do screen par hai.
     */
    fun summarizeForVoice(text: String): String {
        val clean = text.trim().replace(Regex("\\s+"), " ")
        if (clean.length <= 280) return clean
        val sentences = clean.split(Regex("(?<=[.!?۔])\\s+"))
        val sb = StringBuilder()
        for (sentence in sentences) {
            if (sb.length + sentence.length > 260) break
            if (sb.isNotEmpty()) sb.append(" ")
            sb.append(sentence)
        }
        val summary = if (sb.isBlank()) clean.take(260) else sb.toString()
        return "$summary Baaki tafseel screen par hai."
    }

    /** "ruko / chup / band karo / bas" — bolna foran band karo. */
    fun isStopCommand(text: String): Boolean {
        val t = text.lowercase().trim()
        if (t.length > 30) return false
        return listOf("ruko", "ruk jao", "chup", "chup karo", "band karo",
            "bas karo", "bas", "stop", "khamosh").any {
            t == it || t.startsWith("$it ") || t.endsWith(" $it")
        }
    }

    /**
     * Echo gate: jo suna wo meri apni boli hui baat hai ya user ki?
     * Alfaaz ka zyada hissa spoken text se mile to echo hai — ignore karo.
     */
    private val ECHO_STOP_WORDS = setOf(
        "hai", "hain", "ho", "ka", "ki", "ke", "ko", "se", "mein",
        "par", "aur", "bhi", "to", "ye", "yeh", "wo", "woh", "main",
        "tum", "aap", "is", "us", "ek", "the", "a", "an", "is", "it",
        "to", "of", "and", "i", "you")

    /**
     * Echo ke liye normalize: Urdu script -> Roman, Urdu haroof ki
     * mukhtalif shaklein aik, diacritics/digits/punctuation saaf.
     * Pure, unit-tested.
     */
    fun normalizeForEcho(text: String): List<String> {
        var t = text.lowercase()
        if (t.any { it in '؀'..'ۿ' }) t = PiperTts.urduToRoman(t)
        t = t.replace('ي', 'ی').replace('ك', 'ک')
            .replace('ھ', 'ہ').replace('ؤ', 'و')
            .replace(Regex("[\u064B-\u0652\u0670]"), "")
        t = t.map { ch ->
            when (ch) {
                in '۰'..'۹' -> '0' + (ch - '۰')
                else -> ch
            }
        }.joinToString("")
        return t.replace(Regex("[^a-z0-9 ]"), " ").split(" ")
            .filter { it.length > 2 && it !in ECHO_STOP_WORDS }
    }

    fun isEcho(heard: String, spoken: String): Boolean {
        if (spoken.isBlank()) return false
        // "ruko/chup" hamesha user ka hukum hai, echo kabhi nahi
        if (isStopCommand(heard)) return false
        val heardWords = normalizeForEcho(heard)
        if (heardWords.isEmpty()) return true
        val spokenWords = normalizeForEcho(spoken).toSet()
        if (spokenWords.isEmpty()) return false
        // Qareebi match bhi: "upload" suna, "uploaded/karo" bola tha
        val matched = heardWords.count { w ->
            w in spokenWords || spokenWords.any { sp ->
                (w.length >= 4 && sp.startsWith(w)) ||
                    (sp.length >= 4 && w.startsWith(sp))
            }
        }
        return matched.toDouble() / heardWords.size >= 0.6
    }

    /** Haan/Nahi pehchano — voice confirmation ke liye. null = samajh nahi aya. */
    fun parseYesNo(text: String): Boolean? {
        val t = text.lowercase().trim()
        val noWords = listOf("nahi", "nahin", "na karo", "mat karo", "roko", "ruk",
            "cancel", "no", "stop", "band karo")
        val yesWords = listOf("haan", "han", "ji", "bhejo", "bhej do", "karo", "kar do",
            "yes", "ok", "theek hai", "allow", "ijazat")
        if (noWords.any { t.contains(it) }) return false
        if (yesWords.any { t.contains(it) }) return true
        return null
    }

    /**
     * Aik dafa suno. Main thread se call karo (SpeechRecognizer ki shart).
     * onState: "listening" / "done" / "error:..."
     */
    /** "khamosh ho jao / mic band karo" — mic OFF karne ka voice hukum. */
    fun isMicOffCommand(text: String): Boolean {
        val t = text.lowercase()
        return listOf("khamosh ho jao", "mic band", "mic off", "chup ho jao",
            "sunna band", "band karo mic").any { t.contains(it) }
    }


    /**
     * Recognition alternatives me se behtareen chuno: confidence + hukum
     * wale alfaaz (kholo/upload/bhejo...) ka score. Garbled pehla result
     * aksar ghalat hota hai, dusra sahi nikalta hai.
     */
    fun pickBestAlternative(alternatives: List<String>,
                            confidences: FloatArray?): String =
        SpeechCleanup.pickBest(alternatives, confidences)

    enum class ErrorKind { RETRY_FAST, RETRY_BACKOFF, FATAL }

    /**
     * Voice error ki qisam: khamoshi/no-match par foran dobara suno,
     * busy/client par thoda ruk kar, permission/internet par ruk jao.
     * Pehle har error par loop ruk jata tha — is liye bubble kabhi
     * sunta tha kabhi nahi. Pure logic, unit test hoti hai.
     */
    fun classifyError(error: Int): ErrorKind = when (error) {
        SpeechRecognizer.ERROR_NO_MATCH,
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> ErrorKind.RETRY_FAST
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
        SpeechRecognizer.ERROR_CLIENT,
        SpeechRecognizer.ERROR_AUDIO -> ErrorKind.RETRY_BACKOFF
        else -> ErrorKind.FATAL
    }

    /** Dobara sunne se pehle kitna rukna hai (ms). */
    fun retryDelayMs(kind: ErrorKind, streak: Int): Long = when (kind) {
        ErrorKind.RETRY_FAST -> if (streak > 8) 5000L else 700L
        ErrorKind.RETRY_BACKOFF -> minOf(6000L, 1200L * (streak + 1))
        ErrorKind.FATAL -> -1L
    }

    fun errorMessage(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_NO_MATCH,
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
            "Nahi suna — dobara bolo 🎙️"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
            "Microphone ki permission nahi hai. Settings se on karo."
        SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "Voice ke liye internet chahiye."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
        SpeechRecognizer.ERROR_CLIENT ->
            "Voice busy hai — aik lamha ruk kar phir sunoon ga."
        else -> "Voice mein masla aya ($error). Dobara try karo."
    }

    fun listenOnce(ctx: Context, onState: (String) -> Unit,
                   onResult: (String) -> Unit,
                   onPartial: (String) -> Unit = {}): () -> Unit {
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
            onState("error: Is phone par voice recognition available nahi hai.")
            return {}
        }
        val recognizer = try { SpeechRecognizer.createSpeechRecognizer(ctx) }
            catch (e: Exception) {
                onState("error: Voice is phone par shuru nahi ho rahi.")
                return {}
            }
        var finished = false
        // Urdu+English: pehle ur-PK; phone par Urdu pack na ho to
        // khamoshi se en-US par dobara — garbled/khaali result nahi.
        var localeTried = 0
        val locales = listOf("ur-PK", "en-US")
        fun finish(state: String, result: String?) {
            if (finished) return
            finished = true
            try { recognizer.destroy() } catch (e: Exception) { }
            onState(state)
            if (result != null) onResult(result)
        }
        fun startWith(locale: String) {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, locale)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1400L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1200L)
            }
            requestAudioFocus(ctx)
            try { recognizer.startListening(intent) }
            catch (e: Exception) {
                finish("error: Voice shuru nahi hui. Dobara try karo.", null)
            }
        }
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { onState("listening") }
            override fun onBeginningOfSpeech() { }
            override fun onRmsChanged(rmsdB: Float) { }
            override fun onBufferReceived(buffer: ByteArray?) { }
            override fun onEndOfSpeech() { }
            override fun onError(error: Int) {
                if ((error == 12 || error == 13) &&
                    localeTried < locales.size - 1) {
                    localeTried++
                    try { recognizer.cancel() } catch (e: Exception) { }
                    startWith(locales[localeTried])
                    return
                }
                val kind = classifyError(error)
                finish("error:" + kind.name + ":" + errorMessage(error), null)
            }
            override fun onResults(results: Bundle?) {
                val list = results?.getStringArrayList(
                    SpeechRecognizer.RESULTS_RECOGNITION) ?: arrayListOf()
                val confidences = results?.getFloatArray(
                    SpeechRecognizer.CONFIDENCE_SCORES)
                val text = pickBestAlternative(list, confidences)
                if (text.isEmpty()) finish("error: Kuch suna nahi. Phir bolo.", null)
                else finish("done", text)
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val list = partialResults?.getStringArrayList(
                    SpeechRecognizer.RESULTS_RECOGNITION)
                    ?: arrayListOf()
                val conf = partialResults?.getFloatArray(
                    SpeechRecognizer.CONFIDENCE_SCORES)
                val text = pickBestAlternative(list, conf)
                if (text.isNotEmpty()) onPartial(text)
            }
            override fun onEvent(eventType: Int, params: Bundle?) { }
        })
        startWith(locales[0])
        return {
            if (!finished) {
                finished = true
                try { recognizer.cancel() } catch (e: Exception) { }
                try { recognizer.destroy() } catch (e: Exception) { }
                onState("cancelled")
            }
        }
    }

    /** Dusri app ki awaz ke upar mic saaf sune — audio focus maango. */
    private fun requestAudioFocus(ctx: Context) {
        try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (Build.VERSION.SDK_INT >= 26) {
                val req = AudioFocusRequest.Builder(
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build())
                    .build()
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(null, AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            }
        } catch (e: Exception) { }
    }
}
