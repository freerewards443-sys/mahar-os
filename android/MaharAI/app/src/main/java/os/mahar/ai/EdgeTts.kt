package os.mahar.ai

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.audiofx.LoudnessEnhancer
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import javax.net.ssl.SSLSocketFactory
import kotlin.concurrent.thread

/**
 * Online neural Urdu awaaz — Microsoft Uzma (aurat) / Asad (mard), ur-PK.
 *
 * Rasta 1 (default, bina key): Edge Read Aloud service (wahi jo Microsoft
 * Edge browser istemal karta hai), WebSocket protocol edge-tts (rany2,
 * MIT) ke current tareeqe par — Sec-MS-GEC v2 token, clock-skew par
 * Date header se correction aur aik retry.
 * Rasta 2: user apni Azure Speech free-tier key lagaye to official
 * Azure endpoint (key Keystore-encrypted rehti hai).
 * Dono fail / internet na ho to Voice.kt Piper/Google par gir jata hai —
 * khamoshi kabhi nahi.
 *
 * Sach jo Settings me bhi likha hai: online awaaz ke liye internet
 * chahiye aur bolne wala text Microsoft ki service ko jata hai.
 *
 * Jumla-ba-jumla streaming: pehla jumla bajta hai jab ke dusra ban raha
 * hota hai. Audio cache hota hai — wahi jumla dobara foran bajta hai.
 * Barge-in: stop() MediaPlayer + network dono foran band karta hai.
 */
object EdgeTts {

    /** 96kbit — 48k se saaf, data phir bhi halka (~12KB/sec). */
    const val OUTPUT_FORMAT = "audio-24khz-96kbitrate-mono-mp3"
    /** SSML/volume badle to purana cache khud bekaar — key me shamil. */
    const val SSML_VERSION = "v2-96k-breaks-gain"

    const val VOICE_UZMA = "ur-PK-UzmaNeural"
    const val VOICE_ASAD = "ur-PK-AsadNeural"

    private const val HOST = "speech.platform.bing.com"
    private const val PATH = "/consumer/speech/synthesize/readaloud/edge/v1"
    // Edge Read Aloud ka public trusted client token (edge-tts MIT me
    // documented hai) — ye kisi user ki private key nahi hai.
    private const val TRUSTED_TOKEN = "6A5AA1D4EAFF4E9FB37E23D68491D6F4"
    private const val CHROMIUM = "143.0.3650.75"
    private const val GEC_VERSION = "2-$CHROMIUM"

    @Volatile private var speaking = false
    @Volatile private var generation = 0
    @Volatile private var clockSkewSec = 0L
    private var player: MediaPlayer? = null
    // Prefetch 2 ahead = aik saath 3 connections; stop() sab band kare.
    private val activeSockets =
        java.util.Collections.synchronizedSet(mutableSetOf<Socket>())

    fun isSpeaking(): Boolean = speaking

    fun stop() {
        generation++
        speaking = false
        synchronized(activeSockets) {
            activeSockets.forEach { try { it.close() } catch (e: Exception) { } }
            activeSockets.clear()
        }
        try { player?.stop() } catch (e: Exception) { }
        try { player?.release() } catch (e: Exception) { }
        player = null
    }

    // ---------- SSML / prosody (pure, unit-tested) ----------

    /** Rate slider (0.7..1.3) -> Edge prosody percent, natural default -3%. */
    fun ratePercent(rate: Float): Int =
        ((rate - 1.0f) * 100).toInt().coerceIn(-40, 40) - 3

    /** Pitch slider (0.7..1.4) -> Hz offset, default 0 = asal awaaz. */
    fun pitchHz(pitch: Float): Int =
        ((pitch - 1.0f) * 40).toInt().coerceIn(-20, 25)

    fun signed(v: Int, unit: String): String =
        (if (v >= 0) "+" else "") + v + unit

    fun xmlEscape(text: String): String = text
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;").replace("'", "&apos;")
        .filter { it.code >= 0x20 || it == '\n' || it == '\t' }

    /** ur-PK-UzmaNeural -> Microsoft ka long-form voice naam. */
    fun longVoiceName(voice: String): String {
        val m = Regex("^([a-z]{2,})-([A-Z]{2,})-(.+Neural)$").matchEntire(voice)
            ?: return voice
        return "Microsoft Server Speech Text to Speech Voice " +
            "(${m.groupValues[1]}-${m.groupValues[2]}, ${m.groupValues[3]})"
    }

