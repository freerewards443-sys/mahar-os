package os.mahar.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Voice enhance: SpeechText / transliteration / SSML / echo gate. */
class VoiceEnhanceTest {

    @Test fun lakhCroreNumbers() {
        assertEquals("ek lakh", SpeechText.numberWords(100_000L))
        assertEquals("ek lakh pachaas hazaar",
            SpeechText.numberWords(150_000L))
        assertEquals("do crore pachaas lakh",
            SpeechText.numberWords(25_000_000L))
        assertEquals("ek arab", SpeechText.numberWords(1_000_000_000L))
        val s = SpeechText.prepare("Qeemat 1,50,000 hai aur 5 lakh alag")
        assertTrue(s, s.contains("ek lakh pachaas hazaar"))
        assertTrue(s, s.contains("paanch lakh"))
    }

    @Test fun decimalsAndPercent() {
        assertEquals("teen dashamlav ek chaar",
            SpeechText.decimalWords("3.14"))
        val s = SpeechText.prepare("Rating 4.5 hai, 50.5% log khush")
        assertTrue(s, s.contains("chaar dashamlav paanch"))
        assertTrue(s, s.contains("pachaas dashamlav paanch feesad"))
    }

    @Test fun moneyWords() {
        val s = SpeechText.prepare("Bill \$1,500.50 aur Rs 2,000 aya")
        assertTrue(s, s.contains("ek hazaar paanch sau dollar"))
        assertTrue(s, s.contains("pachaas cent"))
        assertTrue(s, s.contains("do hazaar rupay"))
        assertTrue(SpeechText.prepare("Sirf 750 rupees")
            .contains("saat sau pachaas rupay"))
    }

    @Test fun timeAmPmAnd24h() {
        assertTrue(SpeechText.prepare("Meeting 5:30 pm hai")
            .contains("paanch baj kar tees minute shaam"))
        assertTrue(SpeechText.prepare("Alarm 6:00 am")
            .contains("chhe baje subah"))
        assertTrue(SpeechText.prepare("Time 14:30 hai")
            .contains("do baj kar tees minute dopahar"))
        assertTrue(SpeechText.prepare("Raat 12:00 am")
            .contains("barah baje raat"))
    }

    @Test fun datesAndAbbreviations() {
        val s = SpeechText.prepare("18/12/2026 ko Dr. sahab, e.g. kal")
        assertTrue(s, s.contains("atharah December"))
        assertTrue(s, s.contains("do hazaar chhabbees"))
        assertTrue(s, s.lowercase().contains("doctor"))
        assertTrue(s, s.contains("masalan"))
        assertTrue(SpeechText.prepare("Dec 18, 2026")
            .contains("atharah December"))
        val iso = SpeechText.prepare("2026-12-18")
        println("ISO-DEBUG=[" + iso + "]")
        assertTrue(iso, iso.contains("atharah December"))
    }

    @Test fun colonBracketsQuotesSaaf() {
        val s = SpeechText.prepare("Note: ye (khaas) \"baat\" hai")
        assertTrue(s, s.contains("Note, ye"))
        assertFalse(s, s.contains("(") || s.contains("\""))
        assertTrue(s, s.contains("khaas"))
        assertTrue(SpeechText.prepare("1st video, 2nd bhi")
            .contains("pehla"))
        assertTrue(SpeechText.prepare("Aadha 1/2 hissa")
            .contains("aadha"))
    }

    @Test fun transliterateExpandAndSuffix() {
        val s = PiperTts.transliterate(
            "zindagi me kamiyabi mehnat se milti hai")
        assertTrue(s, s.contains("زندگی"))
        assertTrue(s, s.contains("کامیابی"))
        assertTrue(s, s.contains("محنت"))
        // Suffix: stem dictionary me ho to jod
        assertTrue(PiperTts.transliterate("kaamwala")
            .contains("کام والا"))
        assertTrue(PiperTts.transliterate("logon")
            .contains("لوگوں"))
        // Hyphen hissa-hissa
        assertTrue(PiperTts.transliterate("subah-subah")
            .contains("صبح صبح"))
        // Numbers alfaaz transliterate bhi hon
        assertTrue(PiperTts.transliterate("paanch lakh rupay")
            .contains("لاکھ"))
    }

