package os.mahar.ai

import android.Manifest
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.telecom.TelecomManager
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 📞 CALL DIAGNOSIS (v2.0) — "Coming calls kyon nahi utha rahe?"
 *
 * v1.9 me har gate KHAMOSH tha: Call Mode OFF ho, WhatsApp toggle OFF ho
 * (default OFF tha), notification-listener ijazat na ho, default dialer
 * na ho, screening route call REJECT kar de — user ko kuch pata nahi
 * chalta tha. Ab:
 *  - Har call event log hota hai (route + wajah, number/naam NAHI).
 *  - Call na uthe to wajah boli + likhi hui foran milti hai.
 *  - Setup checklist screen: har requirement ON/OFF + aik-tap fix.
 *  - SIM fallback route: default dialer na ho tab bhi
 *    ANSWER_PHONE_CALLS ijazat se TelecomManager.acceptRingingCall()
 *    se uthane ki koshish (CallWatchService).
 */
object CallDiag {

    data class Check(
        val id: String, val label: String, val ok: Boolean,
        val detail: String, val fixLabel: String = ""
    )

    private fun sp(ctx: Context) =
        ctx.getSharedPreferences("mahar_call_diag", Context.MODE_PRIVATE)

    // ---------- Event log (private data NAHI: sirf route + wajah) ----------
    fun log(ctx: Context, route: String, event: String) {
        try {
            val arr = JSONArray(sp(ctx).getString("events", "[]") ?: "[]")
            val out = JSONArray()
            out.put(JSONObject().put("t", System.currentTimeMillis())
                .put("r", route).put("e", event.take(220)))
            for (i in 0 until minOf(arr.length(), 29)) out.put(arr.get(i))
            sp(ctx).edit().putString("events", out.toString()).apply()
        } catch (e: Exception) { }
    }

