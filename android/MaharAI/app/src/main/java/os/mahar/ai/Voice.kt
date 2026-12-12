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

    fun isSpeaking(): Boolean = speaking || (tts?.isSpeaking == true)
    fun currentSpokenText(): String = spokenText

    fun initTts(ctx: Context) {
        if (tts != null) return
        try {
        tts = TextToSpeech(ctx.applicationContext) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) {
                // Urdu mile to Urdu, warna English — Roman Urdu bhi parh leta hai
                val ur = tts?.setLanguage(Locale("ur", "PK"))
                if (ur == TextToSpeech.LANG_MISSING_DATA ||
                    ur == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.language = Locale.US
                }
                tts?.setSpeechRate(1.0f)
                tts?.setOnUtteranceProgressListener(
                    object : UtteranceProgressListener() {
                        override fun onStart(id: String?) { speaking = true }
                        override fun onDone(id: String?) { speaking = false }
                        @Deprecated("Deprecated in Java")
                        override fun onError(id: String?) { speaking = false }
                        override fun onError(id: String?, code: Int) {
                            speaking = false
                        }
                    })
            }
        }
        } catch (e: Exception) { tts = null /* TTS na ho to app phir bhi chale */ }
    }

    fun speak(ctx: Context, text: String) {
        initTts(ctx)
        val clean = summarizeForVoice(
            text.replace(Regex("[*#`>_\\[\\]]"), "")
                .replace(Regex("https?://\\S+"), "link"))
        if (clean.isBlank()) return
        // TTS ready hone me dair ho to thoda wait kar ke bolo
        Thread {
            var waited = 0
            while (!ttsReady && waited < 3000) { Thread.sleep(200); waited += 200 }
            spokenText = clean
            speaking = true
            tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "mahar_ai")
        }.start()
    }

    /** Barge-in: foran chup — queue samet. */
    fun stopSpeaking() {
        speaking = false
        spokenText = ""
        try { tts?.stop() } catch (e: Exception) { }
    }

    /**
     * Awaz me chhota khulasa, tafseel screen par — lecture nahi.
     * Pehle 2 jumle / ~260 harf, baaki ho to bata do screen par hai.
     */
    fun summarizeForVoice(text: String): String {
        val clean = text.trim().replace(Regex("\s+"), " ")
        if (clean.length <= 280) return clean
        val sentences = clean.split(Regex("(?<=[.!?۔])\s+"))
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
    fun isEcho(heard: String, spoken: String): Boolean {
        if (spoken.isBlank()) return false
        val heardWords = heard.lowercase()
            .replace(Regex("[^a-z0-9 ]"), " ").split(" ")
            .filter { it.length > 2 }
        if (heardWords.isEmpty()) return true
        val spokenWords = spoken.lowercase()
            .replace(Regex("[^a-z0-9 ]"), " ").split(" ").toSet()
        val matched = heardWords.count { it in spokenWords }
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
        fun finish(state: String, result: String?) {
            if (finished) return
            finished = true
            try { recognizer.destroy() } catch (e: Exception) { }
            onState(state)
            if (result != null) onResult(result)
        }
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { onState("listening") }
            override fun onBeginningOfSpeech() { }
            override fun onRmsChanged(rmsdB: Float) { }
            override fun onBufferReceived(buffer: ByteArray?) { }
            override fun onEndOfSpeech() { }
            override fun onError(error: Int) {
                val kind = classifyError(error)
                finish("error:" + kind.name + ":" + errorMessage(error), null)
            }
            override fun onResults(results: Bundle?) {
                val list = results?.getStringArrayList(
                    SpeechRecognizer.RESULTS_RECOGNITION)
                val text = list?.firstOrNull()?.trim().orEmpty()
                if (text.isEmpty()) finish("error: Kuch suna nahi. Phir bolo.", null)
                else finish("done", text)
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val list = partialResults?.getStringArrayList(
                    SpeechRecognizer.RESULTS_RECOGNITION)
                val text = list?.firstOrNull()?.trim().orEmpty()
                if (text.isNotEmpty()) onPartial(text)
            }
            override fun onEvent(eventType: Int, params: Bundle?) { }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ur-PK")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ur-PK")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra("android.speech.extra.ADDITIONAL_LANGUAGES",
                arrayOf("en-US"))
            // Jaldi cut na ho: bolne ke darmiyan khamoshi par thoda sabar
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1400L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1200L)
        }
        requestAudioFocus(ctx)
        try {
            recognizer.startListening(intent)
        } catch (e: Exception) {
            finish("error: Voice shuru nahi hui. Dobara try karo.", null)
        }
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
