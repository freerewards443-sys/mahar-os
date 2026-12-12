package os.mahar.ai

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Piper neural Urdu awaaz (sherpa-onnx, MIT) — optional voice pack.
 * Model APK me NAHI hai; user Settings se ~67MB download karta hai,
 * phir awaaz bilkul offline chalti hai. Download na ho/fail ho to
 * Google TTS fallback hai. Barge-in: stop() AudioTrack foran band karta hai.
 */
object PiperTts {

    const val MODEL_URL =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/" +
            "tts-models/vits-piper-ur_PK-fasih-medium.tar.bz2"
    const val MODEL_SIZE_LABEL = "~67 MB"

    private var tts: OfflineTts? = null
    private var track: AudioTrack? = null
    @Volatile private var speaking = false
    @Volatile private var generation = 0

    fun dir(ctx: Context): File = File(ctx.filesDir, "piper-ur")

    private fun modelFile(ctx: Context): File? =
        dir(ctx).walkTopDown().firstOrNull {
            it.isFile && it.extension == "onnx"
        }

    private fun tokensFile(ctx: Context): File? =
        dir(ctx).walkTopDown().firstOrNull { it.name == "tokens.txt" }

    private fun espeakDir(ctx: Context): File? =
        dir(ctx).walkTopDown().firstOrNull {
            it.isDirectory && it.name == "espeak-ng-data"
        }

    fun isDownloaded(ctx: Context): Boolean =
        modelFile(ctx) != null && tokensFile(ctx) != null &&
            espeakDir(ctx) != null

    fun isSpeaking(): Boolean = speaking