    fun events(ctx: Context): List<Triple<Long, String, String>> {
        val out = mutableListOf<Triple<Long, String, String>>()
        try {
            val arr = JSONArray(sp(ctx).getString("events", "[]") ?: "[]")
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(Triple(o.optLong("t"), o.optString("r"),
                    o.optString("e")))
            }
        } catch (e: Exception) { }
        return out
    }

    fun eventsText(ctx: Context, max: Int = 8): String {
        val ev = events(ctx).take(max)
        if (ev.isEmpty()) return "(abhi koi call event log nahi hua)"
        val fmt = SimpleDateFormat("d MMM h:mm:ss a", Locale.US)
        return ev.joinToString("\n") {
            "${fmt.format(Date(it.first))} [${it.second}] ${it.third}"
        }
    }

    /**
     * Call na uthne ki wajah foran batao — boli bhi, likhi bhi.
     * Khamoshi kabhi nahi (v1.9 ki asal kami yahi thi).
     */
    fun explainMissed(ctx: Context, route: String, reason: String,
                      speak: Boolean = true) {
        log(ctx, route, "NAHI UTHI: $reason")
        CallMode.notify(ctx, "⚠️ Call nahi uthi ($route)",
            "$reason\nCall Mode > Setup check me ja kar theek karo, " +
                "ya chat me likho: call kyon nahi utha rahe",
            urgent = true)
        if (speak) {
            try {
                Voice.speak(ctx, "Call nahi uthi. $reason", force = true)
            } catch (e: Exception) { }
        }
        try { ClaudeReport.noteStuck("Call attend ($route)", reason) }
        catch (e: Exception) { }
    }

    // ---------- Gates ----------
    /** shouldHandle false hai to asal wajah kya hai? */
    fun gateReason(ctx: Context, number: String): String? {
        if (!FeatureToggles.isOn(ctx, "call_mode"))
            return "Call Mode feature Settings > Features me OFF hai."
        if (!CallMode.enabled(ctx))
            return "Call Mode switch OFF hai — Call Mode screen se ON karo."
        if (!CallMode.inSchedule(CallMode.schedule(ctx), CallMode.nowHour()))
            return "Schedule ke bahar ka waqt hai (schedule: " +
                "${CallMode.schedule(ctx)}, abhi ${CallMode.nowHour()} baje) — " +
                "is waqt call attend nahi karni thi."
        val filter = CallMode.contactsFilter(ctx)
        val saved = CallMode.isSavedContact(ctx, number)
        if (!CallMode.filterAllows(filter, saved))
            return "Contacts filter '${filter}' hai aur ye caller us me " +
                "nahi aata, is liye call chhod di."
        return null
    }

    fun perm(ctx: Context, p: String): Boolean =
        ContextCompat.checkSelfPermission(ctx, p) ==
            PackageManager.PERMISSION_GRANTED

    fun notifListenerOn(ctx: Context): Boolean = try {
        val flat = Settings.Secure.getString(ctx.contentResolver,
            "enabled_notification_listeners") ?: ""
        flat.contains(ctx.packageName)
    } catch (e: Exception) { false }

    fun batteryUnrestricted(ctx: Context): Boolean = try {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        pm.isIgnoringBatteryOptimizations(ctx.packageName)
    } catch (e: Exception) { false }

    fun checks(ctx: Context): List<Check> {
        val dialer = CallRoutes.isDefaultDialer(ctx)
        val screening = CallRoutes.isCallScreeningHeld(ctx)
        val answerPerm = Build.VERSION.SDK_INT < 26 ||
            perm(ctx, Manifest.permission.ANSWER_PHONE_CALLS)
        val phoneState = perm(ctx, Manifest.permission.READ_PHONE_STATE)
        val mic = perm(ctx, Manifest.permission.RECORD_AUDIO)
        val notif = Build.VERSION.SDK_INT < 33 ||
            perm(ctx, Manifest.permission.POST_NOTIFICATIONS)
        val sms = perm(ctx, Manifest.permission.SEND_SMS)
        val contacts = perm(ctx, Manifest.permission.READ_CONTACTS)
        val waOn = FeatureToggles.isOn(ctx, "whatsapp_call")
        val listener = notifListenerOn(ctx)
        val access = MaharAccessibilityService.isOn()
        val overlay = Perms.overlayOn(ctx)
        val battery = batteryUnrestricted(ctx)
        val inSched = CallMode.inSchedule(
            CallMode.schedule(ctx), CallMode.nowHour())
        return listOf(
            Check("call_mode", "Call Mode switch",
                CallMode.enabled(ctx) &&
                    FeatureToggles.isOn(ctx, "call_mode"),
                if (CallMode.enabled(ctx)) "ON hai" else
                    "OFF hai — switch OFF ho to koi call nahi uthegi",
                "ON karo"),
            Check("whatsapp", "WhatsApp Call Mode toggle", waOn,
                if (waOn) "ON hai" else
                    "OFF hai — WhatsApp call is ke baghair kabhi nahi uthegi",
                "ON karo"),
            Check("dialer", "Default phone app (SIM call uthana)", dialer,
                if (dialer) "Mahar AI default phone app hai — SIM call " +
                    "seedha utha sakta hai"
                else "Mahar AI default phone app NAHI hai. Fallback " +
                    "route (ANSWER_PHONE_CALLS) se koshish hogi, lekin " +
                    "pakka rasta yahi hai",
                "Default banao"),
            Check("screening", "Call-screening ijazat (SMS wala rasta)",
                screening,
                if (screening) "Mili hui hai — NOTE: ye rasta call " +
                    "UTHATA nahi, reject kar ke polite SMS bhejta hai"
                else "Nahi mili — SMS wala rasta band hai (call uthane " +
                    "ke liye ye lazmi nahi)",
                "Ijazat do"),
            Check("answer_perm", "Call uthane ki ijazat (ANSWER_PHONE_CALLS)",
                answerPerm && phoneState,
                "ANSWER_PHONE_CALLS: ${if (answerPerm) "haan" else "NAHI"}, " +
                    "READ_PHONE_STATE: ${if (phoneState) "haan" else "NAHI"}",
                "Permissions do"),
            Check("mic", "Mic ijazat (caller ko sunna)", mic,
                if (mic) "Mili hui hai" else
                    "NAHI mili — call uth bhi jaye to caller ki baat " +
                    "nahi sun sakoon ga", "Permissions do"),
            Check("notif", "Notification ijazat", notif,
                if (notif) "Mili hui hai" else
                    "NAHI mili — call ki khabar/report nahi dikhegi",
                "Permissions do"),
            Check("listener", "Notification access (WhatsApp call pehchanna)",
                listener,
                if (listener) "ON hai" else
                    "OFF hai — WhatsApp call aane ka pata hi nahi chalega. " +
                    "Settings > Notifications > Notification access > " +
                    "Mahar AI ON karo", "Settings kholo"),
            Check("accessibility", "App Control (Accessibility — Answer dabana)",
                access,
                if (access) "ON hai" else
                    "OFF hai — WhatsApp ka Answer button nahi daba sakoon ga",
                "ON karo"),
            Check("overlay", "Dusri apps ke upar dikhna (overlay)", overlay,
                if (overlay) "ON hai" else
                    "OFF hai — call screen/bubble upar nahi aa sakta",
                "ON karo"),
            Check("battery", "Battery unrestricted (background me zinda rehna)",
                battery,
                if (battery) "Unrestricted hai" else
                    "Battery optimization ON hai — phone Mahar AI ko " +
                    "background me band kar sakta hai, phir call miss hogi. " +
                    "Motorola/Edge par App Info > Battery > Unrestricted; " +
                    "saath Auto-start bhi ON rakho", "Theek karo"),
            Check("schedule", "Schedule / filter / ring delay", inSched,
                "Schedule: ${CallMode.schedule(ctx)}" +
                    (if (inSched) " (abhi window me hai)" else
                        " (ABHI window ke BAHAR hai — call nahi uthegi)") +
                    ", filter: ${CallMode.contactsFilter(ctx)}, " +
                    "ring delay: ${CallMode.ringDelaySec(ctx)}s" +
                    (if (CallMode.ringDelaySec(ctx) >= 10)
                        " (zyada hai — caller pehle kaat sakta hai)" else ""),
                "Settings kholo"),
            Check("sms_contacts", "SMS + Contacts ijazat", sms && contacts,
                "SMS: ${if (sms) "haan" else "NAHI"} (SMS report ke liye), " +
                    "Contacts: ${if (contacts) "haan" else "NAHI"} " +
                    "(caller naam/filter ke liye)", "Permissions do"),
            Check("apikey", "AI key (guftagu ka dimaag)",
                Prefs.hasAnyKey(ctx),
                if (Prefs.hasAnyKey(ctx)) "Key lagi hui hai" else
                    "Koi API key nahi — call uth bhi jaye to baat nahi " +
                    "ho sakegi", "Key lagao")
        )
    }

    /** SIM call kyun nahi uthegi — rukawaton ki list (khaali = tayyar). */
    fun simBlockers(ctx: Context): List<String> {
        val out = mutableListOf<String>()
        gateReason(ctx, "")?.let {
            if (!it.contains("filter")) out.add(it)
        }
        val dialer = CallRoutes.isDefaultDialer(ctx)
        val answerPerm = Build.VERSION.SDK_INT < 26 ||
            perm(ctx, Manifest.permission.ANSWER_PHONE_CALLS)
        val phoneState = perm(ctx, Manifest.permission.READ_PHONE_STATE)
        if (!dialer && !(answerPerm && phoneState))
            out.add("Na default phone app hai, na call uthane ki ijazat " +
                "(ANSWER_PHONE_CALLS + READ_PHONE_STATE) — SIM call " +
                "uthane ka koi rasta nahi.")
        if (!perm(ctx, Manifest.permission.RECORD_AUDIO))
            out.add("Mic ijazat nahi — caller ko sun nahi sakoon ga.")
        if (CallRoutes.isCallScreeningHeld(ctx) && !dialer)
            out.add("Call-screening rasta active hai: ye call REJECT kar " +
                "ke SMS bhejta hai, uthata nahi. Uthane ke liye default " +
                "phone app banao.")
        return out
    }

    fun waBlockers(ctx: Context): List<String> {
        val out = mutableListOf<String>()
        if (!CallMode.enabled(ctx) ||
            !FeatureToggles.isOn(ctx, "call_mode"))
            out.add("Call Mode switch OFF hai.")
        if (!FeatureToggles.isOn(ctx, "whatsapp_call"))
            out.add("WhatsApp Call Mode toggle OFF hai.")
        if (!notifListenerOn(ctx))
            out.add("Notification access OFF hai — WhatsApp call ka " +
                "pata hi nahi chalega.")
        if (!MaharAccessibilityService.isOn())
            out.add("App Control (Accessibility) OFF hai — Answer " +
                "button nahi daba sakoon ga.")
        if (!CallMode.inSchedule(CallMode.schedule(ctx), CallMode.nowHour()))
            out.add("Schedule window ke bahar ka waqt hai.")
        return out
    }

    fun summaryText(ctx: Context): String {
        val sim = simBlockers(ctx)
        val wa = waBlockers(ctx)
        val sb = StringBuilder()
        sb.append("📞 Call check — asal halat:\n\n")
        sb.append("SIM call: ").append(
            if (sim.isEmpty()) "✅ tayyar hai, call uthni chahiye.\n"
            else "❌ nahi uthegi, wajah:\n" +
                sim.joinToString("\n") { "• $it" } + "\n")
        sb.append("\nWhatsApp call: ").append(
            if (wa.isEmpty()) "✅ tayyar hai (best-effort).\n"
            else "❌ nahi uthegi, wajah:\n" +
                wa.joinToString("\n") { "• $it" } + "\n")
        sb.append("\nSetup checklist:\n")
        for (c in checks(ctx))
            sb.append(if (c.ok) "✅ " else "❌ ")
                .append(c.label).append(" — ").append(c.detail)
                .append("\n")
        sb.append("\nAakhri call events:\n").append(eventsText(ctx))
        sb.append("\n\nTheek karne ke liye Call Mode screen par " +
            "\"Setup check\" kholo — har ❌ ke saath aik-tap fix button hai.")
        return sb.toString()
    }

    /** Muse report ke liye — private data bilkul nahi. */
    fun reportSection(ctx: Context): String {
        val sb = StringBuilder()
        sb.append("CALL MODE: switch=")
            .append(if (CallMode.enabled(ctx)) "ON" else "OFF")
            .append(", feature=")
            .append(if (FeatureToggles.isOn(ctx, "call_mode")) "ON" else "OFF")
            .append(", whatsapp_toggle=")
            .append(if (FeatureToggles.isOn(ctx, "whatsapp_call")) "ON" else "OFF")
            .append(", schedule=").append(CallMode.schedule(ctx))
            .append(", filter=").append(CallMode.contactsFilter(ctx))
            .append(", ring_delay=").append(CallMode.ringDelaySec(ctx))
            .append("s\n")
        sb.append("ROLES: default_dialer=")
            .append(CallRoutes.isDefaultDialer(ctx))
            .append(", call_screening=")
            .append(CallRoutes.isCallScreeningHeld(ctx)).append("\n")
        sb.append("PERMISSIONS: ")
        sb.append(checks(ctx).joinToString(", ") {
            "${it.id}=${if (it.ok) "OK" else "NAHI"}"
        }).append("\n")
        sb.append("SIM BLOCKERS: ")
            .append(simBlockers(ctx).ifEmpty { listOf("koi nahi") }
                .joinToString(" | ")).append("\n")
        sb.append("WHATSAPP BLOCKERS: ")
            .append(waBlockers(ctx).ifEmpty { listOf("koi nahi") }
                .joinToString(" | ")).append("\n")
        sb.append("CALL EVENT LOG (number/naam nahi):\n")
            .append(eventsText(ctx, 12))
        return sb.toString()
    }

    /** "call kyon nahi utha rahe" jaisi baat = diagnose intent. Pure. */
    fun isCallQuestion(raw: String): Boolean {
        val t = " " + raw.lowercase().trim() + " "
        if (!t.contains("call")) return false
        val why = listOf("kyon", "kyun", "kyu", "nahi utha", "nahi uth",
            "utha rahe", "utha raha", "attend nahi", "nahi kar raha",
            "masla", "check", "setup", "theek karo", "diagnose",
            "coming call", "incoming call", "miss ho", "nahi aati",
            "nahi ati")
        return why.any { t.contains(it) }
    }
}

