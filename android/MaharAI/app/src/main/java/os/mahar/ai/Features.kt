package os.mahar.ai

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * v1.6 features: toggle center, briefing, reminders, expenses,
 * notification digest, backup, prayer times, weather.
 * Har feature ka ON/OFF switch hai — OFF matlab bilkul band,
 * background me kuch nahi chalta, UI se bhi chhup jata hai.
 */
object FeatureToggles {

    data class Feature(
        val id: String, val label: String, val desc: String,
        val group: String, val battery: String, val defaultOn: Boolean
    )

    val ALL = listOf(
        Feature("call_mode", "📞 Call Mode",
            "Call aye to main attend kar ke baat karoon", "Call",
            "kam", true),
        Feature("whatsapp_call", "📞 WhatsApp Call Mode (best-effort)",
            "WhatsApp call uthane ki koshish — har phone par chale, " +
                "guarantee nahi; Call Mode ON hona bhi lazmi hai",
            "Call", "medium", true),
        Feature("jarvis", "🤖 Jarvis features",
            "Torch, battery/storage, alarm/timer, din ki report, " +
                "favorites — foran, bina internet", "Rozmarra",
            "kam", true),
        Feature("wake_word", "🗣️ Wake word \"Mahar\"",
            "Naam sun kar jagna — mic hamesha sunta hai", "Awaaz",
            "zyada", false),
        Feature("presence", "📷 Presence camera",
            "Front camera waqfay se chehra check — photo save nahi; " +
                "tum na ho to Call Mode khud ON, wapas aao to salaam+report. " +
                "Andhere/ulta phone par pata nahi chalta",
            "Call", "zyada", false),
        Feature("bubble", "🫧 Floating bubble",
            "Dusri apps ke upar chhota mascot bubble", "Awaaz",
            "medium", true),
        Feature("voice_replies", "🔊 Awaaz me jawab",
            "Jawab bol kar bhi sunaoon", "Awaaz", "kam", true),
        Feature("briefing", "🌅 Subah ki briefing",
            "Mausam, namaz, reminders — roz subah", "Rozmarra",
            "kam", true),
        Feature("reminders", "⏰ Reminders",
            "Waqt par yaad dilana (alarm)", "Rozmarra", "kam", true),
        Feature("notif_summary", "🔔 Notification summary",
            "Notifications parh kar khulasa (sirf phone par)", "Rozmarra",
            "medium", false),
        Feature("expense", "💰 Kharcha diary",
            "Kharchay likho, mahinay ka hisaab", "Rozmarra", "kam", true),
        Feature("games", "🎮 Offline games",
            "Mahar Jump + Snake", "Maza", "kam", true),
        Feature("browser", "🌐 Mahar Browser",
            "App ke andar full-window browser", "Kaam", "kam", true),
        Feature("research", "🔎 Research mode",
            "Jawab se pehle online search", "Kaam", "kam", true),
        Feature("self_learning", "🎓 Self-learning",
            "Kamyab tareeqay aur corrections yaad rakhna", "Kaam",
            "kam", true),
        Feature("attachments", "📎 Attachments",
            "Tasveer/video/document/audio bhejna", "Kaam", "kam", true),
        Feature("screenshot_ocr", "📸 Screenshot/Document OCR",
            "Tasveer ka text parhna (on-device)", "Kaam", "kam", true),
        Feature("voice_notes", "🎧 Voice notes",
            "Voice note sunna + banana", "Kaam", "kam", true),
        Feature("widget", "🧩 Home widget",
            "Home screen par mic + Call Mode widget", "Rozmarra",
            "kam", true),
        Feature("live_session", "🔴 Live Session",
            "Live mic+screen session — bolo, kaam ho, dobara bolo; " +
                "waqt par khud band, sensitive screen par ruk jata hai. " +
                "Session khud hamesha tum shuru karte ho (default band)",
            "Awaaz", "medium", true)
    )

    private fun sp(ctx: Context) =
        ctx.getSharedPreferences("mahar_features", Context.MODE_PRIVATE)

    fun isOn(ctx: Context, id: String): Boolean {
        val f = ALL.firstOrNull { it.id == id } ?: return true
        return sp(ctx).getBoolean("feat_$id", f.defaultOn)
    }

