package ai.zee.assistant.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

enum class OrbState { IDLE, LISTENING, THINKING, SPEAKING }

/**
 * ZEE voice engine: Android SpeechRecognizer (STT) + Android TTS.
 * Default voice: natural female where the device TTS offers one.
 * Providers are modular — a neural TTS can replace this class later.
 */
class VoiceEngine(
    private val context: Context,
    private val onState: (OrbState) -> Unit,
    private val onAmplitude: (Float) -> Unit
) {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var recognizer: SpeechRecognizer? = null

    var speed: Float = 1.0f
    var pitch: Float = 1.05f
    var female: Boolean = true
    var urdu: Boolean = false

    init {
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                applyVoice()
            }
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) { onState(OrbState.SPEAKING) }
            override fun onDone(id: String?) { onState(OrbState.IDLE) }
            @Deprecated("deprecated") override fun onError(id: String?) { onState(OrbState.IDLE) }
            override fun onError(id: String?, code: Int) { onState(OrbState.IDLE) }
        })
    }

    fun applyVoice() {
        val engine = tts ?: return
        if (!ttsReady) return
        engine.language = if (urdu) Locale("ur", "PK") else Locale.US
        engine.setSpeechRate(speed)
        engine.setPitch(pitch)
        // Prefer a female voice (default) or male voice when device offers one.
        try {
            val voices = engine.voices?.filter {
                it.locale.language == engine.language.language
            } ?: emptyList()
            val femaleHints = listOf("female", "-f-", "_f_", "woman", "zira", "samantha", "aria", "jenny")
            val maleHints = listOf("male", "-m-", "_m_", "man", "david", "guy", "christopher")
            val hints = if (female) femaleHints else maleHints
            val chosen = voices.firstOrNull { v ->
                hints.any { v.name.lowercase().contains(it) }
            } ?: voices.firstOrNull()
            if (chosen != null) engine.voice = chosen
        } catch (e: Exception) { /* keep default voice */ }
    }

    fun speak(text: String) {
        val engine = tts ?: return
        if (!ttsReady) return
        applyVoice()
        val clean = text.replace(Regex("[•*#]"), "").take(600)
        engine.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "zee_utterance")
    }

    /** Barge-in: stop speaking immediately. */
    fun stopSpeaking() {
        tts?.stop()
        onState(OrbState.IDLE)
    }

    fun isSpeaking(): Boolean = tts?.isSpeaking == true

    /**
     * One-shot listening. onResult gets final text, onPartial live text,
     * onError a human-readable reason. Wake-phrase mode reuses this in a loop
     * while the ZEE screen is open (honest label in UI — no unrestricted
     * background listening claim).
     */
    fun listen(
        onPartial: (String) -> Unit,
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onError("Is phone par speech recognition available nahi hai. Text likh kar command dein.")
            return
        }
        stopListening()
        val rec = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = rec
        rec.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { onState(OrbState.LISTENING) }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {
                onAmplitude(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
            }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { onState(OrbState.THINKING) }
            override fun onError(error: Int) {
                onState(OrbState.IDLE)
                onAmplitude(0f)
                onError(
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "Samajh nahi aaya — dobara bolain."
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Awaz nahi suni — mic ke qareeb bolain."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Mic permission nahi mili."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                            "Speech service ko internet chahiye — connection check karein."
                        else -> "Speech error ($error) — dobara try karein."
                    }
                )
            }
            override fun onResults(results: Bundle?) {
                onAmplitude(0f)
                val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val text = list?.firstOrNull()?.trim().orEmpty()
                if (text.isEmpty()) {
                    onState(OrbState.IDLE); onError("Samajh nahi aaya — dobara bolain.")
                } else onResult(text)
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val list = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                list?.firstOrNull()?.let { onPartial(it) }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (urdu) "ur-PK" else "en-US")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        try {
            rec.startListening(intent)
        } catch (e: Exception) {
            onState(OrbState.IDLE)
            onError("Mic start nahi hua: ${e.message ?: "error"}")
        }
    }

    fun stopListening() {
        try { recognizer?.stopListening() } catch (e: Exception) {}
        try { recognizer?.destroy() } catch (e: Exception) {}
        recognizer = null
    }

    fun shutdown() {
        stopListening()
        tts?.stop(); tts?.shutdown(); tts = null
    }
}