/** Guftagu ke speak/listen hisse — SIM fallback + WhatsApp dono ke liye. */
object CallTalk {
    private val handler = Handler(Looper.getMainLooper())

    fun speakFn(ctx: Context): (String, () -> Unit) -> Unit =
        { text, done ->
            Voice.speak(ctx, text, force = true)
            handler.postDelayed({
                var waited = 0
                val check = object : Runnable {
                    override fun run() {
                        waited += 400
                        if (!Voice.isSpeaking() || waited > 30000) done()
                        else handler.postDelayed(this, 400)
                    }
                }
                handler.postDelayed(check, 600)
            }, 300)
        }

    fun listenFn(ctx: Context): ((String?) -> Unit) -> Unit =
        { callback ->
            handler.post {
                Voice.listenOnce(ctx,
                    onState = { state ->
                        if (state.startsWith("error")) callback(null)
                    },
                    onResult = { callback(it) },
                    onPartial = { partial ->
                        if (partial.length > 3 && Voice.isSpeaking() &&
                            !Voice.isEcho(partial, Voice.currentSpokenText()))
                            Voice.stopSpeaking()
                    })
            }
        }

    fun speaker(ctx: Context, on: Boolean) {
        try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE)
                as AudioManager
            @Suppress("DEPRECATION") am.isSpeakerphoneOn = on
        } catch (e: Exception) { }
    }
}

