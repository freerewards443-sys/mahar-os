package os.mahar.ai

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * 📞 Call Assistant Mode — asal bande ki tarah guftagu, fix sawal NAHI.
 *
 * Sach (Android pabandi): call ki awaaz seedha capture/inject karna
 * third-party app ke liye band hai. Do raste hain:
 *  1) Default phone app bano to InCallService se call utha sakte hain,
 *     speakerphone par TTS + mic se caller sunna — device par munhasir.
 *  2) Warna CallScreening se call pehchan kar polite SMS + report.
 * Dono raste app me saaf likhe hain, jhoota daawa nahi.
 */
object CallMode {
    private fun sp(ctx: Context) =
        ctx.getSharedPreferences("mahar_call_mode", Context.MODE_PRIVATE)

    // ---------- Settings ----------
    fun enabled(ctx: Context): Boolean = sp(ctx).getBoolean("enabled", false)
    fun setEnabled(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("enabled", v).commit()
        // v2.0: teen alag switches ka desync khatam — Call Mode ON karne
        // ka matlab hai SIM + WhatsApp dono attend karo (WhatsApp toggle
        // default OFF tha, yahi "call nahi uthi" ki aik bari wajah thi).
        try {
            if (v) {
                FeatureToggles.setOn(ctx, "call_mode", true)
                FeatureToggles.setOn(ctx, "whatsapp_call", true)
            }
            CallWatchService.sync(ctx)
            CallDiag.log(ctx, "SIM",
                if (v) "Call Mode ON kiya gaya (WhatsApp toggle bhi ON)."
                else "Call Mode OFF kiya gaya.")
        } catch (e: Exception) { }
        if (!v) announcePendingReports(ctx)
    }

    fun ownerName(ctx: Context): String {
        val n = sp(ctx).getString("owner_name", "")?.trim().orEmpty()
        if (n.isNotBlank()) return n
        val fromPrefs = try { Prefs.userName(ctx).trim() } catch (e: Exception) { "" }
        return fromPrefs.ifBlank { "Rehan" }
    }
    fun setOwnerName(ctx: Context, v: String) {
        sp(ctx).edit().putString("owner_name", v.trim()).apply()
        try { Prefs.setUserName(ctx, v.trim()) } catch (e: Exception) { }
    }

    fun greeting(ctx: Context): String =
        sp(ctx).getString("greeting", null)?.takeIf { it.isNotBlank() }
            // Turn-taking (v2.8): greeting SIRF aik chhota jumla,
            // phir ruko aur caller ka jawab suno — ek saans me
            // poori taqreer nahi.
            ?: "Assalam-o-Alaikum, main {name} ka assistant hoon."
    fun setGreeting(ctx: Context, v: String) {
        sp(ctx).edit().putString("greeting", v.trim()).apply()
    }

    /** User ki hidayat/context — fix sawal nahi, guftagu ki rehnumai. */
    fun instructions(ctx: Context): String =
        sp(ctx).getString("instructions", "") ?: ""
    fun setInstructions(ctx: Context, v: String) {
        sp(ctx).edit().putString("instructions", v.trim()).apply()
    }

    /** Sirf ye maloomat caller ko bata sakte hain. Is se zyada kuch nahi. */
    fun allowedInfo(ctx: Context): String =
        sp(ctx).getString("allowed_info", "") ?: ""
    fun setAllowedInfo(ctx: Context, v: String) {
        sp(ctx).edit().putString("allowed_info", v.trim()).apply()
    }

    fun smsReply(ctx: Context): String =
        sp(ctx).getString("sms_reply", null)?.takeIf { it.isNotBlank() }
            ?: "Assalam-o-Alaikum, main {name} ka assistant hoon. {name} is waqt " +
               "masroof hai, call nahi utha saka. Aap apna paigham yahin likh " +
               "dein, main {name} ko bata doon ga. Shukriya."
    fun setSmsReply(ctx: Context, v: String) {
        sp(ctx).edit().putString("sms_reply", v.trim()).apply()
    }

    /** sab / unknown / saved */
    fun contactsFilter(ctx: Context): String =
        sp(ctx).getString("filter", "sab") ?: "sab"
    fun setContactsFilter(ctx: Context, v: String) {
        sp(ctx).edit().putString("filter", v).apply()
    }

