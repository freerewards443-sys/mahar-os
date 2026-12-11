package os.mahar.ai

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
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
            }
        }
        } catch (e: Exception) { tts = null /* TTS na ho to app phir bhi chale */ }
    }

    fun speak(ctx: Context, text: String) {
        initTts(ctx)
        val clean = text.replace(Regex("[*#`>_\\[\\]]"), "")
            .replace(Regex("https?://\\S+"), "link")
            .take(1200)
        if (clean.isBlank()) return
        // TTS ready hone me dair ho to thoda wait kar ke bolo
        Thread {
            var waited = 0
            while (!ttsReady && waited < 3000) { Thread.sleep(200); waited += 200 }
            tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "mahar_ai")
        }.start()
    }

    fun stopSpeaking() { tts?.stop() }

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

    fun listenOnce(ctx: Context, onState: (String) -> Unit,
                   onResult: (String) -> Unit): () -> Unit {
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
                val msg = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                        "error: Kuch suna nahi. Bubble dabao aur phir bolo."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                        "error: Microphone ki permission nahi hai. Settings se on karo."
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        "error: Voice ke liye internet chahiye."
                    else -> "error: Voice mein masla aya ($error). Dobara try karo."
                }
                finish(msg, null)
            }
            override fun onResults(results: Bundle?) {
                val list = results?.getStringArrayList(
                    SpeechRecognizer.RESULTS_RECOGNITION)
                val text = list?.firstOrNull()?.trim().orEmpty()
                if (text.isEmpty()) finish("error: Kuch suna nahi. Phir bolo.", null)
                else finish("done", text)
            }
            override fun onPartialResults(partialResults: Bundle?) { }
            override fun onEvent(eventType: Int, params: Bundle?) { }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ur-PK")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ur-PK")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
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
}