/**
 * SIM FALLBACK WATCHER (v2.0): default dialer na ho tab bhi, Call Mode
 * ON ho to ye foreground service ringing sunti hai aur ring delay ke
 * baad TelecomManager.acceptRingingCall() se uthane ki koshish karti
 * hai (ANSWER_PHONE_CALLS ijazat lazmi). Na uth sake to wajah boli +
 * likhi hui. Default dialer ho to InCallService asal rasta hai,
 * ye sirf log rakhta hai.
 */
class CallWatchService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var callback: TelephonyCallback? = null
    @Suppress("DEPRECATION") private var listener: PhoneStateListener? = null
    @Volatile private var ringing = false
    @Volatile private var answeredByUs = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundWithNote()
        register()
        CallDiag.log(this, "SIM", "Call watcher service shuru hua.")
    }

    override fun onStartCommand(intent: Intent?, flags: Int,
                                startId: Int): Int {
        startForegroundWithNote()
        if (!CallMode.enabled(this)) stopSelf()
        return START_STICKY
    }

    override fun onDestroy() {
        unregister()
        super.onDestroy()
    }

    private fun startForegroundWithNote() {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE)
                as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(NotificationChannel(
                    "mahar_call_watch", "Mahar AI Call Mode",
                    NotificationManager.IMPORTANCE_LOW))
            }
            val pi = PendingIntent.getActivity(this, 78,
                Intent(this, CallModeActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE)
            val notif = NotificationCompat.Builder(this, "mahar_call_watch")
                .setSmallIcon(android.R.drawable.sym_call_incoming)
                .setContentTitle("📞 Call Mode ON hai")
                .setContentText("Call aye to Mahar AI attend karega. " +
                    "Band karne ke liye tap karo.")
                .setContentIntent(pi)
                .setOngoing(true)
                .build()
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(7801, notif,
                    android.content.pm.ServiceInfo
                        .FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else startForeground(7801, notif)
        } catch (e: Exception) { }
    }

    private fun register() {
        try {
            val tm = getSystemService(Context.TELEPHONY_SERVICE)
                as TelephonyManager
            if (Build.VERSION.SDK_INT >= 31) {
                val cb = object : TelephonyCallback(),
                    TelephonyCallback.CallStateListener {
                    override fun onCallStateChanged(state: Int) =
                        onState(state)
                }
                callback = cb
                tm.registerTelephonyCallback(mainExecutor, cb)
            } else {
                @Suppress("DEPRECATION")
                val l = object : PhoneStateListener() {
                    @Deprecated("Deprecated in Java")
                    override fun onCallStateChanged(state: Int,
                                                    phoneNumber: String?) =
                        onState(state)
                }
                listener = l
                @Suppress("DEPRECATION")
                tm.listen(l, PhoneStateListener.LISTEN_CALL_STATE)
            }
        } catch (e: Exception) {
            CallDiag.log(this, "SIM",
                "Watcher register nahi hua: ${e.javaClass.simpleName} " +
                    "(READ_PHONE_STATE ijazat check karo)")
        }
    }

    private fun unregister() {
        try {
            val tm = getSystemService(Context.TELEPHONY_SERVICE)
                as TelephonyManager
            if (Build.VERSION.SDK_INT >= 31) {
                callback?.let { tm.unregisterTelephonyCallback(it) }
            } else {
                @Suppress("DEPRECATION")
                listener?.let { tm.listen(it, PhoneStateListener.LISTEN_NONE) }
            }
        } catch (e: Exception) { }
    }

    private fun onState(state: Int) {
        when (state) {
            TelephonyManager.CALL_STATE_RINGING -> {
                if (ringing) return
                ringing = true
                answeredByUs = false
                CallDiag.log(this, "SIM", "Incoming SIM call ringing.")
                val gate = CallDiag.gateReason(this, "")
                if (gate != null) {
                    if (CallMode.enabled(this))
                        CallDiag.explainMissed(this, "SIM", gate)
                    else CallDiag.log(this, "SIM",
                        "Mode OFF tha, call aam tarah ayi: $gate")
                    return
                }
                if (CallRoutes.isDefaultDialer(this)) {
                    CallDiag.log(this, "SIM",
                        "Default dialer rasta (InCallService) uthayega.")
                    return
                }
                if (CallRoutes.isCallScreeningHeld(this)) {
                    CallDiag.log(this, "SIM",
                        "Screening rasta call reject + SMS karega " +
                            "(uthayega nahi).")
                    return
                }
                val delay = CallMode.ringDelaySec(this) * 1000L
                handler.postDelayed({ tryAccept() }, delay)
            }
            TelephonyManager.CALL_STATE_OFFHOOK -> {
                if (ringing && !answeredByUs)
                    CallDiag.log(this, "SIM",
                        "Call uth gayi (user ya doosra rasta).")
                ringing = false
            }
            TelephonyManager.CALL_STATE_IDLE -> {
                if (ringing && !answeredByUs && CallMode.enabled(this) &&
                    CallDiag.gateReason(this, "") == null &&
                    !CallRoutes.isDefaultDialer(this) &&
                    !CallRoutes.isCallScreeningHeld(this)) {
                    CallDiag.explainMissed(this, "SIM",
                        "Caller ne ring delay (${CallMode.ringDelaySec(this)}s) " +
                            "se pehle call kaat di, ya uthane ki koshish " +
                            "naakaam hui. Ring delay kam kar ke dekho.")
                }
                ringing = false
                answeredByUs = false
            }
        }
    }

    private fun tryAccept() {
        if (!ringing || answeredByUs) return
        if (CallDiag.gateReason(this, "") != null) return
        val ctx = applicationContext
        try {
            val tm = getSystemService(Context.TELECOM_SERVICE)
                as TelecomManager
            @Suppress("MissingPermission")
            tm.acceptRingingCall()
            answeredByUs = true
            CallDiag.log(ctx, "SIM",
                "Fallback route se call utha li (acceptRingingCall).")
            CallMode.notify(ctx, "📞 Call Mode baat kar raha hai",
                "SIM call Mahar AI ne uthai hai. Khud baat karni ho " +
                    "to Call Mode band karo.")
            handler.postDelayed({
                CallTalk.speaker(ctx, true)
                CallConversation.run(ctx, "", "SIM caller",
                    speak = CallTalk.speakFn(ctx),
                    listen = CallTalk.listenFn(ctx),
                    hangUp = {
                        CallTalk.speaker(ctx, false)
                        try {
                            val t = ctx.getSystemService(
                                Context.TELECOM_SERVICE) as TelecomManager
                            if (Build.VERSION.SDK_INT >= 28)
                                @Suppress("MissingPermission") t.endCall()
                        } catch (e: Exception) { }
                    })
            }, 800)
        } catch (e: SecurityException) {
            CallDiag.explainMissed(ctx, "SIM",
                "Phone ne call uthane se mana kar diya (ijazat/role " +
                    "masla). Mahar AI ko default phone app banao — " +
                    "Setup check me aik-tap button hai.")
        } catch (e: Exception) {
            CallDiag.explainMissed(ctx, "SIM",
                "Call uthane ki koshish naakaam: ${e.javaClass.simpleName}. " +
                    "Setup check dekho.")
        }
    }

    companion object {
        fun start(ctx: Context) {
            try {
                val i = Intent(ctx, CallWatchService::class.java)
                if (Build.VERSION.SDK_INT >= 26)
                    ctx.startForegroundService(i)
                else ctx.startService(i)
            } catch (e: Exception) {
                CallDiag.log(ctx, "SIM",
                    "Watcher start nahi hua: ${e.javaClass.simpleName}")
            }
        }

        fun stop(ctx: Context) {
            try { ctx.stopService(Intent(ctx, CallWatchService::class.java)) }
            catch (e: Exception) { }
        }

        fun sync(ctx: Context) {
            if (CallMode.enabled(ctx) &&
                FeatureToggles.isOn(ctx, "call_mode")) start(ctx)
            else stop(ctx)
        }
    }
}

