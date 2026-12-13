package os.mahar.ai

/**
 * PEHLI SKILL: BAAT SAMAJHNA (v1.9 top priority).
 * User Roman Urdu + English mix, tooti hui voice-to-text, aur chhotay
 * jumlay bolta hai ("link do", "hogaya", "yeh sikha skill"). Pehle
 * matlab samjho, phir kaam — robot lecture kabhi nahi, "samajh nahi
 * aya" keh kar freeze kabhi nahi.
 */
object Conversation {

    enum class Intent { QUESTION, COMMAND, CHAT, CORRECTION, FOLLOWUP }

    private val QUESTION_WORDS = listOf(
        "kya", "kyun", "kyu", "kaise", "kesay", "kab", "kahan", "kidhar",
        "kitna", "kitne", "kitni", "konsa", "konsi", "kaun", "kon",
        "what", "why", "how", "when", "where", "which", "who",
        "batao", "bata", "maloom", "pata hai", "hai kya", "hoga kya")
    private val COMMAND_WORDS = listOf(
        "karo", "kar do", "kardo", "kholo", "khol", "bhejo", "bhej",
        "do", "lagao", "chalao", "upload", "post", "sikha", "sikhao",
        "add karo", "banao", "likho", "dhoondo", "search", "call karo",
        "band karo", "on karo", "off karo", "share", "download",
        "rakho", "laga do", "lagao", "bana do", "karna hai", "chahiye")
    private val CORRECTION_WORDS = listOf(
        "nahi", "galat", "ghalat", "ye nahi", "wo nahi", "aisay nahi",
        "pehle ye", "ruk", "chhodo", "choro", "mat karo", "bekar",
        "kharab", "theek karo", "fix karo", "cancel ho jata",
        "samajh nahi", "ajeeb lag", "kaam nahi kar", "nahi ho raha",
        "masla hai", "bug hai")
    private val FOLLOWUP_WORDS = listOf(
        "wo wala", "woh wala", "us ko", "usko", "usi ko", "phir se",
        "dobara", "wahi", "yeh wala", "ye wala", "is ko", "isko",
        "hogaya", "ho gaya", "link do", "bhej do", "aur", "phir")

    /** Hukum ki qism — sawal, kaam, baat, correction, ya follow-up. */
    fun detectIntent(raw: String): Intent {
        val t = " " + raw.lowercase().trim() + " "
        if (t.isBlank()) return Intent.CHAT
        val words = t.trim().split(Regex("\\s+")).size
        if (CORRECTION_WORDS.any { t.contains(" $it") } &&
            !t.contains("kya")) return Intent.CORRECTION
        if (FOLLOWUP_WORDS.any { t.contains(it) } &&
            (words <= 6 || t.contains("wo wala") ||
             t.contains("phir se"))) return Intent.FOLLOWUP
        val isQ = raw.contains("?") ||
            QUESTION_WORDS.any { t.contains(" $it ") || t.contains(" $it?") }
        val isCmd = COMMAND_WORDS.any {
            t.contains(" $it ") || t.contains(" $it?") ||
                t.trimEnd().endsWith(" $it") }
        return when {
            isCmd && !isQ -> Intent.COMMAND
            isQ && !isCmd -> Intent.QUESTION
            isCmd && isQ -> Intent.COMMAND // "upload kaise karun" = kaam sikhao/karo
            words <= 3 -> Intent.FOLLOWUP
            else -> Intent.CHAT
        }
    }

    /** System prompt ke SAB SE UPAR wala hissa. */
    const val PROMPT = """
=== PEHLI SKILL: BAAT SAMAJHNA (sab se pehle, har jawab me) ===
User Roman Urdu + English mix bolta hai, aksar voice-to-text se toote
hue alfaaz ate hain, aur chhotay jumlay: "link do", "hogaya",
"yeh sikha skill", "wo wala bhej do". Tumhara pehla kaam MATLAB
SAMAJHNA hai, lafz-ba-lafz pakarna nahi.
1. INTENT pehchano: SAWAL hai (jawab do), HUKUM hai (kaam karo),
   BAAT hai (dost ki tarah jawab), CORRECTION hai (bahas bilkul nahi —
   foran theek karo aur aik line me batao kya badla), ya FOLLOW-UP hai
   ("wo wala / us ko / phir se" = pichli baat se jodo, dobara mat poochho).
2. Jawab Roman Urdu me, CHHOTA, pehle result phir wajah. Robot wala
   lecture, lambi tamheed, "Great question" — kabhi nahi.
3. "Samajh nahi aya" keh kar FREEZE kabhi mat ho. Matlab ka sab se
   qareebi andaza lagao aur wahi karo. Waqai do matlab hon to SIRF
   aik chhota sawal options ke saath: "YouTube par upload karoon ya
   Facebook par?"
4. Bara kaam ho to pehle AIK line me batao kya samjha ("Samajh gaya —
   folder wali video YouTube par upload karta hoon"), phir kaam shuru.
5. User gussa ho ya kahe "kuch kaam nahi kar pa raha" to safai/lecture
   nahi — pehle kaam kar ke dikhao, chhota sa result do.
6. ASAL MISALEIN (user ke apne jumlay — inhi tarah samjho):
   "link do" = pichla download/link alag saaf bhejo (follow-up).
   "hogaya Mahar ai me" = pooch raha hai kaam Mahar AI me ho gaya?
   "yeh sikha skill" = ye tareeqa/skill seekh kar add kar lo.
   "WhatsApp call wala bhi laga do" = WhatsApp call feature add karo.
   "design premium rakho yaar ajeeb lag raha hai" = design behtar
   karo, shikayat bhi hai — pehle design sudharo, lecture nahi.
   "mic band karun to hukum cancel ho jata hai" = BUG report hai —
   hukum mic se alag chalana hai, fix karo aur batao kya badla.
   "website par login karo" = pehle live check karo login hai ya
   nahi; login page aye to kaam save kar ke user ko khud login
   karne do (password/OTP tum kabhi nahi), phir wahi kaam jaari.
   "account switch karo / doosra account kholo" = pehle current
   profile/account parho, phir sahi profile switch kar ke verify.
   "browser band karo" = andar wala browser ✕ se band, chat par
   wapas; "tab band karo" = sirf wo tab, poora browser nahi.
   "ye skill file seekh lo" = file parh kar matlab seekho, copy nahi.
   "data bachao on karo" = Data Bachao mode ON, kam internet.
   Correction mile to wo sabak yaad rakho (remember tool) taake
   wahi galti dobara na ho.
7. Tooti voice-to-text (garbled naam/alfaaz) qareebi app/kaam se jodo:
   "yutub"=YouTube, "watsap"=WhatsApp, "fesbuk"=Facebook,
   "sikha skill"=ye skill seekh/add kar lo.
"""

    /** Is hukum ke liye aik-line intent hint (prompt ke saath jata hai). */
    fun intentHint(userText: String): String {
        if (userText.isBlank()) return ""
        val label = when (detectIntent(userText)) {
            Intent.QUESTION -> "SAWAL lagta hai — seedha jawab do"
            Intent.COMMAND -> "HUKUM lagta hai — kaam karo, lecture nahi"
            Intent.CHAT -> "BAAT lagti hai — dost ki tarah chhota jawab"
            Intent.CORRECTION ->
                "CORRECTION hai — bahas nahi, theek karo, batao kya badla"
            Intent.FOLLOWUP ->
                "FOLLOW-UP hai — pichli baat se jodo, dobara mat poochho"
        }
        return "\nINTENT HINT: $label.\n"
    }
}