    @Test fun ssmlBreaksFormatAndCacheKey() {
        assertEquals("audio-24khz-96kbitrate-mono-mp3",
            EdgeTts.OUTPUT_FORMAT)
        val ssml = EdgeTts.buildSsml("Salam, kaise ho; theek: haan",
            EdgeTts.VOICE_UZMA, 0.97f, 1.0f)
        assertTrue(ssml, ssml.contains("<break time='160ms'/>"))
        assertTrue(ssml, ssml.contains("<break time='220ms'/>"))
        assertTrue(ssml, ssml.contains("<break time='200ms'/>"))
        assertTrue(ssml, ssml.contains("volume='+12%'"))
        // User text SSML tag nahi ban sakta (escape pehle)
        val evil = EdgeTts.buildSsml("<break time='9s'/>",
            EdgeTts.VOICE_ASAD, 1.0f, 1.0f)
        assertTrue(evil, evil.contains("&lt;break"))
        // Cache key format/version ke saath badalti hai
        val k1 = EdgeTts.cacheKey(EdgeTts.VOICE_UZMA, 0.97f, 1.0f, "salam")
        val k2 = EdgeTts.cacheKey(EdgeTts.VOICE_ASAD, 0.97f, 1.0f, "salam")
        assertEquals(64, k1.length)
        assertFalse(k1 == k2)
    }

    @Test fun echoGateUrduStopWordsBargeIn() {
        // Suna Urdu script me, bola Roman tha — phir bhi echo
        assertTrue(Voice.isEcho("ہو گیا ویڈیو اپ لوڈ",
            "Ho gaya, video upload kar di hai"))
        // Stop words ignore: sirf content alfaaz ginay jate hain
        assertTrue(Voice.isEcho("video upload ho gaya hai",
            "Ho gaya, video upload kar di hai"))
        // User ki nayi baat echo nahi
        assertFalse(Voice.isEcho("whatsapp kholo bhai",
            "Ho gaya, video upload kar di hai"))
        // Barge-in hukum kabhi echo nahi, chahe bola bhi gaya ho
        assertFalse(Voice.isEcho("ruko", "Ruko, main bol raha hoon"))
        assertFalse(Voice.isEcho("chup karo", "Chup karo mat kaho"))
    }

    @Test fun gainNormalizeAndLongChunks() {
        val quiet = floatArrayOf(0.1f, -0.2f, 0.05f)
        val loud = SpeechText.normalizeGain(quiet)
        val peak = loud.maxOf { kotlin.math.abs(it) }
        // Gain cap 3x (shor na uthe): 0.2 peak -> 0.6
        assertTrue(peak > 0.55f && peak <= 0.92f)
        // Pehle se buland awaaz waisi ki waisi (clipping nahi)
        val full = floatArrayOf(0.95f, -0.9f)
        assertTrue(SpeechText.normalizeGain(full) === full)
        // Lamba jumla comma par tutta hai, chhota nahi
        val long = "Ye aik bohat lamba jumla hai jo bolte bolte " +
            "khatam hi nahi hota, aur is me bohat si baatein hain " +
            "jo aik saath bolna mushkil hai, is liye isay todna " +
            "chahiye taake awaaz jaldi shuru ho jaye aur sunne " +
            "wale ko intezaar na karna pare bilkul bhi."
        assertTrue(Voice.chunkSentences(long).size >= 2)
        assertEquals(1, Voice.chunkSentences("Chhota jumla.").size)
    }

    @Test fun previewSameAndDefaults() {
        assertTrue(Voice.PREVIEW_TEXT.contains("Mahar AI"))
        assertEquals(0.97f, Prefs.DEFAULT_TTS_RATE, 0.001f)
        assertEquals(1.0f, Prefs.DEFAULT_TTS_PITCH, 0.001f)
    }
}