    fun setOn(ctx: Context, id: String, on: Boolean) {
        sp(ctx).edit().putBoolean("feat_$id", on).apply()
        // OFF = asal me band: background kaam foran roko
        when (id) {
            "call_mode" -> if (CallMode.enabled(ctx) != on)
                CallMode.setEnabled(ctx, on)
            "wake_word" -> if (on) WakeWordService.start(ctx)
                else WakeWordService.stop(ctx)
            "presence" -> if (Presence.enabled(ctx) != on)
                Presence.setEnabled(ctx, on)
            "bubble" -> if (!on) {
                try {
                    ctx.stopService(Intent(ctx, OverlayService::class.java))
                } catch (e: Exception) { }
            }
            "voice_replies" -> {
                Prefs.setTtsOn(ctx, on)
                if (!on) Voice.stopSpeaking()
            }
            "briefing" -> if (on) Briefing.schedule(ctx)
                else Briefing.cancel(ctx)
            "reminders" -> if (!on) Reminders.cancelAll(ctx)
                else Reminders.rescheduleAll(ctx)
            "live_session" -> if (!on)
                LiveSessionService.stop(ctx, LiveEndReason.FEATURE_OFF)
        }
        try { MaharWidget.updateAll(ctx) } catch (e: Exception) { }
    }

    /** Battery bachao: bhaari features aik tap me band. */
    fun batterySaver(ctx: Context) {
        for (f in ALL) {
            if (f.battery == "zyada" || f.battery == "medium") {
                setOn(ctx, f.id, false)
            }
        }
    }
}

/** Namaz ke auqaat — offline hisaab (Karachi method: Fajr/Isha 18°). */
object PrayerTimes {

    data class Times(val fajr: String, val sunrise: String,
                     val dhuhr: String, val asr: String,
                     val maghrib: String, val isha: String)

    private fun dtr(d: Double) = d * Math.PI / 180.0
    private fun rtd(r: Double) = r * 180.0 / Math.PI

    fun compute(lat: Double, lon: Double, tzHours: Double,
                cal: Calendar = Calendar.getInstance()): Times {
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        val day = cal.get(Calendar.DAY_OF_MONTH)
        // Julian day
        var y = year; var m = month
        if (m <= 2) { y -= 1; m += 12 }
        val a = y / 100
        val b = 2 - a + a / 4
        val jd = (365.25 * (y + 4716)).toInt() +
            (30.6001 * (m + 1)).toInt() + day + b - 1524.5
        val d = jd - 2451545.0
        val g = fixAngle(357.529 + 0.98560028 * d)
        val q = fixAngle(280.459 + 0.98564736 * d)
        val l = fixAngle(q + 1.915 * sin(dtr(g)) + 0.020 * sin(dtr(2 * g)))
        val e = 23.439 - 0.00000036 * d
        val ra = rtd(atan2Fix(cos(dtr(e)) * sin(dtr(l)), cos(dtr(l)))) / 15.0
        val decl = rtd(asin(sin(dtr(e)) * sin(dtr(l))))
        val eqt = q / 15.0 - fixHour(ra)
        val noon = 12.0 + tzHours - lon / 15.0 - eqt

        fun hourAngle(angle: Double): Double {
            val cosH = (-sin(dtr(angle)) - sin(dtr(decl)) * sin(dtr(lat))) /
                (cos(dtr(decl)) * cos(dtr(lat)))
            return rtd(acos(cosH.coerceIn(-1.0, 1.0))) / 15.0
        }
        fun asrTime(factor: Double): Double {
            val angle = -rtd(atan(1.0 /
                (factor + tan(dtr(kotlin.math.abs(lat - decl))))))
            return noon + hourAngle(angle)
        }
        return Times(
            fajr = fmt(noon - hourAngle(18.0)),
            sunrise = fmt(noon - hourAngle(0.833)),
            dhuhr = fmt(noon + 0.02),
            asr = fmt(asrTime(2.0)), // Hanafi
            maghrib = fmt(noon + hourAngle(0.833)),
            isha = fmt(noon + hourAngle(18.0))
        )
    }

