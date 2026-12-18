package os.mahar.ai

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * KOKORO TTS (hexgrad/Kokoro-82M, Apache-2.0) — v1.9 voice OPTION.
 * IMANDARI: Kokoro me URDU awaaz NAHI hai. Hindi awaazein hain
 * (hf_alpha aurat sid 31, hm_omega mard sid 33) — Urdu ke qareeb
 * tareen yahi hain. sherpa-onnx bundle text English/Chinese lexicon
 * se parhta hai, is liye Roman-Urdu jumlay Hindi awaaz me takreeban
 * saaf parhe jate hain, lekin Urdu lafz-ba-lafz perfect nahi.
 * Default awaaz Microsoft Uzma hi rehti hai jab tak user khud
 * Kokoro na chune. Model optional download ~132 MB, phir offline.
 */
object KokoroTts {

    const val SIZE_LABEL = "~132 MB"
    const val URL_BUNDLE =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/" +
            "tts-models/kokoro-int8-multi-lang-v1_0.tar.bz2"
    const val SID_FEMALE = 31 // hf_alpha (Hindi female)
    const val SID_MALE = 33   // hm_omega (Hindi male)

    private var tts: OfflineTts? = null
    private var track: AudioTrack? = null
    @Volatile private var speaking = false
    @Volatile private var generation = 0

    fun isSpeaking(): Boolean = speaking

    private fun root(ctx: Context) = File(ctx.filesDir, "kokoro")
    private fun find(ctx: Context, name: String): File? =
        root(ctx).takeIf { it.exists() }?.walkTopDown()
            ?.firstOrNull { it.name == name }
    private fun findDir(ctx: Context, name: String): File? =
        root(ctx).takeIf { it.exists() }?.walkTopDown()
            ?.firstOrNull { it.isDirectory && it.name == name }

    fun isDownloaded(ctx: Context): Boolean =
        find(ctx, "model.int8.onnx") != null ||
            find(ctx, "model.onnx") != null &&
            find(ctx, "voices.bin") != null &&
            find(ctx, "tokens.txt") != null