    /** Kitni dair ring ke baad uthaye (seconds). */
    fun ringDelaySec(ctx: Context): Int =
        sp(ctx).getInt("ring_delay", 6).coerceIn(0, 30)
    fun setRingDelaySec(ctx: Context, v: Int) {
        sp(ctx).edit().putInt("ring_delay", v.coerceIn(0, 30)).apply()
    }

    /** Schedule: "hamesha" ya "22-8" (raat 10 se subah 8) jaisi window. */
    fun schedule(ctx: Context): String =
        sp(ctx).getString("schedule", "hamesha") ?: "hamesha"
    fun setSchedule(ctx: Context, v: String) {
        sp(ctx).edit().putString("schedule", v).apply()
    }

    fun speakReport(ctx: Context): Boolean = sp(ctx).getBoolean("speak_report", true)
    fun setSpeakReport(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("speak_report", v).apply()
    }

    fun fill(template: String, name: String): String =
        template.replace("{name}", name)

    // ---------- Pure logic (unit test) ----------

    /** Schedule window me hai ya nahi. "hamesha" = har waqt. */
    fun inSchedule(schedule: String, hour: Int): Boolean {
        if (schedule == "hamesha" || schedule.isBlank()) return true
        val parts = schedule.split("-")
        if (parts.size != 2) return true
        val start = parts[0].toIntOrNull() ?: return true
        val end = parts[1].toIntOrNull() ?: return true
        return if (start <= end) hour in start until end
        else hour >= start || hour < end // raat wali window, maslan 22-8
    }

    fun filterAllows(filter: String, isSavedContact: Boolean): Boolean =
        when (filter) {
            "unknown" -> !isSavedContact
            "saved" -> isSavedContact
            else -> true
        }

    fun shouldHandle(enabled: Boolean, schedule: String, hour: Int,
                     filter: String, isSavedContact: Boolean): Boolean =
        enabled && inSchedule(schedule, hour) &&
            filterAllows(filter, isSavedContact)

    private val URGENT_WORDS = listOf(
        "urgent", "emergency", "hospital", "accident", "hadsa", "foran",
        "jaldi", "pareshani", "bemaar", "bimar", "death", "inteqal",
        "police", "aag lag", "khoon", "ambulance", "zaroori hai",
        "bohat zaroori", "life", "mar gaya", "guzar gaya")

    fun isUrgent(text: String): Boolean {
        val t = text.lowercase()
        return URGENT_WORDS.any { t.contains(it) }
    }

    private val SENSITIVE_WORDS = listOf(
        "otp", "one time password", "bank", "account number", "pin code",
        "password", "cnic", "card number", "cvv", "easypaisa code",
        "jazzcash code", "verification code")

    fun asksSensitive(text: String): Boolean {
        val t = text.lowercase()
        return SENSITIVE_WORDS.any { t.contains(it) }
    }

    /** Caller ki zuban pehchano — usi me jawab do. */
    fun detectLanguage(text: String): String {
        if (text.any { it in '\u0600'..'\u06FF' }) return "urdu-script"
        val t = " " + text.lowercase() + " "
        val romanHints = listOf(" hai ", " hain ", " karo ", " kya ", " mera ",
            " mujhe ", " aap ", " nahi ", " batao ", " chahiye ", " kab ",
            " kahan ", " theek ", " shukriya ", " assalam")
        val hits = romanHints.count { t.contains(it) }
        return if (hits >= 2) "roman-urdu" else "english"
    }