/** Incoming call screen (default dialer UI) — Answer/Reject + auto note. */
class IncomingCallActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        val p = Ui.palette(this)
        Ui.applyWindow(this, p)
        val root = Ui.col(this)
        root.setPadding(Ui.dp(this, 24), Ui.dp(this, 32),
            Ui.dp(this, 24), Ui.dp(this, 32))
        root.setBackgroundColor(p.bg)
        val caller = intent?.getStringExtra("caller") ?: "Incoming call"
        val title = Ui.text(this, "📞 $caller", 26f, p.text, bold = true)
        title.gravity = android.view.Gravity.CENTER
        root.addView(title)
        root.addView(Ui.space(this, 10))
        val sub = Ui.text(this,
            if (CallMode.enabled(this))
                "Call Mode ON hai — Mahar AI ${CallMode.ringDelaySec(this)} " +
                    "second me khud utha kar baat karega. Khud uthana ho " +
                    "to Answer dabao."
            else "Incoming call",
            15f, p.muted)
        sub.gravity = android.view.Gravity.CENTER
        root.addView(sub)
        root.addView(Ui.space(this, 16))
        // LIVE STATUS: utha li / bol raha / sun raha — confusion khatam
        val live = Ui.text(this,
            CallTalk.liveStatus.ifBlank { "⏳ Call aa rahi hai…" },
            17f, p.text, bold = true)
        live.gravity = android.view.Gravity.CENTER
        root.addView(live)
        CallTalk.statusListener = { st ->
            runOnUiThread { live.text = st }
        }
        root.addView(Ui.space(this, 28))
        val answer = Ui.primaryButton(this, p, "✅ Answer")
        answer.setOnClickListener {
            MaharInCallService.answerPending()
            finish()
        }
        root.addView(answer, Ui.lp())
        root.addView(Ui.space(this, 12))
        val reject = Ui.ghostButton(this, p, "❌ Reject")
        reject.setOnClickListener {
            MaharInCallService.rejectPending()
            finish()
        }
        root.addView(reject, Ui.lp())
        setContentView(root)
    }
}