    /** Voice pack download + extract. onProgress: 0..100, -1 = extract ho raha. */
    fun download(ctx: Context, onProgress: (Int) -> Unit,
                 onDone: (Boolean, String) -> Unit) {
        Thread {
            try {
                val target = dir(ctx)
                target.mkdirs()
                val tmp = File(ctx.cacheDir, "piper-ur.tar.bz2")
                val conn = URL(MODEL_URL).openConnection() as HttpURLConnection
                conn.connectTimeout = 20000
                conn.readTimeout = 60000
                conn.instanceFollowRedirects = true
                val total = conn.contentLengthLong
                conn.inputStream.use { input ->
                    FileOutputStream(tmp).use { out ->
                        val buf = ByteArray(64 * 1024)
                        var read = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            read += n
                            if (total > 0) {
                                onProgress((read * 100 / total).toInt())
                            }
                        }
                    }
                }
                onProgress(-1)
                extractTarBz2(tmp, target)
                tmp.delete()
                releaseEngine()
                if (isDownloaded(ctx)) {
                    Prefs.setPiperDefault(ctx, true)
                    onDone(true, "Pyari Urdu awaaz tayyar hai 🎉")
                } else {
                    onDone(false, "Download ho gaya lekin files mukammal nahi " +
                        "milin. Dobara try karo.")
                }
            } catch (e: Exception) {
                onDone(false, "Download nahi ho saka (${e.javaClass.simpleName}). " +
                    "Internet check kar ke dobara try karo — tab tak Google " +
                    "awaaz chalegi.")
            }
        }.start()
    }

    private fun extractTarBz2(archive: File, target: File) {
        val canonicalTarget = target.canonicalPath
        TarArchiveInputStream(
            BZip2CompressorInputStream(
                BufferedInputStream(archive.inputStream()))).use { tar ->
            var entry = tar.nextEntry
            while (entry != null) {
                val outFile = File(target, entry.name)
                // Path traversal se hifazat
                if (outFile.canonicalPath.startsWith(canonicalTarget)) {
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { tar.copyTo(it) }
                    }
                }
                entry = tar.nextEntry
            }
        }
    }

    fun delete(ctx: Context) {
        stop()
        releaseEngine()
        try { dir(ctx).deleteRecursively() } catch (e: Exception) { }
        Prefs.setPiperDefault(ctx, false)
    }

    private fun releaseEngine() {
        try { tts?.release() } catch (e: Exception) { }
        tts = null
    }

    private fun engine(ctx: Context): OfflineTts? {
        tts?.let { return it }
        val model = modelFile(ctx) ?: return null
        val tokens = tokensFile(ctx) ?: return null
        val espeak = espeakDir(ctx) ?: return null
        return try {
            val config = OfflineTtsConfig(
                model = OfflineTtsModelConfig(
                    vits = OfflineTtsVitsModelConfig(
                        model = model.absolutePath,
                        tokens = tokens.absolutePath,
                        dataDir = espeak.absolutePath
                    ),
                    numThreads = 2,
                    provider = "cpu"
                ),
                maxNumSentences = 1
            )
            OfflineTts(config = config).also { tts = it }
        } catch (e: Exception) { null }
    }

    /**
     * Bolo (background thread se call karo). Return true agar Piper bola,
     * false agar fallback chahiye. Barge-in stop() se foran rukta hai.
     */
    fun speak(ctx: Context, text: String): Boolean {
        val engine = engine(ctx) ?: return false
        val myGen = ++generation
        return try {
            val urdu = transliterate(text)
            val audio = engine.generate(urdu, sid = 0,
                speed = Prefs.ttsRate(ctx))
            if (audio.samples.isEmpty() || myGen != generation) return true
            playPcm(audio.samples, audio.sampleRate, myGen)
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun playPcm(samples: FloatArray, sampleRate: Int, myGen: Int) {
        stopTrack()
        val minBuf = AudioTrack.getMinBufferSize(sampleRate,
            AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        val audioTrack = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build())
            .setAudioFormat(AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build())
            .setBufferSizeInBytes(maxOf(minBuf, samples.size * 4))
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        track = audioTrack
        speaking = true
        audioTrack.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING)
        if (myGen != generation) { speaking = false; return }
        audioTrack.play()
        // Khatam hone ka intezar (barge-in generation badal dega)
        val durationMs = samples.size * 1000L / sampleRate
        var waited = 0L
        while (waited < durationMs && myGen == generation) {
            Thread.sleep(80)
            waited += 80
        }
        if (myGen == generation) {
            speaking = false
            stopTrack()
        }
    }

    private fun stopTrack() {
        try { track?.pause() } catch (e: Exception) { }
        try { track?.flush() } catch (e: Exception) { }
        try { track?.release() } catch (e: Exception) { }
        track = null
    }

    /** Barge-in: foran chup. */
    fun stop() {
        generation++
        speaking = false
        stopTrack()
    }

    /**
     * Roman Urdu -> Urdu script (aam alfaaz ka naqsha + harf-ba-harf).
     * Piper Urdu model Urdu script par trained hai; Roman seedha do to
     * talafuz bigadta hai. Jo lafz na mile wo waisa hi rehta hai.
     */
    fun transliterate(text: String): String {
        if (text.any { it in '؀'..'ۿ' }) return text // pehle se Urdu hai
        val words = text.split(Regex("\\s+"))
        return words.joinToString(" ") { raw ->
            val clean = raw.lowercase().trim('.', ',', '!', '?')
            val punct = raw.takeLastWhile { it in ".,!?" }
            (WORD_MAP[clean] ?: letterMap(clean)) + punct
        }
    }

    private fun letterMap(word: String): String {
        // Sirf tab badlo jab lafz Roman Urdu jaisa lage (vowels hon)
        if (!word.any { it in "aeiou" }) return word
        var w = word
        val digraphs = listOf(
            "kh" to "خ", "gh" to "غ", "ch" to "چ", "sh" to "ش",
            "zh" to "ژ", "aa" to "آ", "ee" to "ی", "oo" to "و",
            "ai" to "ے", "ay" to "ے", "au" to "و", "bh" to "بھ",
            "ph" to "پھ", "th" to "تھ", "dh" to "دھ", "jh" to "جھ",
            "rh" to "ڑھ"
        )
        for ((from, to) in digraphs) w = w.replace(from, to)
        val letters = mapOf(
            'a' to "ا", 'b' to "ب", 'c' to "ک", 'd' to "د", 'e' to "ے",
            'f' to "ف", 'g' to "گ", 'h' to "ہ", 'i' to "ی", 'j' to "ج",
            'k' to "ک", 'l' to "ل", 'm' to "م", 'n' to "ن", 'o' to "و",
            'p' to "پ", 'q' to "ق", 'r' to "ر", 's' to "س", 't' to "ت",
            'u' to "و", 'v' to "و", 'w' to "و", 'x' to "کس", 'y' to "ی",
            'z' to "ز"
        )
        return w.map { ch -> letters[ch] ?: ch.toString() }.joinToString("")
    }

    private val WORD_MAP = mapOf(
        "assalam-o-alaikum" to "السلام علیکم", "salam" to "سلام",
        "main" to "میں", "hoon" to "ہوں", "hai" to "ہے", "hain" to "ہیں",
        "tum" to "تم", "aap" to "آپ", "mera" to "میرا", "meri" to "میری",
        "ye" to "یہ", "yeh" to "یہ", "wo" to "وہ", "kya" to "کیا",
        "kaise" to "کیسے", "kaisi" to "کیسی", "lagi" to "لگی",
        "awaaz" to "آواز", "awaz" to "آواز", "mahar" to "مہر",
        "ho" to "ہو", "gaya" to "گیا", "gayi" to "گئی", "kar" to "کر",
        "karo" to "کرو", "diya" to "دیا", "di" to "دی", "raha" to "رہا",
        "rahi" to "رہی", "sun" to "سن", "bolo" to "بولو", "ruko" to "رکو",
        "theek" to "ٹھیک", "acha" to "اچھا", "achha" to "اچھا",
        "shukriya" to "شکریہ", "bhai" to "بھائی", "video" to "ویڈیو",
        "upload" to "اپ لوڈ", "youtube" to "یوٹیوب", "whatsapp" to "واٹس ایپ",
        "folder" to "فولڈر", "screen" to "اسکرین", "par" to "پر",
        "baaki" to "باقی", "tafseel" to "تفصیل", "abhi" to "ابھی",
        "aaj" to "آج", "kal" to "کل", "waqt" to "وقت", "time" to "وقت",
        "nahi" to "نہیں", "nahin" to "نہیں", "haan" to "ہاں",
        "khol" to "کھول", "kholo" to "کھولو", "bhejo" to "بھیجو",
        "bhej" to "بھیج", "dekho" to "دیکھو", "batao" to "بتاؤ",
        "chahiye" to "چاہیے", "sakta" to "سکتا", "sakti" to "سکتی",
        "liye" to "لیے", "mein" to "میں", "se" to "سے", "ko" to "کو",
        "ka" to "کا", "ki" to "کی", "ke" to "کے", "aur" to "اور",
        "bhi" to "بھی", "to" to "تو", "phir" to "پھر", "jab" to "جب",
        "agar" to "اگر", "lekin" to "لیکن", "is" to "اس", "us" to "اس",
        "ek" to "ایک", "aik" to "ایک", "do" to "دو", "teen" to "تین",
        "kaam" to "کام", "madad" to "مدد", "phone" to "فون",
        "mobile" to "موبائل", "internet" to "انٹرنیٹ", "game" to "گیم",
        "khelo" to "کھیلو", "score" to "اسکور", "battery" to "بیٹری",
        "torch" to "ٹارچ", "joke" to "لطیفہ", "sunao" to "سناؤ"
    )
}