    /**
     * Guftagu ka dimaag: fix sawal nahi, asal bande jaisi baat.
     * Maqsad khamoshi se: kaun hai, kya kaam/paigham, kitna urgent,
     * dobara kab/kaise rabta — sab baat cheet ke darmiyan.
     */
    fun conversationPrompt(owner: String, instructions: String,
                           allowedInfo: String, callerLabel: String): String {
        val sb = StringBuilder()
        sb.append("Tum $owner ke assistant ho aur is waqt phone call par ")
        sb.append("caller se baat kar rahe ho. Caller: $callerLabel.\n")
        sb.append("Tum asal bande ki tarah natural guftagu karte ho — fix ")
        sb.append("sawalon ki list nahi parhte. Caller ki baat suno, samjho, ")
        sb.append("usi hisaab se jawab do aur baat aage badhao.\n")
        sb.append("Baat cheet ke darmiyan khamoshi se ye maloomat ikathi karo: ")
        sb.append("caller kaun hai, $owner se kya kaam ya paigham hai, kitna ")
        sb.append("urgent hai, dobara rabta kab aur kis number par ho, aur koi ")
        sb.append("number/tareekh/waqt jo zaroori ho. Jo maloomat mil jaye wo ")
        sb.append("dobara mat poochho.\n")
        sb.append("TURN-TAKING LAZMI: ek waqt me sirf AIK chhota jawab ")
        sb.append("ya AIK sawal (1-2 jumle max), phir RUKO aur caller ka ")
        sb.append("jawab suno. Ek saans me sab kuch mat batao, lambi ")
        sb.append("taqreer band. Pehle salaam ke baad caller bole to ")
        sb.append("usi par agla chhota sawal karo. ")
        sb.append("Caller jis zuban me baat kare (Urdu, Roman Urdu, English) ")
        sb.append("usi me jawab do. \"jee\", \"acha\", \"samajh gaya\" jaisi ")
        sb.append("natural baat cheet rakho, robot jaisa lehja nahi.\n")
        if (instructions.isNotBlank()) {
            sb.append("$owner ki hidayat: $instructions\n")
        }
        if (allowedInfo.isNotBlank()) {
            sb.append("Caller ko sirf ye maloomat bata sakte ho: $allowedInfo\n")
        } else {
            sb.append("Caller ko $owner ki koi zaati maloomat mat batao.\n")
        }
        sb.append("OTP, bank, password, CNIC ya koi private baat kabhi mat ")
        sb.append("batao — narmi se mana kar do ke ye main nahi bata sakta. ")
        sb.append("Waada sirf itna karo ke paigham $owner tak pohncha doon ga; ")
        sb.append("$owner ki taraf se koi faisla ya waada mat karo.\n")
        sb.append("Jab paigham mukammal ho jaye to khulasa dohra kar tasdeeq ")
        sb.append("karo, shukriya keh kar polite andaaz me call khatam karo aur ")
        sb.append("aakhri line me sirf [CALL_KHATAM] likho.")
        return sb.toString()
    }

    fun summaryPrompt(owner: String): String =
        "Neeche phone call ki guftagu hai jo tum ne $owner ke assistant ke " +
        "tor par ki. $owner ko report do Roman Urdu me, is shakl me:\n" +
        "Caller: (naam/number jo pata chala)\n" +
        "Paigham: (asal baat saaf alfaaz me)\n" +
        "Urgent: (haan/nahi, wajah)\n" +
        "Dobara rabta: (kab/kis number par, agar kaha)\n" +
        "Khaas maloomat: (number, tareekh, waqt waghera jo mile)\n" +
        "Jo maloomat guftagu me nahi hai wo mat banao, 'pata nahi chala' likho."

    /** LLM na mile to bhi report bane — transcript se saada khulasa. */
    fun fallbackSummary(callerLabel: String, transcript: List<Pair<String, String>>,
                        urgent: Boolean): String {
        val callerSaid = transcript.filter { it.first == "caller" }
            .joinToString(" ") { it.second }.trim()
        return "Caller: $callerLabel\n" +
            "Paigham: " + callerSaid.ifBlank { "pata nahi chala" } + "\n" +
            "Urgent: " + if (urgent) "haan — foran dekho" else "nahi"
    }