/** ✅ Setup checklist — har requirement ON/OFF + aik-tap fix. */
class CallDiagActivity : Activity() {
    private lateinit var p: Ui.Palette

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Ui.palette(this)
        Ui.applyWindow(this, p)
        build()
    }

    override fun onResume() { super.onResume(); build() }

    private fun build() {
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(p.bg)
        val root = Ui.col(this)
        root.setPadding(Ui.dp(this, 20), Ui.dp(this, 20),
            Ui.dp(this, 20), Ui.dp(this, 32))
        scroll.addView(root)

        val head = Ui.row(this)
        val back = Ui.text(this, "←", 24f, p.text, bold = true)
        back.setPadding(Ui.dp(this, 8), Ui.dp(this, 4),
            Ui.dp(this, 12), Ui.dp(this, 4))
        back.setOnClickListener { finish() }
        head.addView(back)
        head.addView(Ui.text(this, "✅ Call Setup Check", 22f, p.text,
            bold = true))
        root.addView(head)
        root.addView(Ui.space(this, 10))

        val sim = CallDiag.simBlockers(this)
        val wa = CallDiag.waBlockers(this)
        val verdict = Ui.card(this, p)
        verdict.addView(Ui.text(this,
            "SIM call: " + if (sim.isEmpty()) "✅ tayyar hai"
            else "❌ ${sim.size} rukawat hai", 16f, p.text, bold = true))
        verdict.addView(Ui.space(this, 4))
        verdict.addView(Ui.text(this,
            "WhatsApp call: " + if (wa.isEmpty()) "✅ tayyar hai (best-effort)"
            else "❌ ${wa.size} rukawat hai", 16f, p.text, bold = true))
        verdict.addView(Ui.space(this, 6))
        verdict.addView(Ui.text(this,
            "Neeche har ❌ ko aik tap se theek karo. Sab ✅ ho jaye " +
                "to test call karo — call na uthe to wajah yahin " +
                "event log me milegi, khamoshi nahi hogi.",
            13f, p.muted))
        root.addView(verdict)
        root.addView(Ui.space(this, 16))

        for (c in CallDiag.checks(this)) {
            val card = Ui.card(this, p)
            val row = Ui.row(this)
            row.addView(Ui.text(this,
                (if (c.ok) "✅ " else "❌ ") + c.label,
                15f, p.text, bold = true),
                Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            if (!c.ok && c.fixLabel.isNotBlank()) {
                val fix = Ui.chip(this, p, c.fixLabel)
                fix.setOnClickListener { fix(c.id) }
                row.addView(fix)
            }
            card.addView(row)
            card.addView(Ui.space(this, 4))
            card.addView(Ui.text(this, c.detail, 13f, p.muted))
            root.addView(card)
            root.addView(Ui.space(this, 10))
        }

        root.addView(Ui.space(this, 6))
        root.addView(Ui.text(this, "🕐 Aakhri call events", 16f, p.text,
            bold = true))
        root.addView(Ui.space(this, 6))
        root.addView(Ui.text(this, CallDiag.eventsText(this, 12),
            13f, p.muted))
        root.addView(Ui.space(this, 16))
        val reportBtn = Ui.primaryButton(this, p,
            "📧 Ye halat Muse ko report bhejo")
        reportBtn.setOnClickListener {
            val body = ClaudeReport.build(this,
                task = "Coming calls kyon nahi utha rahe",
                stuck = "Call attend nahi hui — setup check ki halat " +
                    "report me hai",
                neededSkill = "call_diagnose")
            val opened = ClaudeReport.openEmail(this, body)
            if (!opened) ClaudeReport.share(this, body)
            Toast.makeText(this, ClaudeReport.TELL_USER,
                Toast.LENGTH_LONG).show()
        }
        root.addView(reportBtn, Ui.lp())
        setContentView(scroll)
    }

    private fun fix(id: String) {
        when (id) {
            "call_mode" -> {
                FeatureToggles.setOn(this, "call_mode", true)
                CallMode.setEnabled(this, true)
                Toast.makeText(this, "Call Mode ON 📞",
                    Toast.LENGTH_SHORT).show()
                build()
            }
            "whatsapp" -> {
                FeatureToggles.setOn(this, "whatsapp_call", true)
                Toast.makeText(this, "WhatsApp Call Mode ON 📞",
                    Toast.LENGTH_SHORT).show()
                build()
            }
            "dialer" -> CallRoutes.requestDefaultDialer(this)
            "screening" -> CallRoutes.requestCallScreening(this)
            "answer_perm", "mic", "notif", "sms_contacts" ->
                requestCallPermissions()
            "listener" -> try {
                startActivity(Intent(
                    Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
            "accessibility" -> Perms.showAccessibilityGuide(this)
            "overlay" -> Perms.openOverlaySettings(this)
            "battery" -> try {
                startActivity(Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:$packageName")))
            } catch (e: Exception) { Perms.openAppInfo(this) }
            "schedule" -> startActivity(
                Intent(this, CallSettingsActivity::class.java))
            "apikey" -> startActivity(
                Intent(this, SettingsActivity::class.java))
            else -> Perms.openAppInfo(this)
        }
    }

    private fun requestCallPermissions() {
        val wanted = mutableListOf(
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.SEND_SMS,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CALL_PHONE)
        if (Build.VERSION.SDK_INT >= 26)
            wanted.add(Manifest.permission.ANSWER_PHONE_CALLS)
        if (Build.VERSION.SDK_INT >= 33)
            wanted.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing = wanted.filter { !CallDiag.perm(this, it) }
        if (missing.isEmpty())
            Toast.makeText(this, "Permissions pehle se mili hui hain ✅",
                Toast.LENGTH_SHORT).show()
        else ActivityCompat.requestPermissions(
            this, missing.toTypedArray(), 72)
    }
}