    private fun atan2Fix(y: Double, x: Double): Double {
        var v = kotlin.math.atan2(y, x)
        if (v < 0) v += 2 * Math.PI
        return v
    }
    private fun fixAngle(a: Double): Double {
        var v = a % 360.0
        if (v < 0) v += 360.0
        return v
    }
    private fun fixHour(h: Double): Double {
        var v = h % 24.0
        if (v < 0) v += 24.0
        return v
    }
    fun fmt(hours: Double): String {
        val h = fixHour(hours)
        val hh = h.toInt()
        val mm = ((h - hh) * 60).toInt()
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, hh)
        cal.set(Calendar.MINUTE, mm)
        return SimpleDateFormat("h:mm a", Locale.ENGLISH).format(cal.time)
    }
}

object Weather {
    /** Open-Meteo — free, koi key nahi. */
    fun fetch(lat: Double, lon: Double): String? = try {
        val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat" +
            "&longitude=$lon&current=temperature_2m,weather_code," +
            "relative_humidity_2m&daily=temperature_2m_max," +
            "temperature_2m_min,precipitation_probability_max" +
            "&timezone=auto&forecast_days=1"
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 15000
        if (conn.responseCode !in 200..299) null else {
            val root = JSONObject(conn.inputStream.bufferedReader().readText())
            val cur = root.optJSONObject("current")
            val daily = root.optJSONObject("daily")
            val temp = cur?.optDouble("temperature_2m", Double.NaN)
            val code = cur?.optInt("weather_code", -1) ?: -1
            val max = daily?.optJSONArray("temperature_2m_max")
                ?.optDouble(0, Double.NaN)
            val min = daily?.optJSONArray("temperature_2m_min")
                ?.optDouble(0, Double.NaN)
            val rain = daily?.optJSONArray("precipitation_probability_max")
                ?.optInt(0, -1)
            val desc = when (code) {
                0 -> "saaf dhoop"
                1, 2 -> "halke baadal"
                3 -> "baadal chhaye hue"
                45, 48 -> "dhund"
                in 51..57 -> "halki boonda baandi"
                in 61..67, in 80..82 -> "baarish"
                in 71..77 -> "barf"
                in 95..99 -> "garaj chamak ke saath baarish"
                else -> "mausam aam sa"
            }
            buildString {
                append("Mausam: $desc")
                if (temp != null && !temp.isNaN())
                    append(", abhi ${temp.toInt()}°C")
                if (max != null && !max.isNaN() && min != null && !min.isNaN())
                    append(" (aaj ${min.toInt()}–${max.toInt()}°C)")
                if (rain != null && rain >= 0)
                    append(", baarish ka chance $rain%")
                append(".")
            }
        }
    } catch (e: Exception) { null }
}

/** Sheher presets (lat/lon) — GPS permission ke baghair bhi briefing chale. */
object Cities {
    val LIST = listOf(
        Triple("Lahore", 31.5497, 74.3436),
        Triple("Karachi", 24.8608, 67.0011),
        Triple("Islamabad", 33.7294, 73.0931),
        Triple("Rawalpindi", 33.5651, 73.0169),
        Triple("Faisalabad", 31.4504, 73.1350),
        Triple("Multan", 30.1575, 71.5249),
        Triple("Peshawar", 34.0151, 71.5249),
        Triple("Quetta", 30.1798, 66.9750),
        Triple("Gujranwala", 32.1877, 74.1945),
        Triple("Sialkot", 32.4945, 74.5229)
    )
    fun byName(name: String): Triple<String, Double, Double> =
        LIST.firstOrNull { it.first == name } ?: LIST[0]
}

object Briefing {
    private fun sp(ctx: Context) =
        ctx.getSharedPreferences("mahar_briefing", Context.MODE_PRIVATE)

    fun city(ctx: Context): String = sp(ctx).getString("city", "Lahore") ?: "Lahore"
    fun setCity(ctx: Context, v: String) =
        sp(ctx).edit().putString("city", v).apply()
    fun hour(ctx: Context): Int = sp(ctx).getInt("hour", 7)
    fun minute(ctx: Context): Int = sp(ctx).getInt("minute", 0)
    fun setTime(ctx: Context, h: Int, m: Int) =
        sp(ctx).edit().putInt("hour", h).putInt("minute", m).apply()

