package os.mahar.ai

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.provider.AlarmClock
import java.util.Calendar

/**
 * JARVIS FEATURES (v1.9) — open-source Jarvis assistants ke aam
 * patterns (wake greeting, routines, phone status, torch, alarm/
 * timer, day report, command history, favorites) apne code me,
 * Roman Urdu me, polite short confirm ke saath. Koi code copy nahi;
 * patterns: kairon-the-jarvis / JarvisAI / My_Jarvis (feature list).
 * Har feature FeatureToggles se ON/OFF, battery label ke saath.
 */
object Jarvis {

    /** Waqt ke hisaab se naam ke saath salaam. Pure — unit test. */
    fun greeting(name: String, hour: Int): String {
        val who = name.ifBlank { "dost" }
        val part = when (hour) {
            in 5..11 -> "Subah bakhair"
            in 12..16 -> "Assalam-o-Alaikum"
            in 17..20 -> "Shaam bakhair"
            else -> "Assalam-o-Alaikum"
        }
        return "$part, $who! Main hazir hoon, hukum karo."
    }

    fun greetingNow(ctx: Context): String =
        greeting(Prefs.userName(ctx),
            Calendar.getInstance().get(Calendar.HOUR_OF_DAY))

    /** Battery / storage / network — phone ki halat aik nazar me. */
    fun phoneStatus(ctx: Context): String {
        val sb = StringBuilder("📱 Phone ki halat:\n")
        try {
            val bm = ctx.getSystemService(Context.BATTERY_SERVICE)
                as BatteryManager
            val pct = bm.getIntProperty(
                BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val charging = bm.isCharging
            sb.append("🔋 Battery: $pct%" +
                (if (charging) " (charge ho rahi hai)" else "") + "\n")
        } catch (e: Exception) { }
        try {
            val stat = StatFs(Environment.getDataDirectory().path)
            val freeGb = stat.availableBytes / 1073741824.0
            val totalGb = stat.totalBytes / 1073741824.0
            sb.append("💾 Storage: ${"%.1f".format(freeGb)} GB khaali " +
                "/ ${"%.0f".format(totalGb)} GB\n")
        } catch (e: Exception) { }
        try {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE)
                as ConnectivityManager
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            val net = when {
                caps == null -> "internet nahi hai"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ->
                    "Wi-Fi par hai"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ->
                    "mobile data par hai"
                else -> "internet hai"
            }
            sb.append("🌐 Network: $net\n")
        } catch (e: Exception) { }
        return sb.toString().trim()
    }

    @Volatile private var torchOn = false

