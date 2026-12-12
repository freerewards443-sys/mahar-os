package os.mahar.ai

import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Research-first jawab (Muse ki tarah): taaza maloomat wala sawal aye to
 * Research toggle OFF ho tab bhi pehle online search, phir jawab.
 */
object Research {

    // Roman Urdu + English taaza-maloomat alfaaz
    private val triggers = listOf(
        "aaj", "abhi", "taaza", "taza", "latest", "khabar", "khabrein", "news",
        "price", "qeemat", "rate", "dollar", "gold", "sona", "petrol", "diesel",
        "weather", "mausam", "barish", "score", "match", "result", "time",
        "waqt", "tariq", "date", "din hai", "kal ka", "is waqt", "current",
        "today", "now", "live", "update", "naya", "nayi khabar", "election",
        "stock", "share market", "crypto", "bitcoin", "temperature", "darja hararat"
    )

    /** Sawal taaza maloomat mangta hai? (pure function — unit test hota hai) */
    fun needsResearch(text: String): Boolean {
        val t = " " + text.lowercase(Locale.ROOT).trim() + " "
        if (t.isBlank()) return false
        return triggers.any { w ->
            // lafz ki hadd par match — "time" har jagah, "aaj" alag lafz
            t.contains(" $w ") || t.contains(" $w?") || t.contains(" $w,") ||
                t.contains(" $w.") || t.trim() == w
        }
    }

    /** Phone ka asal date/time/timezone — har request ke saath jata hai. */
    fun nowContext(): String {
        return try {
            val zone = ZoneId.systemDefault()
            val now = ZonedDateTime.now(zone)
            val fmt = DateTimeFormatter.ofPattern(
                "EEEE, d MMMM yyyy, h:mm a", Locale.ENGLISH)
            "AAJ KI TARIQ AUR WAQT (phone ki ghari se, bilkul sahi): " +
                now.format(fmt) + " (" + zone.id + "). " +
                "Time/date ka jawab isi se do. Taaza khabar/price/score jaisi " +
                "cheez ke liye online research lazmi hai — purani yaad par " +
                "jawab mat do, aur jawab me batao ke kab check kiya."
        } catch (e: Exception) {
            ""
        }
    }
}