    // ---------- v2.8: chhoti baat, live transcript, aik notification ----------
    /**
     * Call par bolne ke liye text chhota karo: zyada se zyada 2 jumle /
     * 200 harf. Lambi greeting/jawab caller ko slow + kata hua lagta
     * tha (Rehan report 2026-12-20). Pure — unit test.
     */
    fun shortenForCall(text: String, maxSentences: Int = 2,
                       maxChars: Int = 200): String {
        val clean = text.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty()) return clean
        val sentences = clean.split(Regex("(?<=[.!?۔])\\s+"))
            .map { it.trim() }.filter { it.isNotEmpty() }
        var out = sentences.take(maxSentences).joinToString(" ")
        if (out.length > maxChars) {
            out = out.take(maxChars)
            val cut = out.lastIndexOf(' ')
            if (cut > 80) out = out.substring(0, cut)
            if (!out.endsWith(".") && !out.endsWith("!") &&
                !out.endsWith("?")) out += "."
        }
        return out.ifBlank { clean.take(maxChars) }
    }

    /** Transcript ki aik line: "Caller: ..." / "Mahar AI: ..." Pure. */
    fun transcriptLine(who: String, text: String): String =
        (if (who == "caller") "Caller: " else "Mahar AI: ") +
            text.trim().replace("\n", " ")

    fun formatTranscript(turns: List<Pair<String, String>>): String =
        turns.joinToString("\n") { transcriptLine(it.first, it.second) }

    const val LIVE_SUMMARY = "⏳ Call abhi chal rahi hai — baat cheet " +
        "neeche live save ho rahi hai."

    /**
     * Call shuru hote hi report bana kar save karo (seen=true taake
     * darmiyan me notification na aye). Har turn appendLiveTurn se
     * foran commit hota hai — crash/process death par bhi transcript
     * mehfooz. Call khatam par wahi report final summary ke saath
     * seen=false ho jati hai (sirf EK notification tab).
     */
    fun beginLiveReport(ctx: Context, id: Long, caller: String,
                        number: String, route: String) {
        saveReport(ctx, Report(id, id, caller, number, route,
            "", LIVE_SUMMARY, urgent = false, seen = true))
    }

    @Synchronized
    fun appendLiveTurn(ctx: Context, id: Long, who: String, text: String) {
        if (text.isBlank()) return
        val r = reports(ctx).firstOrNull { it.id == id } ?: return
        val line = transcriptLine(who, text)
        if (r.transcript.lineSequence().lastOrNull() == line) return
        val updated = r.copy(transcript =
            if (r.transcript.isBlank()) line else r.transcript + "\n" + line)
        saveReport(ctx, updated)
    }

    fun liveReport(ctx: Context): Report? =
        reports(ctx).firstOrNull { it.summary == LIVE_SUMMARY }

    /** Notification dedupe faisla — pure, unit test. */
    fun shouldNotify(lastAtMs: Long, lastBodyHash: Int, bodyHash: Int,
                     nowMs: Long, cooldownMs: Long): Boolean =
        !(bodyHash == lastBodyHash && nowMs - lastAtMs < cooldownMs)

    /** Har report type ka STABLE notification ID — replace, stack nahi. */
    fun notificationId(key: String): Int = when (key) {
        "report" -> 7301
        "urgent" -> 7302
        "incoming" -> 7303
        "active" -> 7304
        "missed" -> 7305
        "whatsapp" -> 7306
        "voice_fail" -> 7307
        "presence" -> 7308
        else -> 7300 + (key.hashCode() and 0x3F)
    }

    fun cooldownMs(key: String): Long = when (key) {
        "report", "urgent" -> 10 * 60_000L
        "missed", "voice_fail" -> 5 * 60_000L
        else -> 60_000L
    }

    // ---------- Reports store ----------
    data class Report(
        val id: Long, val time: Long, val caller: String, val number: String,
        val route: String, val transcript: String, val summary: String,
        val urgent: Boolean, var seen: Boolean
    )

    fun reports(ctx: Context): MutableList<Report> {
        val raw = sp(ctx).getString("reports", "[]") ?: "[]"
        val out = mutableListOf<Report>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(Report(o.optLong("id"), o.optLong("time"),
                    o.optString("caller"), o.optString("number"),
                    o.optString("route"), o.optString("transcript"),
                    o.optString("summary"), o.optBoolean("urgent"),
                    o.optBoolean("seen")))
            }
        } catch (e: Exception) { }
        return out.sortedByDescending { it.time }.toMutableList()
    }

    fun saveReport(ctx: Context, report: Report) {
        val list = reports(ctx)
        list.removeAll { it.id == report.id }
        list.add(0, report)
        val arr = JSONArray()
        for (r in list.take(50)) {
            arr.put(JSONObject()
                .put("id", r.id).put("time", r.time).put("caller", r.caller)
                .put("number", r.number).put("route", r.route)
                .put("transcript", r.transcript).put("summary", r.summary)
                .put("urgent", r.urgent).put("seen", r.seen))
        }
        sp(ctx).edit().putString("reports", arr.toString()).commit()
    }

    fun markAllSeen(ctx: Context) {
        reports(ctx).forEach { r -> if (!r.seen) { r.seen = true; saveReport(ctx, r) } }
    }

    fun unseenCount(ctx: Context): Int = reports(ctx).count { !it.seen }

    fun timeLabel(ts: Long): String =
        SimpleDateFormat("d MMM, h:mm a", Locale.US).format(Date(ts))

    // ---------- Contacts ----------
    /** Number saved contact hai? Naam bhi mile to wapas karo. */
    fun lookupContact(ctx: Context, number: String): String? {
        if (number.isBlank()) return null
        if (ContextCompat.checkSelfPermission(ctx,
                Manifest.permission.READ_CONTACTS) !=
            PackageManager.PERMISSION_GRANTED) return null
        return try {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(number))
            ctx.contentResolver.query(uri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (e: Exception) { null }
    }

    fun callerLabel(ctx: Context, number: String): String {
        val name = lookupContact(ctx, number)
        return when {
            !name.isNullOrBlank() -> name
            number.isNotBlank() -> number
            else -> "Unknown caller"
        }
    }

    fun isSavedContact(ctx: Context, number: String): Boolean =
        lookupContact(ctx, number) != null

    fun nowHour(): Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)

    fun shouldHandleNow(ctx: Context, number: String): Boolean =
        shouldHandle(enabled(ctx), schedule(ctx), nowHour(),
            contactsFilter(ctx), isSavedContact(ctx, number))

    // ---------- Notifications + wapsi par report ----------
    private const val CHANNEL = "mahar_call_mode"

    /**
     * v2.8: SIRF EK notification per type/call. Stable ID (replace,
     * stack nahi), same title+body cooldown ke andar dobara nahi
     * (persisted — process death par bhi), onlyAlertOnce. Pehle har
     * notify nayi random ID se banti thi aur announce har app-open
     * par repeat hota tha — yahi "baar baar tang" ki wajah thi.
     */
    fun notify(ctx: Context, title: String, body: String,
               urgent: Boolean = false, key: String = "report") {
        try {
            val now = System.currentTimeMillis()
            val hash = (title + "|" + body).hashCode()
            val prefs = sp(ctx)
            val lastAt = prefs.getLong("notif_at_$key", 0L)
            val lastHash = prefs.getInt("notif_hash_$key", 0)
            if (!shouldNotify(lastAt, lastHash, hash, now,
                    cooldownMs(key))) return
            prefs.edit().putLong("notif_at_$key", now)
                .putInt("notif_hash_$key", hash).commit()
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE)
                as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(NotificationChannel(
                    CHANNEL, "Mahar AI Call Mode",
                    NotificationManager.IMPORTANCE_DEFAULT))
            }
            val intent = Intent(ctx, CallReportsActivity::class.java)
            val pi = PendingIntent.getActivity(ctx, 77, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val notif = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.sym_call_incoming)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setPriority(if (urgent) NotificationCompat.PRIORITY_HIGH
                    else NotificationCompat.PRIORITY_DEFAULT)
                .build()
            nm.notify(notificationId(key), notif)
        } catch (e: Exception) { }
    }

    /**
     * User wapas aye (mode OFF / app khula): boli + likhi report.
     * "Aapki call ayi thi, {caller} se baat hui, unhon ne ye information di…"
     */
    fun announcePendingReports(ctx: Context) {
        val prefs = sp(ctx)
        val announced = (prefs.getString("announced_ids", "") ?: "")
            .split(",").mapNotNull { it.toLongOrNull() }.toMutableSet()
        val fresh = reports(ctx).filter {
            !it.seen && it.summary != LIVE_SUMMARY && it.id !in announced
        }
        if (fresh.isEmpty()) return
        // Pehle mark karo, phir bolo — crash/repeat par dobara nahi
        announced.addAll(fresh.map { it.id })
        prefs.edit().putString("announced_ids",
            announced.toList().takeLast(100).joinToString(",")).commit()
        val owner = ownerName(ctx)
        val lines = fresh.take(3).map { r ->
            "Aapki call ayi thi, ${r.caller} se baat hui. " +
                r.summary.replace("\n", " ")
        }
        val body = lines.joinToString("\n\n") +
            if (fresh.size > 3) "\n\nAur ${fresh.size - 3} calls ki report " +
                "Call reports me hai." else ""
        notify(ctx, "📞 Call report — $owner", body,
            urgent = fresh.any { it.urgent }, key = "report")
        if (speakReport(ctx)) {
            try { Voice.speak(ctx, lines.first()) } catch (e: Exception) { }
        }
    }
}