    fun build(ctx: Context): String {
        val sb = StringBuilder()
        val name = Prefs.userName(ctx).ifBlank { "dost" }
        sb.append("Assalam-o-Alaikum $name! 🌅\n")
        val date = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.ENGLISH)
            .format(java.util.Date())
        sb.append("Aaj $date hai.\n")
        val city = Cities.byName(city(ctx))
        Weather.fetch(city.second, city.third)?.let {
            sb.append("🌤️ ${city.first} — $it\n")
        }
        val tz = java.util.TimeZone.getDefault().getOffset(
            System.currentTimeMillis()) / 3600000.0
        val pt = PrayerTimes.compute(city.second, city.third, tz)
        sb.append("🕌 Namaz (${city.first}): Fajr ${pt.fajr}, " +
            "Zohar ${pt.dhuhr}, Asr ${pt.asr}, Maghrib ${pt.maghrib}, " +
            "Isha ${pt.isha}.\n")
        val today = Reminders.todayList(ctx)
        if (today.isNotEmpty()) {
            sb.append("⏰ Aaj ke reminders:\n")
            for (r in today) sb.append("• ${r.text} — " +
                SimpleDateFormat("h:mm a", Locale.ENGLISH)
                    .format(java.util.Date(r.time)) + "\n")
        } else sb.append("⏰ Aaj koi reminder nahi.\n")
        val reports = try { CallMode.reports(ctx) } catch (e: Exception) {
            emptyList()
        }
        val yesterday = System.currentTimeMillis() - 24 * 3600 * 1000
        val recentCalls = reports.filter { it.time >= yesterday }
        if (recentCalls.isNotEmpty()) {
            sb.append("📞 Pichle 24 ghanton me ${recentCalls.size} call " +
                "report(s): " +
                recentCalls.joinToString(", ") { it.caller } + ".\n")
        }
        val notifs = NotifLog.recent(ctx, 24)
        if (notifs.isNotEmpty()) {
            sb.append("🔔 Notifications: ${notifs.size} aayin, ahem: " +
                notifs.take(3).joinToString("; ") {
                    it.app + ": " + it.title.take(40)
                } + ".\n")
        }
        val spent = Expenses.todayTotal(ctx)
        if (spent > 0) sb.append("💰 Aaj ka kharcha ab tak: Rs $spent.\n")
        sb.append("Din acha guzre! Kuch chahiye to bas keh do.")
        return sb.toString()
    }

    fun schedule(ctx: Context) {
        if (!FeatureToggles.isOn(ctx, "briefing")) return
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour(ctx))
            set(Calendar.MINUTE, minute(ctx))
            set(Calendar.SECOND, 0)
            if (timeInMillis <= System.currentTimeMillis())
                add(Calendar.DAY_OF_YEAR, 1)
        }
        val pi = PendingIntent.getBroadcast(ctx, 7001,
            Intent(ctx, BriefingReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        try {
            if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
                    cal.timeInMillis, pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
                    cal.timeInMillis, pi)
            }
        } catch (e: Exception) { }
    }

    fun cancel(ctx: Context) {
        val pi = PendingIntent.getBroadcast(ctx, 7001,
            Intent(ctx, BriefingReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        try { am.cancel(pi) } catch (e: Exception) { }
    }
}

class BriefingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Thread {
            try {
                val text = Briefing.build(context)
                Notify.show(context, 7002, "🌅 Subah ki briefing", text)
                Voice.speak(context, text, force = true)
            } catch (e: Exception) { }
            Briefing.schedule(context)
            pending.finish()
        }.start()
    }
}

object Notify {
    fun show(ctx: Context, id: Int, title: String, text: String,
             actions: List<Triple<String, Int, Intent>> = emptyList()) {
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE)
                as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(NotificationChannel(
                    "mahar_general", "Mahar AI",
                    NotificationManager.IMPORTANCE_HIGH))
            }
            val open = PendingIntent.getActivity(ctx, id,
                Intent(ctx, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE)
            val builder = NotificationCompat.Builder(ctx, "mahar_general")
                .setSmallIcon(R.drawable.ic_stat_mascot)
                .setContentTitle(title)
                .setContentText(text.lineSequence().firstOrNull() ?: text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
            for ((label, req, actIntent) in actions) {
                builder.addAction(0, label, PendingIntent.getBroadcast(
                    ctx, req, actIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or
                        PendingIntent.FLAG_IMMUTABLE))
            }
            nm.notify(id, builder.build())
        } catch (e: Exception) { }
    }
}