    /**
     * Natural saans: comma par halka, semicolon/colon par zyada waqfa.
     * Escape PEHLE, phir break tags — user text SSML nahi ban sakta.
     */
    fun ssmlBody(text: String): String {
        // Break jagah pehle placeholder se nishan lagao, phir escape —
        // warna &lt; ke semicolon par bhi break ghus jata hai (SSML toot-ta hai)
        var t = text
            .replace(Regex(";\\s*"), ";\uE001")
            .replace(Regex(":\\s+"), ":\uE002")
            .replace(Regex(",\\s*"), ",\uE003")
            .replace(Regex("([.!?۔])\\s+"), "$1\uE004")
        t = xmlEscape(t)
        return t.replace("\uE001", " <break time='220ms'/> ")
            .replace("\uE002", " <break time='200ms'/> ")
            .replace("\uE003", " <break time='160ms'/> ")
            .replace("\uE004", " <break time='260ms'/> ")
    }

    fun buildSsml(text: String, voice: String, rate: Float, pitch: Float): String =
        "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' " +
            "xml:lang='en-US'><voice name='${longVoiceName(voice)}'>" +
            // volume +12%: sab jumlay aik jitni buland, dabbi awaaz nahi
            "<prosody pitch='${signed(pitchHz(pitch), "Hz")}' " +
            "rate='${signed(ratePercent(rate), "%")}' volume='+12%'>" +
            ssmlBody(text) + "</prosody></voice></speak>"