    fun download(ctx: Context, onProgress: (Int) -> Unit,
                 onDone: (Boolean, String) -> Unit) {
        // Data Bachao ON + Wi-Fi nahi = voice pack download roko
        if (!DataBachao.canBigDownload(ctx)) {
            onDone(false, DataBachao.BLOCKED_MSG)
            return
        }
        Thread {
            try {
                val tmp = File(ctx.cacheDir, "kokoro.tar.bz2")
                val conn = URL(URL_BUNDLE).openConnection()
                    as HttpURLConnection
                conn.instanceFollowRedirects = true
                conn.connectTimeout = 20000; conn.readTimeout = 120000
                if (conn.responseCode !in 200..299)
                    throw Exception("HTTP " + conn.responseCode)
                val total = conn.contentLengthLong
                conn.inputStream.use { input ->
                    FileOutputStream(tmp).use { out ->
                        val buf = ByteArray(64 * 1024)
                        var read = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n); read += n
                            if (total > 0)
                                onProgress((read * 100 / total).toInt())
                        }
                    }
                }
                onProgress(-1)
                val target = root(ctx).apply { mkdirs() }
                TarArchiveInputStream(BZip2CompressorInputStream(
                    BufferedInputStream(tmp.inputStream()))).use { tar ->
                    var entry = tar.nextEntry
                    while (entry != null) {
                        val outFile = File(target, entry.name)
                        if (outFile.canonicalPath.startsWith(
                                target.canonicalPath)) {
                            if (entry.isDirectory) outFile.mkdirs()
                            else {
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use {
                                    tar.copyTo(it) }
                            }
                        }
                        entry = tar.nextEntry
                    }
                }
                tmp.delete()
                release()
                if (isDownloaded(ctx))
                    onDone(true, "Kokoro awaaz tayyar hai 🎉 " +
                        "(Hindi awaaz hai, Urdu nahi — sun kar dekho)")
                else onDone(false, "Download ho gaya lekin files " +
                    "mukammal nahi milin. Dobara try karo.")
            } catch (e: Exception) {
                onDone(false, "Kokoro download nahi ho saka " +
                    "(${e.javaClass.simpleName}). Internet/Wi-Fi " +
                    "check karo — tab tak Uzma awaaz chalegi.")
            }
        }.start()
    }

    fun delete(ctx: Context) {
        stop(); release()
        try { root(ctx).deleteRecursively() } catch (e: Exception) { }
        if (Prefs.voiceChoice(ctx) == "kokoro")
            Prefs.setVoiceChoice(ctx, "uzma")
    }

    private fun release() {
        try { tts?.release() } catch (e: Exception) { }
        tts = null
    }

    fun stop() {
        generation++
        speaking = false
        try { track?.pause(); track?.flush(); track?.release() }
        catch (e: Exception) { }
        track = null
    }

    private fun engine(ctx: Context): OfflineTts? {
        if (tts != null) return tts
        val model = find(ctx, "model.int8.onnx")
            ?: find(ctx, "model.onnx") ?: return null
        val voices = find(ctx, "voices.bin") ?: return null
        val tokens = find(ctx, "tokens.txt") ?: return null
        val espeak = findDir(ctx, "espeak-ng-data") ?: return null
        val dict = findDir(ctx, "dict")
        val lexUs = find(ctx, "lexicon-us-en.txt")
        val lexZh = find(ctx, "lexicon-zh.txt")
        val lexicon = listOfNotNull(lexUs, lexZh)
            .joinToString(",") { it.absolutePath }
        return try {
            val config = OfflineTtsConfig(
                model = OfflineTtsModelConfig(
                    kokoro = OfflineTtsKokoroModelConfig(
                        model = model.absolutePath,
                        voices = voices.absolutePath,
                        tokens = tokens.absolutePath,
                        dataDir = espeak.absolutePath,
                        dictDir = dict?.absolutePath ?: "",
                        lexicon = lexicon
                    ),
                    numThreads = 2, provider = "cpu"
                ),
                maxNumSentences = 1
            )
            OfflineTts(config = config).also { tts = it }
        } catch (e: Exception) { null }
    }

    /** Bolo (background). Roman-Urdu saaf kar ke Hindi awaaz me. */
    fun speak(ctx: Context, text: String, male: Boolean = false): Boolean {
        val engine = engine(ctx) ?: return false
        val myGen = ++generation
        return try {
            val prepared = SpeechText.prepare(text)
            for (sentence in Voice.chunkSentences(prepared)) {
                if (myGen != generation) return true
                val spoken = romanUrduForKokoro(sentence)
                if (spoken.isBlank()) continue
                val audio = engine.generate(spoken,
                    sid = if (male) SID_MALE else SID_FEMALE,
                    speed = Prefs.ttsRate(ctx))
                if (audio.samples.isEmpty()) continue
                playPcm(SpeechText.normalizeGain(audio.samples),
                    audio.sampleRate, myGen)
                if (myGen == generation) Thread.sleep(90)
            }
            true
        } catch (e: Exception) { false }
    }

    /**
     * Roman-Urdu ko Kokoro (English lexicon + Hindi awaaz) ke liye
     * saaf karo: Urdu script hatao, aam alfaaz ki spelling aisi karo
     * jo English G2P qareeb parhe. Pure — unit test.
     */
    fun romanUrduForKokoro(text: String): String {
        var t = text.replace(Regex("[\\u0600-\\u06FF]"), " ")
        val map = linkedMapOf(
            "assalam-o-alaikum" to "as salaam alaikum",
            "assalamualaikum" to "as salaam alaikum",
            "shukriya" to "shukriya", "theek" to "theek",
            "nahi" to "nahee", "kya" to "kya", "hai" to "hai",
            "ho gaya" to "ho gaya", "karoon" to "karoon",
            "chahiye" to "chaahiye", "batao" to "bataao",
            "samajh" to "samajh", "awaaz" to "aawaaz",
            "kholo" to "kholo", "bhejo" to "bhejo",
            "chalega" to "chalega", "milega" to "milega",
            "zaroor" to "zaroor", "bilkul" to "bilkul",
            "dheere" to "dheere", "jaldi" to "jaldi")
        for ((k, v) in map)
            t = t.replace(Regex("(?i)\\b" + Regex.escape(k) + "\\b"), v)
        return t.replace(Regex("\\s+"), " ").trim()
    }

    private fun playPcm(samples: FloatArray, sampleRate: Int, myGen: Int) {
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
        audioTrack.write(samples, 0, samples.size,
            AudioTrack.WRITE_BLOCKING)
        if (myGen != generation) { speaking = false; return }
        audioTrack.play()
        // Barge-in par foran niklo (poora jumla sone ka intezaar nahi)
        var waited = 0L
        val durationMs = samples.size * 1000L / sampleRate + 80
        while (waited < durationMs && myGen == generation) {
            Thread.sleep(50); waited += 50
        }
        if (myGen == generation) speaking = false
    }
}