object Reminders {
    data class Reminder(val id: Long, val text: String, val time: Long,
                        val repeat: String) // none/daily/weekly

    private fun sp(ctx: Context) =
        ctx.getSharedPreferences("mahar_reminders", Context.MODE_PRIVATE)

    fun all(ctx: Context): MutableList<Reminder> {
        val raw = sp(ctx).getString("list", "[]") ?: "[]"
        val out = mutableListOf<Reminder>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(Reminder(o.optLong("id"), o.optString("text"),
                    o.optLong("time"), o.optString("repeat", "none")))
            }
        } catch (e: Exception) { }
        return out.sortedBy { it.time }.toMutableList()
    }

    private fun save(ctx: Context, list: List<Reminder>) {
        val arr = JSONArray()
        for (r in list) arr.put(JSONObject().put("id", r.id)
            .put("text", r.text).put("time", r.time)
            .put("repeat", r.repeat))
        sp(ctx).edit().putString("list", arr.toString()).apply()
        try { MaharWidget.updateAll(ctx) } catch (e: Exception) { }
    }

    fun add(ctx: Context, text: String, time: Long,
            repeat: String = "none"): Reminder {
        val r = Reminder(System.currentTimeMillis(), text, time, repeat)
        val list = all(ctx); list.add(r); save(ctx, list)
        scheduleOne(ctx, r)
        return r
    }

    fun remove(ctx: Context, id: Long) {
        save(ctx, all(ctx).filter { it.id != id })
        cancelOne(ctx, id)
    }

    fun todayList(ctx: Context): List<Reminder> {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 23); cal.set(Calendar.MINUTE, 59)
        val end = cal.timeInMillis
        val start = System.currentTimeMillis() - 3600 * 1000
        return all(ctx).filter { it.time in start..end }
    }

    fun pendingCount(ctx: Context): Int =
        all(ctx).count { it.time >= System.currentTimeMillis() - 60000 }

    private fun pendingIntent(ctx: Context, r: Reminder): PendingIntent {
        val intent = Intent(ctx, ReminderReceiver::class.java)
            .putExtra("id", r.id).putExtra("text", r.text)
        return PendingIntent.getBroadcast(ctx, (r.id % 100000).toInt(),
            intent, PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE)
    }

    fun scheduleOne(ctx: Context, r: Reminder) {
        if (!FeatureToggles.isOn(ctx, "reminders")) return
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        try {
            if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.time,
                    pendingIntent(ctx, r))
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.time,
                    pendingIntent(ctx, r))
            }
        } catch (e: Exception) { }
    }

    private fun cancelOne(ctx: Context, id: Long) {
        val r = Reminder(id, "", 0, "none")
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        try { am.cancel(pendingIntent(ctx, r)) } catch (e: Exception) { }
    }

    fun cancelAll(ctx: Context) { for (r in all(ctx)) cancelOne(ctx, r.id) }
    fun rescheduleAll(ctx: Context) {
        for (r in all(ctx)) if (r.time > System.currentTimeMillis())
            scheduleOne(ctx, r)
    }

    /**
     * Voice/chat se reminder samjho:
     * "kal 5 baje dawai ka reminder lagao", "2 ghante baad call karna"
     */
    fun parseCommand(text: String): Pair<String, Long>? {
        val t = text.lowercase()
        if (!t.contains("reminder") && !t.contains("yaad dila") &&
            !t.contains("yaad karana")) return null
        val now = Calendar.getInstance()
        var time: Long? = null
        Regex("(\\d+)\\s*(minute|min)").find(t)?.let {
            time = now.timeInMillis +
                (it.groupValues[1].toLongOrNull() ?: 0) * 60000
        }
        Regex("(\\d+)\\s*(ghante|ghanta|hour)").find(t)?.let {
            time = now.timeInMillis +
                (it.groupValues[1].toLongOrNull() ?: 0) * 3600000
        }
        if (time == null) {
            val hourMatch = Regex("(\\d{1,2})\\s*baje").find(t)
            val cal = Calendar.getInstance()
            if (t.contains("kal")) cal.add(Calendar.DAY_OF_YEAR, 1)
            var hour = hourMatch?.groupValues?.get(1)?.toIntOrNull() ?: 9
            if ((t.contains("shaam") || t.contains("raat")) && hour < 12)
                hour += 12
            cal.set(Calendar.HOUR_OF_DAY, hour)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            if (!t.contains("kal") &&
                cal.timeInMillis <= now.timeInMillis)
                cal.add(Calendar.DAY_OF_YEAR, 1)
            time = cal.timeInMillis
        }
        val what = text.replace(Regex("(?i)reminder|yaad dila(o|na)?|lagao|karana"),
            "").replace(Regex("\\s+"), " ").trim()
            .ifBlank { "Reminder" }
        return what to (time ?: now.timeInMillis + 3600000)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra("id", 0)
        val text = intent.getStringExtra("text") ?: "Reminder"
        val action = intent.action
        when (action) {
            "os.mahar.ai.SNOOZE" -> {
                Reminders.add(context, text,
                    System.currentTimeMillis() + 10 * 60000)
                return
            }
            "os.mahar.ai.DONE" -> {
                Reminders.remove(context, id)
                return
            }
        }
        val snooze = Intent(context, ReminderReceiver::class.java)
            .setAction("os.mahar.ai.SNOOZE")
            .putExtra("id", id).putExtra("text", text)
        val done = Intent(context, ReminderReceiver::class.java)
            .setAction("os.mahar.ai.DONE")
            .putExtra("id", id).putExtra("text", text)
        Notify.show(context, (id % 100000).toInt() + 5000,
            "⏰ Reminder", text,
            listOf(Triple("10 min baad", 9101, snooze),
                Triple("Ho gaya ✅", 9102, done)))
        Voice.speak(context, "Reminder: $text", force = true)
        // Repeat wala hai to agla lagao, warna list se hatao
        val r = Reminders.all(context).firstOrNull { it.id == id }
        if (r != null) {
            when (r.repeat) {
                "daily" -> Reminders.add(context, r.text,
                    r.time + 24 * 3600 * 1000, "daily")
                "weekly" -> Reminders.add(context, r.text,
                    r.time + 7 * 24 * 3600 * 1000, "weekly")
            }
            Reminders.remove(context, id)
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        try {
            Reminders.rescheduleAll(context)
            Briefing.schedule(context)
            if (FeatureToggles.isOn(context, "wake_word"))
                WakeWordService.start(context)
            CallWatchService.sync(context)
        } catch (e: Exception) { }
    }
}