    /** Cache key: format/SSML version shamil — purani 48k file na baje. */
    fun cacheKey(voice: String, rate: Float, pitch: Float,
                 text: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest("$SSML_VERSION|$OUTPUT_FORMAT|$voice|$rate|$pitch|$text"
                .toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    fun jsTimestamp(nowMs: Long = System.currentTimeMillis()): String {
        val fmt = SimpleDateFormat(
            "EEE MMM dd yyyy HH:mm:ss 'GMT+0000 (Coordinated Universal Time)'",
            Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date(nowMs))
    }

    // ---------- Sec-MS-GEC v2 token (edge-tts MIT protocol) ----------

    private fun i(v: Long): Int = v.toInt()
    private val SHA_INITIAL = intArrayOf(
        i(0x6A09E667), i(0xBB67AE85), i(0x3C6EF372), i(0xA54FF53A),
        i(0x510E527F), i(0x9B05688C), i(0x1F83D9AB), i(0x5BE0CD19))
    private val SHA_STATE = intArrayOf(
        i(0xFD9FBEA2), i(0x91243CE7), i(0xBE499094), i(0xCD2E1E0A),
        i(0x6C006F49), i(0x04BD35AB), i(0xFEB0A7E4), i(0x03EFFBD2))
    private val SHA_SCHEDULE = intArrayOf(
        i(0xEB24BF9E), i(0x1558691F), i(0xA0C09EE2), i(0x0CFA32BA),
        i(0xA622EE8C), i(0xD1DD9491), i(0xC0DD25A0), i(0xF9E70AB6),
        i(0xF0C31573), i(0x7058CE4E), i(0x7188E606), i(0x00E5AB33),
        i(0xD258B060), i(0x72766564))
    private val SHA_K = longArrayOf(
        0x428A2F98, 0x71374491, 0xB5C0FBCF, 0xE9B5DBA5, 0x3956C25B,
        0x59F111F1, 0x923F82A4, 0xAB1C5ED5, 0xD807AA98, 0x12835B01,
        0x243185BE, 0x550C7DC3, 0x72BE5D74, 0x80DEB1FE, 0x9BDC06A7,
        0xC19BF174, 0xE49B69C1, 0xEFBE4786, 0x0FC19DC6, 0x240CA1CC,
        0x2DE92C6F, 0x4A7484AA, 0x5CB0A9DC, 0x76F988DA, 0x983E5152,
        0xA831C66D, 0xB00327C8, 0xBF597FC7, 0xC6E00BF3, 0xD5A79147,
        0x06CA6351, 0x14292967, 0x27B70A85, 0x2E1B2138, 0x4D2C6DFC,
        0x53380D13, 0x650A7354, 0x766A0ABB, 0x81C2C92E, 0x92722C85,
        0xA2BFE8A1, 0xA81A664B, 0xC24B8B70, 0xC76C51A3, 0xD192E819,
        0xD6990624, 0xF40E3585, 0x106AA070, 0x19A4C116, 0x1E376C08,
        0x2748774C, 0x34B0BCB5, 0x391C0CB3, 0x4ED8AA4A, 0x5B9CCA4F,
        0x682E6FF3, 0x748F82EE, 0x78A5636F, 0x84C87814, 0x8CC70208,
        0x90BEFFFA, 0xA4506CEB, 0xBEF9A3F7, 0xC67178F2)
        .map { it.toInt() }.toIntArray()
    private val SHA_K_BLOCK = SHA_K.copyOf().also { it[14] = i(0xC9DC06A7) }
    private const val SIGMA0_ADJ = 0x059C0B80
    private const val SIGMA1_ADJ = 0x000B92C0

    private val CS64_COEFF = arrayOf(
        intArrayOf(i(0xE82E91B1), i(0xB32700D0)),
        intArrayOf(i(0x44DE24C6), i(0x88DFF51D)),
        intArrayOf(i(0x3BEB65BC), i(0x29514038)),
        intArrayOf(i(0xC89C5933), i(0xB328CBDF)),
        intArrayOf(i(0x8D1EC211), i(0xD405B4D5)),
        intArrayOf(i(0x314EF5D5), i(0x26E55F3C)),
        intArrayOf(i(0xE92491B1), i(0x607801C6)),
        intArrayOf(i(0xF0A5B9D5), i(0x82B2C1FB)),
        intArrayOf(i(0x06064CF3), i(0xFA51A3DA)),
        intArrayOf(i(0xDA79FA60), i(0x207CC464)),
        intArrayOf(i(0xBED20560), i(0x3C3C74F3)),
        intArrayOf(i(0x89F9C9F8), i(0xD2D14B61)),
        intArrayOf(i(0x35FA38C6), i(0xBB04A2C1)),
        intArrayOf(i(0xCB49E3C6), i(0xC5626167)))
    private const val CS64_FACTOR = 0x82893933L
    private const val CS64_ADJ0 = 0xF2F90B1AL
    private const val CS64_ADJ1 = 0x0B1A0000L

    private fun rol16(v: Int): Int = (v shl 16) or (v ushr 16)

    private fun wordsLe4Even(data: ByteArray): MutableList<Int> {
        val padded = data + ByteArray((-data.size) and 3)
        if (padded.isEmpty()) return mutableListOf()
        val words = mutableListOf<Int>()
        var o = 0
        while (o < padded.size) {
            words.add((padded[o].toInt() and 0xFF) or
                ((padded[o + 1].toInt() and 0xFF) shl 8) or
                ((padded[o + 2].toInt() and 0xFF) shl 16) or
                ((padded[o + 3].toInt() and 0xFF) shl 24))
            o += 4
        }
        if (words.size % 2 == 1) words.add(0)
        return words
    }

    private fun sigma0(v: Int): Int =
        (v ushr 7) xor (v shl 25) xor (v ushr 18) xor (v shl 14) xor (v ushr 3)

    private fun sigma1(v: Int): Int =
        (v ushr 17) xor (v shl 15) xor (v ushr 19) xor (v shl 13) xor (v ushr 10)

    private fun rotr(v: Int, n: Int): Int = (v ushr n) or (v shl (32 - n))

    private fun shaRounds(state: IntArray, words: List<Int>,
                          firstRound: Int): IntArray {
        var a = state[0]; var b = state[1]; var c = state[2]; var d = state[3]
        var e = state[4]; var f = state[5]; var g = state[6]; var h = state[7]
        val k = if (firstRound == 14) SHA_K_BLOCK else SHA_K
        for (idx in firstRound until 64) {
            val s1 = rotr(e, 6) xor rotr(e, 11) xor rotr(e, 25)
            val ch = (e and f) xor (e.inv() and g)
            val t1 = h + s1 + ch + k[idx] + words[idx]
            val s0 = rotr(a, 2) xor rotr(a, 13) xor rotr(a, 22)
            val maj = (a and b) xor (a and c) xor (b and c)
            val t2 = s0 + maj
            h = g; g = f; f = e; e = d + t1
            d = c; c = b; b = a; a = t1 + t2
        }
        return intArrayOf(a, b, c, d, e, f, g, h)
    }

    private fun expandSchedule(words: MutableList<Int>, firstWord: Int) {
        for (idx in firstWord until 64) {
            val x = words[idx - 2]
            val y = words[idx - 15]
            words.add(sigma1(x) + words[idx - 7] + sigma0(y) + words[idx - 16])
        }
    }

    private fun shaInit(data: ByteArray): IntArray {
        val words = MutableList(14) { 0 }
        words.add(((data[0].toInt() and 0xFF) shl 16) or
            ((data[1].toInt() and 0xFF) shl 8) or (data[2].toInt() and 0xFF))
        words.add(((data[3].toInt() and 0xFF) shl 24) or
            ((data[4].toInt() and 0xFF) shl 16) or
            ((data[5].toInt() and 0xFF) shl 8) or (data[6].toInt() and 0xFF))
        for (idx in 16 until 30) {
            var value = SHA_SCHEDULE[idx - 16]
            if (idx - 2 >= 14) {
                value += if (idx == 16) sigma1(words[idx - 2]) xor SIGMA1_ADJ
                    else sigma1(words[idx - 2])
            }
            if (idx - 7 >= 14) value += words[idx - 7]
            if (idx - 15 >= 14) {
                value += if (idx == 29) sigma0(words[idx - 15]) xor SIGMA0_ADJ
                    else sigma0(words[idx - 15])
            }
            words.add(value)
        }
        words.add(sigma1(words[28]) + words[23] + sigma0(words[15]) +
            words[14] + i(0xC9DC06A7) - SHA_K[14])
        expandSchedule(words, 31)
        val working = shaRounds(SHA_STATE, words, 14)
        return IntArray(8) { SHA_INITIAL[it] + working[it] }
    }

    private fun shaDigest(data: ByteArray): ByteArray {
        require(data.size >= 7)
        val length = 57 + data.size
        val padZeros = (55 - length) % 64
        val padded = ByteArrayOutputStream()
        padded.write(data, 7, data.size - 7)
        padded.write(0x80)
        repeat((padZeros + 64) % 64) { padded.write(0) }
        val bitLen = length * 8L
        for (shift in 56 downTo 0 step 8) {
            padded.write(((bitLen ushr shift) and 0xFF).toInt())
        }
        val bytes = padded.toByteArray()
        var state = shaInit(data.copyOfRange(0, 7))
        var offset = 0
        while (offset < bytes.size) {
            val words = mutableListOf<Int>()
            for (w in 0 until 16) {
                val o = offset + w * 4
                words.add(((bytes[o].toInt() and 0xFF) shl 24) or
                    ((bytes[o + 1].toInt() and 0xFF) shl 16) or
                    ((bytes[o + 2].toInt() and 0xFF) shl 8) or
                    (bytes[o + 3].toInt() and 0xFF))
            }
            expandSchedule(words, 16)
            val working = shaRounds(state, words, 0)
            state = IntArray(8) { state[it] + working[it] }
            offset += 64
        }
        val out = ByteArray(32)
        for (w in 0 until 8) {
            out[w * 4] = (state[w] ushr 24).toByte()
            out[w * 4 + 1] = (state[w] ushr 16).toByte()
            out[w * 4 + 2] = (state[w] ushr 8).toByte()
            out[w * 4 + 3] = state[w].toByte()
        }
        return out
    }

    private fun u32(v: Int): Long = v.toLong() and 0xFFFFFFFFL

    private fun cs64Digest(data: ByteArray, digest: ByteArray): Pair<Int, Int> {
        fun le32(o: Int): Int = (digest[o].toInt() and 0xFF) or
            ((digest[o + 1].toInt() and 0xFF) shl 8) or
            ((digest[o + 2].toInt() and 0xFF) shl 16) or
            ((digest[o + 3].toInt() and 0xFF) shl 24)
        val keyA = le32(0) or 1
        val keyB = le32(4) or 1
        val factors = longArrayOf(
            (u32(keyA) * CS64_FACTOR) and 0xFFFFFFFFL,
            (u32(keyB) * CS64_FACTOR) and 0xFFFFFFFFL)
        val terms = mutableListOf<Long>()
        val offsets = mutableListOf<Long>()
        for ((idx, coeff) in CS64_COEFF.withIndex()) {
            terms.add((u32(coeff[0]) * factors[idx % 2]) and 0xFFFFFFFFL)
            offsets.add(u32(coeff[1]))
        }
        val words = wordsLe4Even(byteArrayOf(0) + data)
        for ((idx, word) in words.withIndex()) {
            var term = u32(word) * u32(if (idx % 2 == 0) keyA else keyB)
            var offset = u32(rol16(word)) *
                (if (idx % 2 == 0) 0xEF0569FBL else 0xC31713DBL)
            if (idx == 0) {
                term += CS64_ADJ0 * factors[0]
                offset += CS64_ADJ1
            }
            terms.add(term and 0xFFFFFFFFL)
            offsets.add(offset and 0xFFFFFFFFL)
        }
        var swapAcc = 0L
        var swapLast = 0L
        var state = 0L
        var acc = 0L
        var idx = 0
        while (idx < terms.size) {
            val x = terms[idx]
            val y = terms[idx + 1]
            var t = u32(rol16(((offsets[idx] + x) and 0xFFFFFFFFL).toInt()))
            var q = (t * 0x76F50F34L) and 0xFFFFFFFFL
            swapAcc += (u32(rol16(q.toInt())) * 0xC3EFEA97L + q) and 0xFFFFFFFFL
            t = u32(rol16(((offsets[idx + 1] + y) and 0xFFFFFFFFL).toInt()))
            q = (t * 0x1881CE3CL) and 0xFFFFFFFFL
            swapLast = (u32(rol16(q.toInt())) * 0x35BD1EC9L + q) and 0xFFFFFFFFL
            swapAcc = (swapAcc + swapLast) and 0xFFFFFFFFL
            state = (state * u32(keyA) + x) and 0xFFFFFFFFL
            state = (u32(rol16(state.toInt())) * 0xCF98B111L) and 0xFFFFFFFFL
            state = (u32(rol16(state.toInt())) * 0x87085B9FL) and 0xFFFFFFFFL
            state = (u32(rol16(state.toInt())) * 0x12CEB96DL) and 0xFFFFFFFFL
            state = (u32(rol16(state.toInt())) * 0x257E1D83L) and 0xFFFFFFFFL
            acc += state
            t = (state * u32(keyB) + y) and 0xFFFFFFFFL
            t = (u32(rol16(t.toInt())) * 0xA27416F5L) and 0xFFFFFFFFL
            t = (u32(rol16(t.toInt())) * 0xD38396FFL) and 0xFFFFFFFFL
            state = (u32(rol16(t.toInt())) * 0x7C932B89L) and 0xFFFFFFFFL
            state = (u32(rol16(state.toInt())) * 0xBFA49F69L) and 0xFFFFFFFFL
            acc = (acc + state) and 0xFFFFFFFFL
            idx += 2
        }
        return (swapLast xor state).toInt() to (swapAcc xor acc).toInt()
    }

    private fun hexUpper(bytes: ByteArray): String =
        bytes.joinToString("") { "%02X".format(it) }

    /** Sec-MS-GEC v2 token: "<16 hex>-<64 hex>", 5-minute window. */
    fun generateToken(unixSeconds: Long): String {
        var ticks = unixSeconds + 11644473600L
        ticks -= ticks % 300
        ticks *= 10_000_000L
        val data = "$ticks$TRUSTED_TOKEN".toByteArray(Charsets.US_ASCII)
        val digest = shaDigest(data)
        val (csA, csB) = cs64Digest(data, digest)
        val csBytes = ByteArray(8)
        for ((w, value) in listOf(csA, csB).withIndex()) {
            csBytes[w * 4] = value.toByte()
            csBytes[w * 4 + 1] = (value ushr 8).toByte()
            csBytes[w * 4 + 2] = (value ushr 16).toByte()
            csBytes[w * 4 + 3] = (value ushr 24).toByte()
        }
        return hexUpper(csBytes) + "-" + hexUpper(digest)
    }

    fun currentToken(): String = generateToken(
        System.currentTimeMillis() / 1000 + clockSkewSec)

    // ---------- WebSocket client (framework only, no library) ----------

    private class WsConnection(val socket: Socket) {
        private val input = BufferedInputStream(socket.getInputStream())
        private val output = socket.getOutputStream()
        private val random = SecureRandom()
        private var fragmentOpcode = -1
        private var fragmentData = ByteArrayOutputStream()

        fun handshake(host: String, path: String): Pair<Int, Map<String, String>> {
            val keyBytes = ByteArray(16).also { random.nextBytes(it) }
            val key = android.util.Base64.encodeToString(
                keyBytes, android.util.Base64.NO_WRAP)
            val muid = ByteArray(16).also { random.nextBytes(it) }
            val request = "GET $path HTTP/1.1\r\n" +
                "Host: $host\r\n" +
                "Upgrade: websocket\r\n" +
                "Connection: Upgrade\r\n" +
                "Sec-WebSocket-Key: $key\r\n" +
                "Sec-WebSocket-Version: 13\r\n" +
                "User-Agent: Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
                "AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/143.0.0.0 Safari/537.36 Edg/143.0.0.0\r\n" +
                "Origin: chrome-extension://jdiccldimpdaibmpdkjnbmckianbfold\r\n" +
                "Pragma: no-cache\r\n" +
                "Cache-Control: no-cache\r\n" +
                "Cookie: muid=${hexUpper(muid)};\r\n" +
                "Accept-Encoding: gzip, deflate, br, zstd\r\n" +
                "Accept-Language: en-US,en;q=0.9\r\n\r\n"
            output.write(request.toByteArray(Charsets.US_ASCII))
            output.flush()
            val head = StringBuilder()
            var matched = 0
            while (matched < 4) {
                val b = input.read()
                if (b < 0) break
                head.append(b.toChar())
                matched = when {
                    b == '\r'.code && (matched == 0 || matched == 2) -> matched + 1
                    b == '\n'.code && (matched == 1 || matched == 3) -> matched + 1
                    else -> 0
                }
                if (head.length > 16384) break
            }
            val lines = head.toString().split("\r\n")
            val status = lines.firstOrNull()
                ?.split(" ")?.getOrNull(1)?.toIntOrNull() ?: 0
            val headers = mutableMapOf<String, String>()
            for (line in lines.drop(1)) {
                val colon = line.indexOf(':')
                if (colon > 0) headers[line.substring(0, colon).trim()
                    .lowercase()] = line.substring(colon + 1).trim()
            }
            return status to headers
        }

        fun sendText(text: String) {
            val data = text.toByteArray(Charsets.UTF_8)
            val mask = ByteArray(4).also { random.nextBytes(it) }
            val out = ByteArrayOutputStream()
            out.write(0x81)
            when {
                data.size < 126 -> out.write(0x80 or data.size)
                data.size < 65536 -> {
                    out.write(0x80 or 126)
                    out.write(data.size ushr 8)
                    out.write(data.size and 0xFF)
                }
                else -> {
                    out.write(0x80 or 127)
                    for (shift in 56 downTo 0 step 8) {
                        out.write(((data.size.toLong() ushr shift) and 0xFF).toInt())
                    }
                }
            }
            out.write(mask)
            for (idx in data.indices) {
                out.write(data[idx].toInt() xor mask[idx % 4].toInt())
            }
            output.write(out.toByteArray())
            output.flush()
        }

        private fun readExact(n: Int): ByteArray {
            val buf = ByteArray(n)
            var read = 0
            while (read < n) {
                val count = input.read(buf, read, n - read)
                if (count < 0) throw Exception("connection band ho gayi")
                read += count
            }
            return buf
        }

        /** Agla mukammal message: opcode to payload. Ping ka jawab khud. */
        fun receive(): Pair<Int, ByteArray> {
            while (true) {
                val b0 = input.read()
                val b1 = input.read()
                if (b0 < 0 || b1 < 0) throw Exception("connection band ho gayi")
                val fin = b0 and 0x80 != 0
                val opcode = b0 and 0x0F
                val masked = b1 and 0x80 != 0
                var length = (b1 and 0x7F).toLong()
                if (length == 126L) {
                    val ext = readExact(2)
                    length = (((ext[0].toInt() and 0xFF) shl 8) or
                        (ext[1].toInt() and 0xFF)).toLong()
                } else if (length == 127L) {
                    val ext = readExact(8)
                    length = 0
                    for (byte in ext) {
                        length = (length shl 8) or (byte.toInt() and 0xFF).toLong()
                    }
                }
                if (length > 8 * 1024 * 1024) throw Exception("frame bohat bara")
                val maskKey = if (masked) readExact(4) else null
                val payload = readExact(length.toInt())
                if (maskKey != null) {
                    for (idx in payload.indices) {
                        payload[idx] = (payload[idx].toInt() xor
                            maskKey[idx % 4].toInt()).toByte()
                    }
                }
                when (opcode) {
                    9 -> { // ping -> pong
                        try { sendPong(payload) } catch (e: Exception) { }
                        continue
                    }
                    10 -> continue
                    0 -> { // continuation
                        fragmentData.write(payload)
                        if (fin) {
                            val done = fragmentOpcode to fragmentData.toByteArray()
                            fragmentOpcode = -1
                            fragmentData = ByteArrayOutputStream()
                            return done
                        }
                    }
                    else -> {
                        if (fin) return opcode to payload
                        fragmentOpcode = opcode
                        fragmentData.write(payload)
                    }
                }
            }
        }

        private fun sendPong(payload: ByteArray) {
            val mask = ByteArray(4).also { random.nextBytes(it) }
            val out = ByteArrayOutputStream()
            out.write(0x8A)
            out.write(0x80 or payload.size)
            out.write(mask)
            for (idx in payload.indices) {
                out.write(payload[idx].toInt() xor mask[idx % 4].toInt())
            }
            output.write(out.toByteArray())
            output.flush()
        }

        fun close() {
            try { socket.close() } catch (e: Exception) { }
        }
    }

    // ---------- Synthesis ----------

    private fun synthesizeEdge(ssml: String): ByteArray {
        var lastError: Exception? = null
        for (attempt in 0..1) {
            val connectionId = UUID.randomUUID().toString().replace("-", "")
            val path = "$PATH?TrustedClientToken=$TRUSTED_TOKEN" +
                "&ConnectionId=$connectionId" +
                "&Sec-MS-GEC=${currentToken()}" +
                "&Sec-MS-GEC-Version=$GEC_VERSION"
            var ws: WsConnection? = null
            var socketRef: Socket? = null
            try {
                val socket = SSLSocketFactory.getDefault()
                    .createSocket(HOST, 443) as Socket
                socket.soTimeout = 20000
                socketRef = socket
                activeSockets.add(socket)
                ws = WsConnection(socket)
                val (status, headers) = ws.handshake(HOST, path)
                if (status != 101) {
                    // 403 = clock skew ho sakta hai; server Date se theek karo
                    val date = headers["date"]
                    if (status == 403 && date != null && attempt == 0) {
                        parseHttpDate(date)?.let { serverSec ->
                            clockSkewSec = serverSec -
                                System.currentTimeMillis() / 1000
                        }
                        lastError = Exception("HTTP 403")
                        continue
                    }
                    throw Exception("HTTP $status")
                }
                val ts = jsTimestamp()
                ws.sendText(
                    "X-Timestamp:$ts\r\n" +
                        "Content-Type:application/json; charset=utf-8\r\n" +
                        "Path:speech.config\r\n\r\n" +
                        "{\"context\":{\"synthesis\":{\"audio\":{" +
                        "\"metadataoptions\":{\"sentenceBoundaryEnabled\":\"true\"," +
                        "\"wordBoundaryEnabled\":\"false\"}," +
                        "\"outputFormat\":\"$OUTPUT_FORMAT\"" +
                        "}}}}\r\n")
                val requestId = UUID.randomUUID().toString().replace("-", "")
                ws.sendText(
                    "X-RequestId:$requestId\r\n" +
                        "Content-Type:application/ssml+xml\r\n" +
                        "X-Timestamp:${ts}Z\r\n" +
                        "Path:ssml\r\n\r\n" + ssml)
                val audio = ByteArrayOutputStream()
                while (true) {
                    val (opcode, payload) = ws.receive()
                    when (opcode) {
                        2 -> {
                            if (payload.size > 2) {
                                val headerLen =
                                    ((payload[0].toInt() and 0xFF) shl 8) or
                                        (payload[1].toInt() and 0xFF)
                                val start = 2 + headerLen
                                if (start < payload.size) {
                                    audio.write(payload, start,
                                        payload.size - start)
                                }
                            }
                        }
                        1 -> {
                            val text = String(payload, Charsets.UTF_8)
                            if (text.contains("Path:turn.end")) {
                                if (audio.size() == 0) {
                                    throw Exception("audio nahi aya")
                                }
                                return audio.toByteArray()
                            }
                        }
                        8 -> throw Exception("service ne connection band ki")
                    }
                }
            } catch (e: Exception) {
                lastError = e
                if (attempt == 1) throw e
                Thread.sleep(600)
            } finally {
                ws?.close()
                socketRef?.let { activeSockets.remove(it) }
            }
        }
        throw lastError ?: Exception("online awaaz fail")
    }

    private fun parseHttpDate(date: String): Long? = try {
        val fmt = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("GMT")
        fmt.parse(date)?.time?.div(1000)
    } catch (e: Exception) { null }

    /** Azure Speech (user ki apni free-tier key) — official rasta. */
    private fun synthesizeAzure(ctx: Context, ssml: String): ByteArray {
        val key = Prefs.apiKey(ctx, "azure")
        val region = Prefs.azureRegion(ctx).ifBlank { "eastus" }
        val url = URL("https://$region.tts.speech.microsoft.com" +
            "/cognitiveservices/v1")
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 12000
        conn.readTimeout = 25000
        conn.doOutput = true
        conn.setRequestProperty("Ocp-Apim-Subscription-Key", key)
        conn.setRequestProperty("Content-Type", "application/ssml+xml")
        conn.setRequestProperty("X-Microsoft-OutputFormat",
            OUTPUT_FORMAT)
        conn.setRequestProperty("User-Agent", "MaharAI")
        conn.outputStream.use { it.write(ssml.toByteArray(Charsets.UTF_8)) }
        if (conn.responseCode !in 200..299) {
            throw Exception("Azure HTTP " + conn.responseCode)
        }
        return conn.inputStream.use { it.readBytes() }
    }

    fun hasAzureKey(ctx: Context): Boolean =
        Prefs.apiKey(ctx, "azure").isNotBlank()

    /** Aik jumla -> MP3 bytes (cache ke saath). Background thread par chalao. */
    fun synthesize(ctx: Context, urduText: String, voice: String): ByteArray {
        val rate = Prefs.ttsRate(ctx)
        val pitch = Prefs.ttsPitch(ctx)
        val key = cacheKey(voice, rate, pitch, urduText)
        val cacheDir = File(ctx.cacheDir, "edge-tts").apply { mkdirs() }
        val cacheFile = File(cacheDir, "$key.mp3")
        if (cacheFile.isFile && cacheFile.length() > 1000) {
            return cacheFile.readBytes()
        }
        val ssml = buildSsml(urduText, voice, rate, pitch)
        val audio = if (hasAzureKey(ctx)) {
            try {
                synthesizeAzure(ctx, ssml).also {
                    Prefs.setVoiceStatus(ctx,
                        "Microsoft Azure (tumhari key) — online ✅")
                }
            } catch (e: Exception) {
                synthesizeEdge(ssml)
            }
        } else {
            synthesizeEdge(ssml).also {
                Prefs.setVoiceStatus(ctx,
                    "Microsoft online awaaz (Uzma/Asad) ✅")
            }
        }
        try {
            cacheFile.writeBytes(audio)
            trimCache(cacheDir)
        } catch (e: Exception) { }
        return audio
    }

    private fun trimCache(dir: File) {
        try {
            val files = dir.listFiles()?.sortedBy { it.lastModified() }
                ?: return
            var total = files.sumOf { it.length() }
            for (file in files) {
                if (total <= 24 * 1024 * 1024) break
                total -= file.length()
                file.delete()
            }
        } catch (e: Exception) { }
    }

    // ---------- Playback (sentence streaming) ----------

    /**
     * Bolo (background thread). Prefetch 2 jumlay aage: pehla bajte
     * waqt aglay do ban rahe hote hain — darmiyan khamoshi nahi.
     * Return true agar online awaaz boli; false = fallback chahiye.
     */
    fun speak(ctx: Context, text: String, voice: String): Boolean {
        val myGen = ++generation
        speaking = true
        return try {
            val prepared = SpeechText.prepare(text)
            val sentences = Voice.chunkSentences(prepared)
                .map { PiperTts.transliterate(it) }
                .filter { it.isNotBlank() }
            if (sentences.isEmpty()) return false
            val n = sentences.size
            val ready = arrayOfNulls<ByteArray>(n)
            val errors = arrayOfNulls<Exception>(n)
            val workers = arrayOfNulls<Thread>(n)
            fun prefetch(idx: Int) {
                if (idx !in 0 until n || workers[idx] != null) return
                workers[idx] = thread {
                    try {
                        ready[idx] = synthesize(ctx, sentences[idx], voice)
                    } catch (e: Exception) {
                        errors[idx] = e
                    }
                }
            }
            // Pehla jumla main thread par, aglay do saath saath peeche
            prefetch(1); prefetch(2)
            for (index in 0 until n) {
                if (myGen != generation) return true
                prefetch(index + 1); prefetch(index + 2)
                val audio = if (index == 0) {
                    synthesize(ctx, sentences[0], voice)
                } else {
                    workers[index]?.join(25000)
                    ready[index] ?: errors[index]?.let { throw it }
                        ?: synthesize(ctx, sentences[index], voice)
                }
                playMp3(ctx, audio, myGen)
                // Jumlon ke darmiyan sirf saans bhar waqfa (pehle 160ms)
                if (index < n - 1 && myGen == generation) Thread.sleep(70)
            }
            true
        } catch (e: Exception) {
            if (myGen == generation) {
                Prefs.setVoiceStatus(ctx,
                    "Online awaaz nahi chali (${e.message ?: "masla"}) — " +
                        "offline awaaz istemal ho rahi hai")
            }
            false
        } finally {
            if (myGen == generation) speaking = false
        }
    }

    private fun playMp3(ctx: Context, audio: ByteArray, myGen: Int) {
        // Har jumlay ki apni file — prefetch ke saath takrao nahi
        val tmp = File.createTempFile("edge-tts-", ".mp3", ctx.cacheDir)
        tmp.writeBytes(audio)
        val mp = MediaPlayer()
        player = mp
        var enhancer: LoudnessEnhancer? = null
        try {
            mp.setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build())
            mp.setDataSource(tmp.absolutePath)
            mp.prepare()
            mp.setVolume(1.0f, 1.0f)
            // Halka gain (+3dB): dabbi recording bhi saaf buland sune,
            // clipping nahi (SSML volume ke saath mil kar normal level).
            try {
                enhancer = LoudnessEnhancer(mp.audioSessionId).apply {
                    setTargetGain(300)
                    enabled = true
                }
            } catch (e: Exception) { enhancer = null }
            if (myGen != generation) return
            mp.start()
            val duration = mp.duration.coerceAtLeast(0)
            var waited = 0
            while (waited < duration + 150 && myGen == generation) {
                Thread.sleep(40)
                waited += 40
                if (!mp.isPlaying && waited > 200) break
            }
        } finally {
            try { enhancer?.release() } catch (e: Exception) { }
            try { mp.release() } catch (e: Exception) { }
            if (player === mp) player = null
            try { tmp.delete() } catch (e: Exception) { }
        }
    }

}
