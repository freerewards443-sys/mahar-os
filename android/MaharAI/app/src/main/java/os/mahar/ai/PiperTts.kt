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

    data class VoicePack(
        val id: String, val label: String, val desc: String,
        val sizeLabel: String, val bundleUrl: String?,
        val onnxUrl: String? = null, val jsonUrl: String? = null,
        val urdu: Boolean = true
    )

    val PACKS = listOf(
        VoicePack("aegis", "🌸 Aegis — aurat ki Urdu awaaz",
            "Neural female Urdu, sab se pyari. MIT license (mahwizzzz).",
            "~64 MB", null,
            onnxUrl = "https://huggingface.co/mahwizzzz/" +
                "piper-voice-ur-aegis-female/resolve/main/" +
                "ur_PK-aegis_female-medium.onnx",
            jsonUrl = "https://huggingface.co/mahwizzzz/" +
                "piper-voice-ur-aegis-female/resolve/main/" +
                "ur_PK-aegis_female-medium.onnx.json"),
        VoicePack("fasih", "🎙️ Fasih — mard ki Urdu awaaz",
            "Neural male Urdu. MIT license (rhasspy/piper-voices).",
            "~67 MB",
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/" +
                "tts-models/vits-piper-ur_PK-fasih-medium.tar.bz2"),
        VoicePack("jenny", "🇬🇧 Jenny — English female voice",
            "Natural British English. English jawabon ke liye.",
            "~64 MB",
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/" +
                "tts-models/vits-piper-en_GB-jenny_dioco-medium.tar.bz2",
            urdu = false)
    )

    private const val ESPEAK_URL =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/" +
            "tts-models/espeak-ng-data.tar.bz2"

    const val MODEL_URL =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/" +
            "tts-models/vits-piper-ur_PK-fasih-medium.tar.bz2"
    const val MODEL_SIZE_LABEL = "~64 MB"

    private var tts: OfflineTts? = null
    private var loadedVoice: String = ""
    private var track: AudioTrack? = null
    @Volatile private var speaking = false
    @Volatile private var generation = 0

    fun pack(id: String): VoicePack = PACKS.firstOrNull { it.id == id } ?: PACKS[0]
    fun selected(ctx: Context): VoicePack = pack(Prefs.piperVoice(ctx))

    private fun voicesRoot(ctx: Context) = File(ctx.filesDir, "piper-voices")
    fun dir(ctx: Context): File = File(voicesRoot(ctx), selected(ctx).id)
    private fun packDir(ctx: Context, id: String) = File(voicesRoot(ctx), id)
    /** Purani v1.5 wali jagah (fasih) — migration ke liye. */
    private fun legacyDir(ctx: Context) = File(ctx.filesDir, "piper-ur")

    private fun findFile(root: File, pred: (File) -> Boolean): File? =
        if (root.exists()) root.walkTopDown().firstOrNull(pred) else null

    private fun modelFile(ctx: Context, id: String): File? =
        findFile(packDir(ctx, id)) { it.isFile && it.extension == "onnx" }
            ?: if (id == "fasih") findFile(legacyDir(ctx)) {
                it.isFile && it.extension == "onnx" } else null

    private fun tokensFile(ctx: Context, id: String): File? =
        findFile(packDir(ctx, id)) { it.name == "tokens.txt" }
            ?: if (id == "fasih") findFile(legacyDir(ctx)) {
                it.name == "tokens.txt" } else null

    private fun espeakDir(ctx: Context): File? =
        findFile(voicesRoot(ctx)) {
            it.isDirectory && it.name == "espeak-ng-data" }
            ?: findFile(legacyDir(ctx)) {
                it.isDirectory && it.name == "espeak-ng-data" }

    fun isDownloaded(ctx: Context, id: String): Boolean =
        modelFile(ctx, id) != null && tokensFile(ctx, id) != null &&
            espeakDir(ctx) != null

    fun isDownloaded(ctx: Context): Boolean = isDownloaded(ctx, selected(ctx).id)

    fun isSpeaking(): Boolean = speaking

    private fun downloadFile(url: String, dest: File,
                             onProgress: (Int) -> Unit) {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 20000
        conn.readTimeout = 90000
        conn.instanceFollowRedirects = true
        if (conn.responseCode !in 200..299)
            throw Exception("HTTP " + conn.responseCode)
        val total = conn.contentLengthLong
        dest.parentFile?.mkdirs()
        conn.inputStream.use { input ->
            FileOutputStream(dest).use { out ->
                val buf = ByteArray(64 * 1024)
                var read = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    read += n
                    if (total > 0) onProgress((read * 100 / total).toInt())
                }
            }
        }
    }

    /** Piper JSON ke phoneme_id_map se sherpa tokens.txt banao. */
    fun tokensFromJson(jsonText: String): String {
        val map = org.json.JSONObject(jsonText)
            .optJSONObject("phoneme_id_map") ?: return ""
        val entries = mutableListOf<Pair<String, Int>>()
        val keys = map.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val ids = map.optJSONArray(k)
            if (ids != null && ids.length() > 0)
                entries.add(k to ids.optInt(0))
        }
        return entries.sortedBy { it.second }
            .joinToString("\n") { it.first + " " + it.second } + "\n"
    }

    private fun ensureEspeak(ctx: Context, onProgress: (Int) -> Unit) {
        if (espeakDir(ctx) != null) return
        val tmp = File(ctx.cacheDir, "espeak-ng-data.tar.bz2")
        downloadFile(ESPEAK_URL, tmp, onProgress)
        extractTarBz2(tmp, voicesRoot(ctx))
        tmp.delete()
    }

    /** Voice pack download. onProgress 0..100, -1 = files khul rahi hain. */
    fun downloadPack(ctx: Context, id: String, onProgress: (Int) -> Unit,
                     onDone: (Boolean, String) -> Unit) {
        // Data Bachao ON + Wi-Fi nahi = voice pack download roko
        if (!DataBachao.canBigDownload(ctx)) {
            onDone(false, DataBachao.BLOCKED_MSG)
            return
        }
        Thread {
            try {
                val pack = pack(id)
                val target = packDir(ctx, id)
                target.mkdirs()
                if (pack.bundleUrl != null) {
                    val tmp = File(ctx.cacheDir, "piper-$id.tar.bz2")
                    downloadFile(pack.bundleUrl, tmp, onProgress)
                    onProgress(-1)
                    extractTarBz2(tmp, target)
                    tmp.delete()
                } else {
                    // Direct ONNX + JSON (Aegis) — tokens JSON se bante hain
                    downloadFile(pack.onnxUrl!!,
                        File(target, "model.onnx"), onProgress)
                    onProgress(-1)
                    val jsonFile = File(target, "model.onnx.json")
                    downloadFile(pack.jsonUrl!!, jsonFile) { }
                    val tokens = tokensFromJson(jsonFile.readText())
                    if (tokens.isBlank()) throw Exception("tokens nahi bane")
                    File(target, "tokens.txt").writeText(tokens)
                    ensureEspeak(ctx, onProgress)
                }
                releaseEngine()
                if (isDownloaded(ctx, id)) {
                    Prefs.setPiperVoice(ctx, id)
                    Prefs.setPiperDefault(ctx, true)
                    onDone(true, pack.label + " tayyar hai 🎉")
                } else {
                    onDone(false, "Download ho gaya lekin files mukammal " +
                        "nahi milin. Dobara try karo.")
                }
            } catch (e: Exception) {
                onDone(false, "Download nahi ho saka " +
                    "(${e.javaClass.simpleName}). Internet check kar ke " +
                    "dobara try karo — tab tak Google awaaz chalegi.")
            }
        }.start()
    }

    fun download(ctx: Context, onProgress: (Int) -> Unit,
                 onDone: (Boolean, String) -> Unit) =
        downloadPack(ctx, selected(ctx).id, onProgress, onDone)

    private fun extractTarBz2(archive: File, target: File) {
        val canonicalTarget = target.canonicalPath
        TarArchiveInputStream(
            BZip2CompressorInputStream(
                BufferedInputStream(archive.inputStream()))).use { tar ->
            var entry = tar.nextEntry
            while (entry != null) {
                val outFile = File(target, entry.name)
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

    fun deletePack(ctx: Context, id: String) {
        stop()
        releaseEngine()
        try { packDir(ctx, id).deleteRecursively() } catch (e: Exception) { }
        if (id == "fasih") {
            try { legacyDir(ctx).deleteRecursively() } catch (e: Exception) { }
        }
        if (PACKS.none { isDownloaded(ctx, it.id) })
            Prefs.setPiperDefault(ctx, false)
    }

    fun delete(ctx: Context) = deletePack(ctx, selected(ctx).id)

    private fun releaseEngine() {
        try { tts?.release() } catch (e: Exception) { }
        tts = null
        loadedVoice = ""
    }

    private fun engine(ctx: Context): OfflineTts? {
        val id = selected(ctx).id
        if (tts != null && loadedVoice == id) return tts
        releaseEngine()
        val model = modelFile(ctx, id) ?: return null
        val tokens = tokensFile(ctx, id) ?: return null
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
            OfflineTts(config = config).also { tts = it; loadedVoice = id }
        } catch (e: Exception) { null }
    }

    /**
     * Bolo (background thread). Jumla-ba-jumla, darmiyan natural waqfa.
     * Return true agar Piper bola, false agar fallback chahiye.
     */
    fun speak(ctx: Context, text: String): Boolean {
        val engine = engine(ctx) ?: return false
        val pack = selected(ctx)
        val myGen = ++generation
        return try {
            val prepared = SpeechText.prepare(text)
            val sentences = Voice.chunkSentences(prepared)
            for ((i, sentence) in sentences.withIndex()) {
                if (myGen != generation) return true
                val spoken = if (pack.urdu) transliterate(sentence)
                    else sentence
                if (spoken.isBlank()) continue
                val audio = engine.generate(spoken, sid = 0,
                    speed = Prefs.ttsRate(ctx))
                if (audio.samples.isEmpty()) continue
                playPcm(SpeechText.normalizeGain(audio.samples),
                    audio.sampleRate, myGen)
                // Jumlon ke darmiyan saans jitna waqfa
                if (i < sentences.size - 1 && myGen == generation)
                    Thread.sleep(140)
            }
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
            val clean = raw.lowercase()
                .trim('.', ',', '!', '?', ';', ':', '"', '\'')
            val punct = raw.takeLastWhile { it in ".,!?;:" }
            wordToUrdu(clean) + punct
        }
    }

    private fun wordToUrdu(clean: String): String {
        if (clean.isBlank()) return clean
        WORD_MAP[clean]?.let { return it }
        // Hyphen wala lafz hissa-hissa: "video-wala", "subah-subah"
        if ('-' in clean) return clean.split("-")
            .joinToString(" ") { wordToUrdu(it) }
        // Suffix: stem dictionary me ho to jod do —
        // "kaamwala" -> کام والا, "logon" -> لوگوں, "baatein" -> باتیں
        for ((suffix, urduSuffix) in SUFFIXES) {
            if (clean.length > suffix.length + 2 &&
                clean.endsWith(suffix)) {
                val stem = clean.dropLast(suffix.length)
                WORD_MAP[stem]?.let { return "$it $urduSuffix" }
            }
        }
        return letterMap(clean)
    }

    private val SUFFIXES = listOf(
        "wala" to "والا", "wali" to "والی", "wale" to "والے",
        "ein" to "یں", "on" to "وں", "aan" to "اں")

    /** Urdu script -> Roman (echo gate: suna Urdu, bola Roman tha). */
    fun urduToRoman(text: String): String {
        val reverse = WORD_MAP.entries
            .groupBy({ it.value }, { it.key })
            .mapValues { it.value.first() }
        return text.split(Regex("\\s+")).joinToString(" ") { raw ->
            val clean = raw.trim('.', ',', '!', '?', '۔', '،')
            reverse[clean] ?: clean
        }
    }

    private fun letterMap(word: String): String {
        // Sirf tab badlo jab lafz Roman Urdu jaisa lage (vowels hon)
        if (!word.any { it in "aeiou" }) return word
        var w = word
        val digraphs = listOf(
            "chh" to "چھ", "kh" to "خ", "gh" to "غ", "ch" to "چ", "sh" to "ش",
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
        "torch" to "ٹارچ", "joke" to "لطیفہ", "sunao" to "سناؤ",
        "kuch" to "کچھ", "sab" to "سب", "bohat" to "بہت", "bahut" to "بہت",
        "zyada" to "زیادہ", "kam" to "کم", "pehle" to "پہلے",
        "baad" to "بعد", "phir" to "پھر", "ab" to "اب", "jab" to "جب",
        "kyun" to "کیوں", "kyunki" to "کیونکہ", "kaun" to "کون",
        "kahan" to "کہاں", "kab" to "کب", "kitna" to "کتنا",
        "kitni" to "کتنی", "kaisa" to "کیسا", "kaisay" to "کیسے",
        "tumhara" to "تمہارا", "tumhari" to "تمہاری", "aapka" to "آپ کا",
        "aapki" to "آپ کی", "hamara" to "ہمارا", "unka" to "ان کا",
        "uski" to "اس کی", "iski" to "اس کی", "uska" to "اس کا",
        "iska" to "اس کا", "mujhe" to "مجھے", "tumhein" to "تمہیں",
        "aapko" to "آپ کو", "hamein" to "ہمیں", "use" to "اسے",
        "ise" to "اسے", "koi" to "کوئی", "har" to "ہر", "dusra" to "دوسرا",
        "dusri" to "دوسری", "pehla" to "پہلا", "pehli" to "پہلی",
        "naya" to "نیا", "nayi" to "نئی", "purana" to "پرانا",
        "bada" to "بڑا", "badi" to "بڑی", "chhota" to "چھوٹا",
        "chhoti" to "چھوٹی", "achhi" to "اچھی", "bura" to "برا",
        "sahi" to "صحیح", "galat" to "غلط", "ghalat" to "غلط",
        "zaroor" to "ضرور", "shayad" to "شاید", "bilkul" to "بالکل",
        "sirf" to "صرف", "bhi" to "بھی", "hi" to "ہی", "na" to "نہ",
        "mat" to "مت", "chaho" to "چاہو", "chahta" to "چاہتا",
        "chahti" to "چاہتی", "sakta" to "سکتا", "sakte" to "سکتے",
        "hoga" to "ہوگا", "hogi" to "ہوگی", "honge" to "ہوں گے",
        "tha" to "تھا", "thi" to "تھی", "thay" to "تھے",
        "karna" to "کرنا", "karne" to "کرنے", "karke" to "کر کے",
        "hona" to "ہونا", "hone" to "ہونے", "jana" to "جانا",
        "aana" to "آنا", "aaya" to "آیا", "aayi" to "آئی",
        "gaye" to "گئے", "chala" to "چلا", "chali" to "چلی",
        "lagao" to "لگاؤ", "laga" to "لگا", "lagi" to "لگی",
        "rakho" to "رکھو", "rakha" to "رکھا", "lo" to "لو",
        "do" to "دو", "de" to "دے", "dena" to "دینا",
        "lena" to "لینا", "mil" to "مل", "mila" to "ملا",
        "mili" to "ملی", "milega" to "ملے گا", "chalega" to "چلے گا",
        "chalegi" to "چلے گی", "bata" to "بتا", "bataya" to "بتایا",
        "suno" to "سنو", "suna" to "سنا", "dekha" to "دیکھا",
        "dekhi" to "دیکھی", "samajh" to "سمجھ", "samjho" to "سمجھو",
        "socho" to "سوچو", "jaano" to "جانو", "pata" to "پتا",
        "khabar" to "خبر", "baat" to "بات", "baatein" to "باتیں",
        "din" to "دن", "raat" to "رات", "subah" to "صبح",
        "shaam" to "شام", "dopahar" to "دوپہر", "hafta" to "ہفتہ",
        "mahina" to "مہینہ", "saal" to "سال", "ghar" to "گھر",
        "bazaar" to "بازار", "sheher" to "شہر", "log" to "لوگ",
        "aadmi" to "آدمی", "aurat" to "عورت", "bacha" to "بچہ",
        "dost" to "دوست", "naam" to "نام", "jagah" to "جگہ",
        "tarah" to "طرح", "taraf" to "طرف", "saath" to "ساتھ",
        "bina" to "بنا", "andar" to "اندر", "bahar" to "باہر",
        "upar" to "اوپر", "neeche" to "نیچے", "aage" to "آگے",
        "peeche" to "پیچھے", "paas" to "پاس", "door" to "دور",
        "settings" to "سیٹنگز", "button" to "بٹن", "option" to "آپشن",
        "photo" to "فوٹو", "tasveer" to "تصویر", "message" to "پیغام",
        "call" to "کال", "number" to "نمبر", "rupay" to "روپے",
        "paisa" to "پیسہ", "paisay" to "پیسے", "feesad" to "فیصد",
        "masalan" to "مثلاً", "waghera" to "وغیرہ", "yani" to "یعنی",
        "asal" to "اصل", "sach" to "سچ", "jhoot" to "جھوٹ",
        "khush" to "خوش", "pareshan" to "پریشان", "masla" to "مسئلہ",
        "hal" to "حل", "tareeqa" to "طریقہ", "koshish" to "کوشش",
        "meherbani" to "مہربانی", "maafi" to "معافی", "mubarak" to "مبارک",
        "allah" to "اللہ", "inshallah" to "ان شاء اللہ",
        "mashallah" to "ماشاء اللہ", "alhamdulillah" to "الحمدللہ",
        // Roz-marra + assistant alfaaz (v2.4 voice enhance)
        "zindagi" to "زندگی", "duniya" to "دنیا", "dil" to "دل",
        "mohabbat" to "محبت", "khushi" to "خوشی", "gham" to "غم",
        "umeed" to "امید", "khwab" to "خواب", "soch" to "سوچ",
        "samajhdaar" to "سمجھدار", "mehnat" to "محنت",
        "kamiyabi" to "کامیابی", "kamyabi" to "کامیابی",
        "naakaami" to "ناکامی", "mushkil" to "مشکل", "asaan" to "آسان",
        "aasan" to "آسان", "zaroorat" to "ضرورت", "faida" to "فائدہ",
        "nuqsan" to "نقصان", "qeemat" to "قیمت", "sasta" to "سستا",
        "mehnga" to "مہنگا", "muft" to "مفت", "free" to "فری",
        "chaar" to "چار", "paanch" to "پانچ", "chhe" to "چھ",
        "saat" to "سات", "aath" to "آٹھ", "nau" to "نو",
        "das" to "دس", "bees" to "بیس", "tees" to "تیس",
        "chaalees" to "چالیس", "pachaas" to "پچاس", "sau" to "سو",
        "hazaar" to "ہزار", "lakh" to "لاکھ", "crore" to "کروڑ",
        "dollar" to "ڈالر", "cent" to "سینٹ", "minute" to "منٹ",
        "ghanta" to "گھنٹہ", "ghante" to "گھنٹے", "second" to "سیکنڈ",
        "january" to "جنوری", "february" to "فروری", "march" to "مارچ",
        "april" to "اپریل", "may" to "مئی", "june" to "جون",
        "july" to "جولائی", "august" to "اگست", "september" to "ستمبر",
        "october" to "اکتوبر", "november" to "نومبر",
        "december" to "دسمبر", "peer" to "پیر", "mangal" to "منگل",
        "budh" to "بدھ", "jumeraat" to "جمعرات", "juma" to "جمعہ",
        "hafta" to "ہفتہ", "itwaar" to "اتوار", "tareekh" to "تاریخ",
        "app" to "ایپ", "file" to "فائل", "download" to "ڈاؤن لوڈ",
        "install" to "انسٹال", "update" to "اپ ڈیٹ",
        "version" to "ورژن", "link" to "لنک", "password" to "پاس ورڈ",
        "account" to "اکاؤنٹ", "channel" to "چینل", "page" to "پیج",
        "post" to "پوسٹ", "share" to "شیئر", "like" to "لائک",
        "comment" to "کمنٹ", "subscribe" to "سبسکرائب",
        "notification" to "نوٹیفکیشن", "alarm" to "الارم",
        "reminder" to "ریمنڈر", "note" to "نوٹ", "list" to "لسٹ",
        "search" to "سرچ", "browser" to "براؤزر", "camera" to "کیمرہ",
        "gallery" to "گیلری", "music" to "موسیقی", "gaana" to "گانا",
        "khabrein" to "خبریں", "mausam" to "موسم", "baarish" to "بارش",
        "garmi" to "گرمی", "sardi" to "سردی", "hawa" to "ہوا",
        "paani" to "پانی", "khana" to "کھانا", "chai" to "چائے",
        "roti" to "روٹی", "daal" to "دال", "sabzi" to "سبزی",
        "gosht" to "گوشت", "doodh" to "دودھ", "cheeni" to "چینی",
        "namak" to "نمک", "dawai" to "دوائی", "hospital" to "ہسپتال",
        "doctor" to "ڈاکٹر", "mareez" to "مریض", "sehat" to "صحت",
        "thakaan" to "تھکان", "neend" to "نیند", "jaag" to "جاگ",
        "utho" to "اٹھو", "baitho" to "بیٹھو", "chalo" to "چلو",
        "aao" to "آؤ", "jao" to "جاؤ", "khao" to "کھاؤ",
        "piyo" to "پیو", "khelo" to "کھیلو", "parho" to "پڑھو",
        "likho" to "لکھو", "seekho" to "سیکھو", "sikhao" to "سکھاؤ",
        "samjhao" to "سمجھاؤ", "dikhao" to "دکھاؤ", "bulao" to "بلاؤ",
        "chalao" to "چلاؤ", "band" to "بند", "khula" to "کھلا",
        "shuru" to "شروع", "khatam" to "ختم", "mukammal" to "مکمل",
        "tayyar" to "تیار", "jaldi" to "جلدی", "aaram" to "آرام",
        "sabar" to "صبر", "intezaar" to "انتظار", "koshish" to "کوشش",
        "hukum" to "حکم", "ijazat" to "اجازت", "mana" to "منع",
        "pasand" to "پسند", "napasand" to "ناپسند", "behtar" to "بہتر",
        "behtareen" to "بہترین", "khaas" to "خاص", "aam" to "عام",
        "zaroori" to "ضروری", "muhim" to "اہم", "aham" to "اہم",
        "sawaal" to "سوال", "jawab" to "جواب", "masla" to "مسئلہ",
        "ghalti" to "غلطی", "sahi" to "صحیح", "theek" to "ٹھیک",
        "chahte" to "چاہتے", "chaahiye" to "چاہیے",
        "aayega" to "آئے گا", "aayegi" to "آئے گی",
        "jayega" to "جائے گا", "karega" to "کرے گا",
        "karegi" to "کرے گی", "hoga" to "ہوگا", "milegi" to "ملے گی",
        "rahega" to "رہے گا", "rahegi" to "رہے گی",
        "logon" to "لوگوں", "bachon" to "بچوں", "doston" to "دوستوں",
        "gharon" to "گھروں", "dinon" to "دنوں", "saalon" to "سالوں",
        "assistant" to "اسسٹنٹ", "mahar" to "مہر", "ai" to "اے آئی",
        "online" to "آن لائن", "offline" to "آف لائن",
        "natural" to "قدرتی", "quality" to "معیار"
    )
}

/**
 * Bolne se pehle text ki tayyari: emoji/markdown/brackets saaf,
 * numbers (lakh/crore tak) alfaaz me, paisa/waqt/tareekh natural,
 * punctuation waqfon me — awaaz insaan jaisi lage, robot jaisi nahi.
 * Pure logic, unit-tested (VoiceEnhanceTest).
 */
object SpeechText {

    private val MONTHS = listOf("January", "February", "March", "April",
        "May", "June", "July", "August", "September", "October",
        "November", "December")

    fun prepare(text: String): String {
        var s = text
        // Urdu/Arabic digits -> English digits (aage alfaaz banein ge)
        s = s.map { ch ->
            when (ch) {
                in '۰'..'۹' -> '0' + (ch - '۰')
                in '٠'..'٩' -> '0' + (ch - '٠')
                else -> ch
            }
        }.joinToString("")
        // Markdown link [text](url) -> sirf text; bare link -> "link"
        s = s.replace(Regex("\\[([^\\]]+)\\]\\([^)]*\\)"), "$1")
        s = s.replace(Regex("https?://\\S+"), "link")
        s = s.replace(Regex("[*_#`>~]"), "")
        s = s.replace(Regex("[\\uD83C-\\uDBFF\\uDC00-\\uDFFF\\u2600-\\u27BF\\uFE0F]"), "")
        s = s.replace("\n", ". ")
        // Brackets: andar ka text rakho, halka waqfa do. Quotes saaf.
        s = s.replace(Regex("[\\(\\[\\{]"), ", ")
            .replace(Regex("[\\)\\]\\}]"), ", ")
            .replace(Regex("[\"'“”‘’«»]"), "")
        // Tareekh pehle (warna slash/time rules bigaad dein ge)
        s = Regex("\\b(\\d{4})-(\\d{1,2})-(\\d{1,2})\\b").replace(s) { m ->
            dateWords(m.groupValues[3].toInt(), m.groupValues[2].toInt(),
                m.groupValues[1].toInt())
        }
        s = Regex("\\b(\\d{1,2})[/-](\\d{1,2})[/-](\\d{4})\\b").replace(s) { m ->
            dateWords(m.groupValues[1].toInt(), m.groupValues[2].toInt(),
                m.groupValues[3].toInt())
        }
        s = Regex("(?i)\\b(\\d{1,2})\\s+(jan|feb|mar|apr|may|jun|jul|aug|" +
            "sep|sept|oct|nov|dec)[a-z]*\\.?\\s+(\\d{4})\\b").replace(s) { m ->
            dateWords(m.groupValues[1].toInt(),
                monthIndex(m.groupValues[2]), m.groupValues[3].toInt())
        }
        s = Regex("(?i)\\b(jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|" +
            "nov|dec)[a-z]*\\.?\\s+(\\d{1,2}),?\\s+(\\d{4})\\b").replace(s) { m ->
            dateWords(m.groupValues[2].toInt(),
                monthIndex(m.groupValues[1]), m.groupValues[3].toInt())
        }
        // Waqt am/pm ke saath, phir 24-ghante wala
        s = Regex("(?i)\\b(\\d{1,2}):(\\d{2})\\s*(a\\.?m\\.?|p\\.?m\\.?)\\b")
            .replace(s) { m ->
                val pm = m.groupValues[3].lowercase().startsWith("p")
                timeWords(m.groupValues[1].toInt(),
                    m.groupValues[2].toInt(), pm)
            }
        s = Regex("\\b(\\d{1,2}):(\\d{2})\\b").replace(s) { m ->
            timeWords24(m.groupValues[1].toInt(), m.groupValues[2].toInt())
        }
        // Paisa: $1,500.50 / Rs 1,500 / 1500 rupees / €50 / £50
        s = Regex("\\$\\s*([\\d,]+(?:\\.\\d{1,2})?)").replace(s) { m ->
            moneyWords(m.groupValues[1], "dollar", "cent")
        }
        s = Regex("(?i)\\b(?:Rs\\.?|PKR)\\s*([\\d,]+(?:\\.\\d{1,2})?)")
            .replace(s) { m -> moneyWords(m.groupValues[1], "rupay", "paisay") }
        s = Regex("([\\d,]+(?:\\.\\d{1,2})?)\\s*(?i:rupees|rupay|PKR)\\b")
            .replace(s) { m -> moneyWords(m.groupValues[1], "rupay", "paisay") }
        s = Regex("€\\s*([\\d,]+(?:\\.\\d{1,2})?)").replace(s) { m ->
            moneyWords(m.groupValues[1], "euro", "cent")
        }
        s = Regex("£\\s*([\\d,]+(?:\\.\\d{1,2})?)").replace(s) { m ->
            moneyWords(m.groupValues[1], "pound", "pence")
        }
        // "5 lakh" / "2.5 crore" / "3 hazaar" — unit qaim, number alfaaz
        s = Regex("(?i)\\b(\\d[\\d,]*(?:\\.\\d+)?)\\s*(lakh|crore|hazaar|" +
            "arab)\\b").replace(s) { m ->
            decimalWords(m.groupValues[1]) + " " +
                m.groupValues[2].lowercase()
        }
        // Feesad decimal samet: 50.5%
        s = Regex("(\\d[\\d,]*(?:\\.\\d+)?)\\s*%").replace(s) { m ->
            decimalWords(m.groupValues[1]) + " feesad"
        }
        // Fractions: 1/2 aadha, 1/4 chauthai, baaki "x bata y"
        s = Regex("\\b(\\d+)\\s*/\\s*(\\d+)\\b").replace(s) { m ->
            val a = m.groupValues[1].toIntOrNull() ?: 0
            val b = m.groupValues[2].toIntOrNull() ?: 0
            when {
                a == 1 && b == 2 -> "aadha"
                a == 1 && b == 4 -> "chauthai"
                a == 3 && b == 4 -> "teen chauthai"
                b in 1..99999 && a in 0..99999 ->
                    numberWords(a) + " bata " + numberWords(b)
                else -> m.value
            }
        }
        // Ordinals: 1st pehla, 2nd dusra, 3rd teesra, 4th chautha...
        s = Regex("(?i)\\b(\\d+)(st|nd|rd|th)\\b").replace(s) { m ->
            ordinalWords(m.groupValues[1].toIntOrNull() ?: 0)
        }
        // Mukhaffaf (abbreviations)
        val abbr = listOf(
            "(?i)\\be\\.g\\." to "masalan", "(?i)\\bi\\.e\\." to "yani",
            "(?i)\\betc\\." to "waghera", "(?i)\\bDr\\." to "doctor",
            "(?i)\\bMr\\." to "mister", "(?i)\\bMrs\\." to "missis",
            "(?i)\\bProf\\." to "professor", "(?i)\\bvs\\." to "muqabla",
            "(?i)\\bapprox\\." to "taqreeban", "(?i)\\bgovt\\." to "hukoomat",
            "(?i)\\bdept\\." to "department", "(?i)\\binfo\\b" to "maloomat",
            "(?i)\\bqty\\b" to "miqdaar", "(?i)\\bno\\.\\s*(\\d)" to "number $1")
        for ((pattern, replacement) in abbr)
            s = s.replace(Regex(pattern), replacement)
        s = s.replace("&", " aur ").replace(" + ", " jama ")
            .replace(" = ", " barabar ")
        // Decimal numbers: 3.14 -> teen dashamlav ek chaar
        s = Regex("\\b\\d[\\d,]*\\.\\d+\\b").replace(s) { m ->
            decimalWords(m.value)
        }
        // Aam numbers alfaaz me — lakh/crore/arab tak (Long)
        s = Regex("\\b\\d[\\d,]*\\b").replace(s) { m ->
            val n = m.value.replace(",", "").toLongOrNull()
            if (n != null && n in 0..999_999_999L) numberWords(n)
            else m.value
        }
        // Colon = waqfa (waqt upar handle ho chuka), semicolon qaim
        // (SSML us par lamba break deta hai), dash bhi waqfa
        s = s.replace(Regex("\\s*:\\s*"), ", ")
        s = s.replace(" — ", ", ").replace(" - ", ", ")
        // Punctuation naram + saaf
        s = s.replace(Regex("\\.{3,}"), ". ")
        s = s.replace(Regex("!+"), "!").replace(Regex("\\?+"), "?")
        s = s.replace(Regex(",\\s*,"), ",")
            .replace(Regex("\\.\\s*\\."), ".")
            .replace(Regex(",\\s*\\."), ".")
            .replace(Regex("\\s+([.,!?;])"), "$1")
            .replace(Regex("^[,.;:\\s]+"), "")
        s = s.replace(Regex("\\s+"), " ").trim()
        return s
    }

    private fun monthIndex(name: String): Int = when (
        name.lowercase().take(3)) {
        "jan" -> 1; "feb" -> 2; "mar" -> 3; "apr" -> 4; "may" -> 5
        "jun" -> 6; "jul" -> 7; "aug" -> 8; "sep" -> 9; "oct" -> 10
        "nov" -> 11; else -> 12
    }

    private fun dateWords(day: Int, month: Int, year: Int): String {
        if (day !in 1..31 || month !in 1..12) return "$day $month $year"
        return numberWords(day) + " " + MONTHS[month - 1] + " " +
            numberWords(year.toLong())
    }

    /** 5:30 pm -> paanch baj kar tees minute shaam; 5:00 pm -> paanch baje shaam */
    private fun timeWords(h12: Int, min: Int, pm: Boolean): String {
        val h = if (h12 == 0) 12 else h12
        val period = when {
            !pm && h == 12 -> "raat"
            !pm -> "subah"
            h == 12 -> "dopahar"
            h in 1..4 -> "dopahar"
            h in 5..7 -> "shaam"
            else -> "raat"
        }
        return if (min == 0) numberWords(h) + " baje " + period
        else numberWords(h) + " baj kar " + numberWords(min) +
            " minute " + period
    }

    /** 14:30 -> do baj kar tees minute dopahar */
    private fun timeWords24(h: Int, min: Int): String {
        if (h !in 0..23 || min !in 0..59) return "$h $min"
        val pm = h >= 12
        val h12 = when { h == 0 -> 12; h > 12 -> h - 12; else -> h }
        return timeWords(h12, min, pm)
    }

    private fun moneyWords(amount: String, unit: String,
                           subUnit: String): String {
        val parts = amount.replace(",", "").split(".")
        val whole = parts[0].toLongOrNull() ?: return amount
        var out = numberWords(whole) + " " + unit
        if (parts.size > 1) {
            val sub = parts[1].padEnd(2, '0').take(2).toIntOrNull() ?: 0
            if (sub > 0) out += " " + numberWords(sub) + " " + subUnit
        }
        return out
    }

    /** "2.5" -> do dashamlav paanch (point ke baad har digit alag) */
    fun decimalWords(value: String): String {
        val clean = value.replace(",", "")
        if ('.' !in clean)
            return clean.toLongOrNull()?.let { numberWords(it) } ?: value
        val (whole, frac) = clean.split(".", limit = 2)
        val wholeWords = whole.toLongOrNull()?.let { numberWords(it) }
            ?: whole
        val fracWords = frac.map { ch ->
            if (ch.isDigit()) ONES[ch - '0'] else ch.toString()
        }.joinToString(" ")
        return "$wholeWords dashamlav $fracWords"
    }

    fun ordinalWords(n: Int): String = when (n) {
        1 -> "pehla"; 2 -> "dusra"; 3 -> "teesra"; 4 -> "chautha"
        5 -> "paanchwan"; 6 -> "chhata"; 7 -> "saatwan"; 8 -> "aathwan"
        9 -> "nauwan"; 10 -> "daswan"
        else -> if (n in 11..99999) numberWords(n) + "wan" else n.toString()
    }

    /**
     * PCM gain normalize: peak target (0.92) tak uthao, clipping nahi.
     * Piper/Kokoro ki dabbi awaaz buland + saaf. Pure, unit-tested.
     */
    fun normalizeGain(samples: FloatArray,
                      target: Float = 0.92f): FloatArray {
        if (samples.isEmpty()) return samples
        var peak = 0f
        for (v in samples) {
            val a = kotlin.math.abs(v)
            if (a > peak) peak = a
        }
        if (peak <= 0.01f || peak >= target) return samples
        val gain = (target / peak).coerceAtMost(3.0f)
        return FloatArray(samples.size) {
            (samples[it] * gain).coerceIn(-1f, 1f)
        }
    }

    private val ONES = listOf("sifar", "ek", "do", "teen", "chaar", "paanch",
        "chhe", "saat", "aath", "nau", "das", "gyarah", "barah", "terah",
        "chaudah", "pandrah", "solah", "satrah", "atharah", "unnees",
        "bees", "ikkees", "baees", "taees", "chaubees", "pachchees",
        "chhabbees", "sattaees", "athaaees", "untees", "tees", "iktees",
        "battees", "taintees", "chauntees", "paintees", "chhattees",
        "saintees", "artees", "untaalees", "chaalees", "iktaalees",
        "bayaalees", "taintaalees", "chavalees", "paitaalees", "chhiyaalees",
        "saintaalees", "artaalees", "unchaas", "pachaas", "ikyaavan",
        "baavan", "tirpan", "chauvan", "pachpan", "chhappan", "sattaavan",
        "athaavan", "unsath", "saath", "iksath", "baasath", "tirsath",
        "chausath", "painsath", "chhiyaasath", "sarsath", "arsath",
        "unhattar", "sattar", "ikhattar", "bahattar", "tihattar",
        "chauhattar", "pachhattar", "chhihattar", "sathattar", "athhattar",
        "unaasi", "assi", "ikyaasi", "bayaasi", "tiraasi", "chauraasi",
        "pachaasi", "chhiyaasi", "sattaasi", "athaasi", "nawaasi",
        "nawway", "ikyaanway", "baanway", "tiraanway", "chauraanway",
        "pachaanway", "chhiyaanway", "sattaanway", "athaanway",
        "ninaanway")

    fun numberWords(n: Int): String = numberWords(n.toLong())

    /** Desi gintee: hazaar -> lakh -> crore -> arab. */
    fun numberWords(n: Long): String {
        if (n < 0) return "minus " + numberWords(-n)
        if (n < 100) return ONES[n.toInt()]
        if (n < 1000) {
            val r = (n % 100).toInt()
            return ONES[(n / 100).toInt()] + " sau" +
                if (r > 0) " " + ONES[r] else ""
        }
        val scales = listOf(
            10_000_000L to "crore", 100_000L to "lakh",
            1_000L to "hazaar")
        if (n >= 1_000_000_000L) {
            val arab = n / 1_000_000_000L
            val r = n % 1_000_000_000L
            return numberWords(arab) + " arab" +
                if (r > 0) " " + numberWords(r) else ""
        }
        for ((value, name) in scales) {
            if (n >= value) {
                val head = n / value
                val r = n % value
                return numberWords(head) + " " + name +
                    if (r > 0) " " + numberWords(r) else ""
            }
        }
        return n.toString()
    }
}