object Expenses {
    data class Expense(val id: Long, val amount: Int, val category: String,
                       val note: String, val time: Long)

    val CATEGORIES = listOf("Khana", "Safar", "Shopping", "Bill",
        "Mobile/Internet", "Sehat", "Ghar", "Deegar")

    private fun sp(ctx: Context) =
        ctx.getSharedPreferences("mahar_expenses", Context.MODE_PRIVATE)

    fun all(ctx: Context): MutableList<Expense> {
        val raw = sp(ctx).getString("list", "[]") ?: "[]"
        val out = mutableListOf<Expense>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(Expense(o.optLong("id"), o.optInt("amount"),
                    o.optString("cat", "Deegar"), o.optString("note"),
                    o.optLong("time")))
            }
        } catch (e: Exception) { }
        return out.sortedByDescending { it.time }.toMutableList()
    }

    private fun save(ctx: Context, list: List<Expense>) {
        val arr = JSONArray()
        for (e in list.take(2000)) arr.put(JSONObject().put("id", e.id)
            .put("amount", e.amount).put("cat", e.category)
            .put("note", e.note).put("time", e.time))
        sp(ctx).edit().putString("list", arr.toString()).apply()
    }

    fun add(ctx: Context, amount: Int, category: String,
            note: String): Expense {
        val e = Expense(System.currentTimeMillis(), amount, category, note,
            System.currentTimeMillis())
        val list = all(ctx); list.add(0, e); save(ctx, list)
        return e
    }

    fun remove(ctx: Context, id: Long) =
        save(ctx, all(ctx).filter { it.id != id })

    fun todayTotal(ctx: Context): Int {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        return all(ctx).filter { it.time >= cal.timeInMillis }
            .sumOf { it.amount }
    }

    fun monthReport(ctx: Context): String {
        val cal = Calendar.getInstance()
        cal.set(Calendar.DAY_OF_MONTH, 1)
        cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0)
        val month = all(ctx).filter { it.time >= cal.timeInMillis }
        if (month.isEmpty()) return "Is mahinay abhi koi kharcha nahi likha."
        val total = month.sumOf { it.amount }
        val byCat = month.groupBy { it.category }
            .mapValues { it.value.sumOf { e -> e.amount } }
            .entries.sortedByDescending { it.value }
        val sb = StringBuilder("💰 Is mahinay ka kharcha: Rs $total " +
            "(${month.size} entries)\n")
        val max = byCat.firstOrNull()?.value ?: 1
        for ((cat, sum) in byCat) {
            val bars = "█".repeat((sum * 14 / max).coerceAtLeast(1))
            sb.append("$cat: Rs $sum $bars\n")
        }
        return sb.toString().trim()
    }

    /** "500 ka khana likho" / "kharcha 1200 petrol" */
    fun parseCommand(text: String): Triple<Int, String, String>? {
        val t = text.lowercase()
        if (!t.contains("kharcha") && !t.contains("kharch") &&
            !t.contains("diary")) return null
        val amount = Regex("(\\d[\\d,]*)").find(t)?.groupValues?.get(1)
            ?.replace(",", "")?.toIntOrNull() ?: return null
        val cat = when {
            listOf("khana", "chai", "hotel", "roti", "nashta")
                .any { t.contains(it) } -> "Khana"
            listOf("petrol", "safar", "rickshaw", "bus", "taxi", "uber")
                .any { t.contains(it) } -> "Safar"
            listOf("bill", "bijli", "gas", "paani").any { t.contains(it) }
                -> "Bill"
            listOf("mobile", "internet", "package", "load")
                .any { t.contains(it) } -> "Mobile/Internet"
            listOf("dawai", "doctor", "hospital").any { t.contains(it) }
                -> "Sehat"
            listOf("shopping", "kapre", "joote").any { t.contains(it) }
                -> "Shopping"
            else -> "Deegar"
        }
        return Triple(amount, cat, text.take(80))
    }
}

