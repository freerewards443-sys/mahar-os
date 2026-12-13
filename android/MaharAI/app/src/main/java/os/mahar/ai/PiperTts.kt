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
                playPcm(audio.samples, audio.sampleRate, myGen)
                // Jumlon ke darmiyan saans jitna waqfa
                if (i < sentences.size - 1 && myGen == generation)
                    Thread.sleep(220)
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
        "mashallah" to "ماشاء اللہ", "alhamdulillah" to "الحمدللہ"
    )
}

/**
 * Bolne se pehle text ki tayyari: emoji/markdown saaf, numbers alfaaz me,
 * punctuation natural waqfon me — awaaz insaan jaisi lage, robot jaisi nahi.
 */
object SpeechText {

    fun prepare(text: String): String {
        var s = text
        // Markdown / links / emoji saaf
        s = s.replace(Regex("https?://\\S+"), "")
        s = s.replace(Regex("[*_#`>~]"), "")
        s = s.replace(Regex("[\\uD83C-\\uDBFF\\uDC00-\\uDFFF\\u2600-\\u27BF\\uFE0F]"), "")
        s = s.replace("\n", ". ")
        // Aam mukhaffaf
        s = s.replace(Regex("\\bRs\\.?\\s*(\\d+)"), "$1 rupay")
        s = s.replace(Regex("\\bPKR\\s*(\\d+)"), "$1 rupay")
        s = s.replace("%", " feesad")
        s = s.replace(Regex("\\be\\.g\\."), "masalan")
        s = s.replace(Regex("\\betc\\."), "waghera")
        // Waqt 14:30 -> alfaaz
        s = Regex("\\b(\\d{1,2}):(\\d{2})\\b").replace(s) { m ->
            val h = m.groupValues[1].toIntOrNull() ?: 0
            val min = m.groupValues[2].toIntOrNull() ?: 0
            numberWords(h) + " baj kar " + numberWords(min) + " minute"
        }
        // Numbers alfaaz me (0..99999)
        s = Regex("\\b\\d[\\d,]*\\b").replace(s) { m ->
            val n = m.value.replace(",", "").toIntOrNull()
            if (n != null && n in 0..99999) numberWords(n) else m.value
        }
        // Punctuation waqfay: zyada dots/! naram karo
        s = s.replace(Regex("\\.{3,}"), ". ")
        s = s.replace(Regex("!+"), "!")
        s = s.replace(Regex("\\?+"), "?")
        s = s.replace(" — ", ", ").replace(" - ", ", ")
        s = s.replace(Regex("\\s+"), " ").trim()
        s = s.replace(Regex("\\.\\s*\\."), ".")
        return s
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

    fun numberWords(n: Int): String {
        if (n < 100) return ONES[n]
        if (n < 1000) {
            val h = n / 100
            val r = n % 100
            return ONES[h] + " sau" + if (r > 0) " " + ONES[r] else ""
        }
        if (n < 100000) {
            val t = n / 1000
            val r = n % 1000
            return numberWords(t) + " hazaar" +
                if (r > 0) " " + numberWords(r) else ""
        }
        return n.toString()
    }
}