    /** Torch on/off. Return Roman Urdu confirm ya wajah. */
    fun setTorch(ctx: Context, on: Boolean): String {
        return try {
            val cm = ctx.getSystemService(Context.CAMERA_SERVICE)
                as CameraManager
            val id = cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it).get(
                    android.hardware.camera2.CameraCharacteristics
                        .FLASH_INFO_AVAILABLE) == true
            } ?: return "Is phone par torch nahi mili."
            cm.setTorchMode(id, on)
            torchOn = on
            if (on) "🔦 Torch ON kar di hai." else "🔦 Torch band kar di."
        } catch (e: Exception) {
            "Torch nahi chali (${e.javaClass.simpleName}). " +
                "Camera kisi app me khula ho to band kar ke try karo."
        }
    }

    fun toggleTorch(ctx: Context): String = setTorch(ctx, !torchOn)

    /** Alarm lagao (clock app ke zariye, bina extra permission). */
    fun setAlarm(ctx: Context, hour: Int, minute: Int,
                 label: String): String {
        return try {
            val i = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour)
                putExtra(AlarmClock.EXTRA_MINUTES, minute)
                putExtra(AlarmClock.EXTRA_MESSAGE, label)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(i)
            "⏰ Alarm lag gaya: %d:%02d — $label".format(hour, minute)
        } catch (e: Exception) {
            "Alarm nahi laga (${e.javaClass.simpleName})."
        }
    }

    fun setTimer(ctx: Context, seconds: Int, label: String): String {
        return try {
            val i = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, seconds)
                putExtra(AlarmClock.EXTRA_MESSAGE, label)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(i)
            "⏱️ Timer lag gaya: ${seconds / 60} minute — $label"
        } catch (e: Exception) {
            "Timer nahi laga (${e.javaClass.simpleName})."
        }
    }

    // ---------- Command history + favorites ----------
    private fun sp(ctx: Context) =
        ctx.getSharedPreferences("mahar_jarvis", Context.MODE_PRIVATE)

    fun recordCommand(ctx: Context, text: String) {
        if (text.isBlank()) return
        val list = history(ctx).toMutableList()
        list.remove(text); list.add(0, text)
        sp(ctx).edit().putString("history",
            list.take(30).joinToString("\n")).apply()
    }

    fun history(ctx: Context): List<String> =
        (sp(ctx).getString("history", "") ?: "")
            .split("\n").filter { it.isNotBlank() }

    fun favorites(ctx: Context): List<String> =
        (sp(ctx).getString("favorites", "") ?: "")
            .split("\n").filter { it.isNotBlank() }

    fun addFavorite(ctx: Context, text: String): String {
        val list = favorites(ctx).toMutableList()
        if (text in list) return "⭐ \"$text\" pehle se favorite hai."
        list.add(text)
        sp(ctx).edit().putString("favorites",
            list.take(12).joinToString("\n")).apply()
        return "⭐ Favorite bana liya: \"$text\" — chip dabate hi chalega."
    }

    fun removeFavorite(ctx: Context, text: String) {
        sp(ctx).edit().putString("favorites",
            favorites(ctx).filter { it != text }
                .joinToString("\n")).apply()
    }

    /** Routine: roz waqt par yaad/kaam — Reminders engine par. */
    fun addRoutine(ctx: Context, text: String, hour: Int,
                   minute: Int): String {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            if (timeInMillis <= System.currentTimeMillis())
                add(Calendar.DAY_OF_YEAR, 1)
        }
        Reminders.add(ctx, "🔁 Routine: $text", cal.timeInMillis, "daily")
        return "🔁 Routine lag gayi: roz %d:%02d par \"$text\" " +
            "yaad dilaoon ga.".format(hour, minute)
    }

    /** Poore din ki report — briefing + phone + history. */
    fun dayReport(ctx: Context): String {
        val sb = StringBuilder()
        sb.append(greetingNow(ctx)).append("\n\n")
        try { sb.append(Briefing.build(ctx)).append("\n\n") }
        catch (e: Exception) { }
        sb.append(phoneStatus(ctx))
        val hist = history(ctx)
        if (hist.isNotEmpty())
            sb.append("\n\n🕘 Aakhri hukum: " +
                hist.take(5).joinToString("; "))
        return sb.toString()
    }

    /** Jarvis hukum pehchano — mile to jawab, warna null (LLM chalega). */
    fun handleLocal(ctx: Context, raw: String): String? {
        if (!FeatureToggles.isOn(ctx, "jarvis")) return null
        val t = raw.lowercase()
        return when {
            t.contains("torch") && (t.contains("band") ||
                t.contains("off")) -> setTorch(ctx, false)
            t.contains("torch") -> setTorch(ctx, true)
            t.contains("battery") || t.contains("phone ki halat") ||
                t.contains("storage kitni") -> phoneStatus(ctx)
            t.contains("din ki report") || t.contains("day report") ||
                t.contains("aaj ki report") -> dayReport(ctx)
            t.contains("favorite banao") || t.contains("favourite banao") ->
                addFavorite(ctx, raw.substringAfter("banao").trim()
                    .ifBlank { history(ctx).firstOrNull() ?: "" })
            else -> {
                // "2 ghante ka alarm" = ab se 2 ghante baad
                val relMins = RelativeAlarm.parseMinutes(raw)
                if (relMins != null) {
                    val cal = Calendar.getInstance()
                    val (h, m) = RelativeAlarm.targetHourMinute(
                        cal.get(Calendar.HOUR_OF_DAY),
                        cal.get(Calendar.MINUTE), relMins)
                    return setAlarm(ctx, h, m,
                        "Mahar AI alarm (${relMins} minute baad)")
                }
                val timer = Regex("(\\d+)\\s*(minute|min).*timer|" +
                    "timer.*?(\\d+)\\s*(minute|min)").find(t)
                val alarm = Regex("alarm.*?(\\d{1,2})[:\\s](\\d{2})|" +
                    "(\\d{1,2})[:\\s](\\d{2}).*alarm").find(t)
                when {
                    timer != null -> {
                        val mins = (timer.groupValues[1]
                            .ifBlank { timer.groupValues[2] })
                            .toIntOrNull() ?: 5
                        setTimer(ctx, mins * 60, "Mahar AI timer")
                    }
                    alarm != null -> {
                        val h = (alarm.groupValues[1]
                            .ifBlank { alarm.groupValues[3] })
                            .toIntOrNull() ?: 7
                        val m = (alarm.groupValues[2]
                            .ifBlank { alarm.groupValues[4] })
                            .toIntOrNull() ?: 0
                        setAlarm(ctx, h, m, "Mahar AI alarm")
                    }
                    else -> null
                }
            }
        }
    }
}