object NotifLog {
    data class Entry(val app: String, val title: String, val text: String,
                     val time: Long)

    private fun sp(ctx: Context) =
        ctx.getSharedPreferences("mahar_notifs", Context.MODE_PRIVATE)

    fun add(ctx: Context, app: String, title: String, text: String) {
        val list = recent(ctx, 72).toMutableList()
        list.add(0, Entry(app, title, text, System.currentTimeMillis()))
        val arr = JSONArray()
        for (e in list.take(300)) arr.put(JSONObject().put("app", e.app)
            .put("title", e.title).put("text", e.text).put("time", e.time))
        sp(ctx).edit().putString("list", arr.toString()).apply()
    }

    fun recent(ctx: Context, hours: Int): List<Entry> {
        val raw = sp(ctx).getString("list", "[]") ?: "[]"
        val out = mutableListOf<Entry>()
        val since = System.currentTimeMillis() - hours * 3600 * 1000L
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val time = o.optLong("time")
                if (time >= since) out.add(Entry(o.optString("app"),
                    o.optString("title"), o.optString("text"), time))
            }
        } catch (e: Exception) { }
        return out
    }

    fun digest(ctx: Context): String {
        val list = recent(ctx, 24)
        if (list.isEmpty()) return "🔔 Pichle 24 ghanton me koi " +
            "notification record nahi hui. (Notification summary ON aur " +
            "permission di hui ho to main yahan khulasa deta hoon — sab " +
            "sirf is phone par rehta hai.)"
        val byApp = list.groupBy { it.app }
        val sb = StringBuilder("🔔 Notification khulasa (24 ghante): " +
            "${list.size} notifications\n")
        for ((app, entries) in byApp.entries.sortedByDescending {
            it.value.size }.take(8)) {
            sb.append("\n$app (${entries.size}):\n")
            for (e in entries.take(3)) {
                sb.append("• ${e.title.take(60)}" +
                    if (e.text.isNotBlank()) " — ${e.text.take(80)}" else "")
                sb.append("\n")
            }
        }
        return sb.toString().trim()
    }

    fun isUrgent(title: String, text: String): Boolean {
        val t = (title + " " + text).lowercase()
        return listOf("urgent", "emergency", "otp", "bank", "payment",
            "fraud", "alert", "foran").any { t.contains(it) }
    }
}
