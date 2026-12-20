package os.mahar.ai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Base64
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Wake word "Mahar" — best-effort, free, on-device recognizer loop.
 * Sach: ye dedicated wake-word engine nahi; phone ka speech recognizer
 * baar baar sunta hai, is liye battery zyada lagti hai aur kabhi miss/
 * ghalat bhi ho sakta hai. Default OFF hai.
 */
/**
 * Wake state — SINGLE SOURCE (v2.9): Settings/Features/notification
 * sab yahin se parhte hain, ON/OFF har jagah aik jaisa dikhta hai.
 */
object WakeState {
    @Volatile var serviceAlive = false
    @Volatile var listening = false
    @Volatile var lastWakeAt = 0L
    @Volatile var lastError = ""

    fun statusLine(ctx: Context): String {
        val on = FeatureToggles.isOn(ctx, "wake_word")
        val mic = Perms.micOn(ctx)
        val battery = WakeWordService.batteryUnrestricted(ctx)
        return when {
            !on -> "⚪ Wake word OFF hai — ON karo to \"Hello Mahar\" " +
                "par jagunga."
            !mic -> "🎙️ Wake word ON hai lekin microphone permission " +
                "nahi — is liye sun nahi sakta. Neeche button se do."
            !serviceAlive -> "⚠️ Wake word ON hai lekin service zinda " +
                "nahi (battery ne band ki hogi) — app khulte hi " +
                "dobara chalu kar doon ga, battery Unrestricted karo."
            else -> "🟢 Wake word ON + service zinda + sun raha hoon" +
                (if (battery) " + battery Unrestricted ✅"
                 else " — battery abhi restricted hai ⚠️") +
                ". \"Hello Mahar\" bolo."
        }
    }
}

class WakeWordService : Service() {

    private var recognizer: SpeechRecognizer? = null
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var running = false
    @Volatile private var listening = false
    private var errorStreak = 0
    private var lastWake = 0L
    private var localeFlip = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        WakeState.serviceAlive = true
        // Microphone FGS type lazmi (Android 14): baghair type ke
        // service khamoshi se mar jati thi — wake kaam hi nahi karta tha
        try {
            if (Build.VERSION.SDK_INT >= 29 && Perms.micOn(this))
                startForeground(NOTIF_ID, buildNotification(),
                    android.content.pm.ServiceInfo
                        .FOREGROUND_SERVICE_TYPE_MICROPHONE)
            else startForeground(NOTIF_ID, buildNotification())
        } catch (e: Exception) {
            try {
                val nm = getSystemService(NotificationManager::class.java)
                nm.notify(NOTIF_ID, buildNotification())
            } catch (e2: Exception) { }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int,
                                startId: Int): Int {
        if (intent?.action == ACTION_SIMULATE) {
            onWake()
            return START_STICKY
        }
        if (!FeatureToggles.isOn(this, "wake_word")) {
            stopSelf(); return START_NOT_STICKY
        }
        if (!Perms.micOn(this)) {
            WakeState.lastError = "mic permission nahi"
            Notify.show(this, 7104, "🎙️ Wake word: mic permission nahi",
                "Microphone permission ke baghair \"Hello Mahar\" " +
                    "sun nahi sakta. Tap karo, permission do.")
            stopSelf(); return START_NOT_STICKY
        }
        // Dobara start par dusra loop NAHI — aik hi sunne wala.
        if (!running) {
            running = true
            main.post { listenLoop() }
        }
        return START_STICKY
    }

    /** App recent se hata di jaye to bhi wake word wapas aye (toggle ON ho). */
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (FeatureToggles.isOn(this, "wake_word")) {
            try {
                val restart = Intent(this, WakeWordService::class.java)
                val pi = PendingIntent.getService(this, 7102, restart,
                    PendingIntent.FLAG_ONE_SHOT or
                        PendingIntent.FLAG_IMMUTABLE)
                val am = getSystemService(
                    android.app.AlarmManager::class.java)
                am.set(android.app.AlarmManager.RTC_WAKEUP,
                    System.currentTimeMillis() + 2000, pi)
            } catch (e: Exception) { }
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        WakeState.serviceAlive = false
        WakeState.listening = false
        running = false
        listening = false
        main.removeCallbacksAndMessages(null)
        try { recognizer?.destroy() } catch (e: Exception) { }
        recognizer = null
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(
                "mahar_wake", "Wake word",
                NotificationManager.IMPORTANCE_LOW))
        }
        val open = PendingIntent.getActivity(this, 7103,
            Intent(this, SettingsActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, "mahar_wake")
            .setSmallIcon(R.drawable.ic_stat_mascot)
            .setContentTitle("\uD83D\uDDE3\uFE0F \"Mahar\" sun raha hoon (best-effort)")
            .setContentText("Naam lo, main jag jaunga. Ye phone ka " +
                "recognizer hai, dedicated wake engine nahi — kabhi " +
                "miss ho sakta hai, battery zyada lagti hai. " +
                "Sensitivity Settings > Voice me hai.")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    private fun sensitivity() =
        WakeWord.sensitivityOf(Prefs.wakeSensitivity(this))

    private fun listenLoop() {
        if (!running || listening) return
        if (!FeatureToggles.isOn(this, "wake_word")) { stopSelf(); return }
        try {
            if (recognizer == null) {
                recognizer = SpeechRecognizer.createSpeechRecognizer(this)
                recognizer?.setRecognitionListener(object :
                    RecognitionListener {
                    override fun onResults(results: Bundle?) {
                        listening = false
                        errorStreak = 0
                        val texts = results?.getStringArrayList(
                            SpeechRecognizer.RESULTS_RECOGNITION)
                            ?: arrayListOf()
                        handleHeard(texts)
                        restart(350)
                    }
                    override fun onError(error: Int) {
                        listening = false
                        errorStreak++
                        val delay = WakeWord.restartDelayMs(
                            error, errorStreak)
                        if (delay < 0) {
                            // Permission nahi — loop band, wajah saaf.
                            Notify.show(this@WakeWordService, 7104,
                                "Wake word band hai",
                                "Microphone permission nahi hai. " +
                                    "Settings > Voice se permission do, " +
                                    "phir wake word ON karo.")
                            stopSelf()
                        } else restart(delay)
                    }
                    override fun onPartialResults(partial: Bundle?) {
                        // Foran respond: partial me naam aate hi jag jao
                        val texts = partial?.getStringArrayList(
                            SpeechRecognizer.RESULTS_RECOGNITION)
                            ?: arrayListOf()
                        handleHeard(texts)
                    }
                    override fun onReadyForSpeech(params: Bundle?) { }
                    override fun onBeginningOfSpeech() { }
                    override fun onRmsChanged(rmsdB: Float) { }
                    override fun onBufferReceived(buffer: ByteArray?) { }
                    override fun onEndOfSpeech() { }
                    override fun onEvent(eventType: Int, params: Bundle?) { }
                })
            }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                // "Hello Mahar" English hai, "suno mahar" Urdu —
                // dono locale baari baari, aik par atka na rahe
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE,
                    if (localeFlip) "en-US" else "ur-PK")
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            listening = true
            WakeState.listening = true
            localeFlip = !localeFlip
            recognizer?.startListening(intent)
        } catch (e: Exception) {
            listening = false
            errorStreak++
            restart(WakeWord.restartDelayMs(5, errorStreak)
                .coerceAtLeast(700))
        }
    }

    private fun restart(delayMs: Long) {
        if (!running) return
        main.postDelayed({ listenLoop() }, delayMs)
    }

    private fun handleHeard(texts: List<String>) {
        val s = sensitivity()
        if (texts.none { WakeWord.isWake(it, s) }) return
        val now = System.currentTimeMillis()
        if (now - lastWake < 8000) return
        lastWake = now
        onWake()
    }

    /**
     * Jag gaya: "Ji Rehan" + bubble foran + app khule + mic sunna
     * shuru (wake_listen). Background se activity Android rok de to
     * full-screen notification rasta. Sach: screen OFF/locked par
     * Android har app ko rokta hai — unlock ke baad hi khulega.
     */
    private fun onWake() {
        WakeState.lastWakeAt = System.currentTimeMillis()
        val name = Prefs.userName(this).ifBlank { "Rehan" }
        Voice.speak(this, "Ji $name, sun raha hoon.", force = true)
        try { OverlayService.show(this) } catch (e: Exception) { }
        val open = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra("wake_listen", true)
        var opened = false
        try {
            startActivity(open)
            opened = true
        } catch (e: Exception) { }
        if (!opened || !OverlayService.canShow(this)) {
            // Full-screen intent: lock/background me bhi app samne
            try {
                val pi = PendingIntent.getActivity(this, 7105, open,
                    PendingIntent.FLAG_UPDATE_CURRENT or
                        PendingIntent.FLAG_IMMUTABLE)
                val nm = getSystemService(NotificationManager::class.java)
                if (Build.VERSION.SDK_INT >= 26) {
                    nm.createNotificationChannel(NotificationChannel(
                        "mahar_wake_alert", "Wake word jagna",
                        NotificationManager.IMPORTANCE_HIGH))
                }
                val notif = NotificationCompat.Builder(
                        this, "mahar_wake_alert")
                    .setSmallIcon(R.drawable.ic_stat_mascot)
                    .setContentTitle("🗣️ Ji $name — sun raha hoon")
                    .setContentText("Mahar AI jag gaya, hukum bolo.")
                    .setContentIntent(pi)
                    .setFullScreenIntent(pi, true)
                    .setAutoCancel(true)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .build()
                nm.notify(7106, notif)
            } catch (e: Exception) { }
        }
    }

    companion object {
        private const val NOTIF_ID = 7101
        const val ACTION_SIMULATE = "os.mahar.ai.WAKE_SIMULATE"

        fun batteryUnrestricted(ctx: Context): Boolean = try {
            val pm = ctx.getSystemService(
                android.os.PowerManager::class.java)
            pm.isIgnoringBatteryOptimizations(ctx.packageName)
        } catch (e: Exception) { false }

        /** Battery Unrestricted guide — system screen kholo. */
        fun openBatteryGuide(ctx: Context) {
            try {
                val i = Intent(android.provider.Settings
                    .ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    android.net.Uri.parse("package:" + ctx.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(i)
            } catch (e: Exception) {
                try {
                    ctx.startActivity(Intent(android.provider.Settings
                        .ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e2: Exception) { }
            }
        }

        /**
         * State sync (v2.9): toggle ON + mic ho to service zinda
         * rakho (app khulne par bhi — battery ne mari ho to wapas),
         * OFF ho to band. Har jagah se yahi bulaya jata hai.
         */
        fun sync(ctx: Context) {
            if (!FeatureToggles.isOn(ctx, "wake_word")) {
                stop(ctx); return
            }
            if (!Perms.micOn(ctx)) {
                WakeState.lastError = "mic permission nahi"
                return
            }
            if (!WakeState.serviceAlive) start(ctx)
        }

        /** Settings test button: asal wake wala rasta simulate karo. */
        fun simulate(ctx: Context) {
            try {
                val i = Intent(ctx, WakeWordService::class.java)
                    .setAction(ACTION_SIMULATE)
                if (Build.VERSION.SDK_INT >= 26)
                    ctx.startForegroundService(i)
                else ctx.startService(i)
            } catch (e: Exception) {
                // Service na chale to bhi test ka result dikhao
                Voice.speak(ctx, "Ji " +
                    Prefs.userName(ctx).ifBlank { "Rehan" } +
                    ", sun raha hoon.", force = true)
                try {
                    ctx.startActivity(Intent(ctx, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .putExtra("wake_listen", true))
                } catch (e2: Exception) { }
            }
        }

        fun start(ctx: Context) {
            try {
                val intent = Intent(ctx, WakeWordService::class.java)
                if (Build.VERSION.SDK_INT >= 26)
                    ctx.startForegroundService(intent)
                else ctx.startService(intent)
            } catch (e: Exception) { }
        }
        fun stop(ctx: Context) {
            try { ctx.stopService(Intent(ctx, WakeWordService::class.java)) }
            catch (e: Exception) { }
        }
    }
}

/**
 * Notification summary — opt-in. Sab kuch sirf is phone par rehta hai,
 * kahin upload nahi hota. Urgent lage to foran bata deta hai.
 */
class MaharNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        // WhatsApp call detection notif_summary se alag hai
        try {
            val ex = sbn.notification.extras
            val actions = sbn.notification.actions?.toList() ?: emptyList()
            val answerAction = actions.firstOrNull {
                val t = it.title?.toString()?.lowercase() ?: ""
                t.contains("answer") || t.contains("accept") ||
                    t.contains("jawab")
            }?.actionIntent
            WhatsAppCall.onIncoming(this, sbn.packageName,
                ex.getCharSequence("android.title")?.toString() ?: "",
                ex.getCharSequence("android.text")?.toString() ?: "",
                sbn.notification.category,
                answerIntent = answerAction,
                openIntent = sbn.notification.contentIntent)
        } catch (e: Exception) { }
        if (!FeatureToggles.isOn(this, "notif_summary")) return
        if (sbn.packageName == packageName) return
        try {
            val extras = sbn.notification.extras
            val title = extras.getCharSequence("android.title")
                ?.toString() ?: ""
            val text = extras.getCharSequence("android.text")
                ?.toString() ?: ""
            if (title.isBlank() && text.isBlank()) return
            val app = try {
                packageManager.getApplicationLabel(
                    packageManager.getApplicationInfo(sbn.packageName, 0))
                    .toString()
            } catch (e: Exception) { sbn.packageName }
            NotifLog.add(this, app, title, text)
            if (NotifLog.isUrgent(title, text)) {
                Notify.show(this, 7201, "🚨 Ahem notification — $app",
                    title + if (text.isNotBlank()) "\n$text" else "")
                Voice.speak(this, "Ahem notification aayi hai, $app se. " +
                    title, force = false)
            }
        } catch (e: Exception) { }
    }
}

/** Home screen widget: mic, Call Mode toggle, reminder count. */
class MaharWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager,
                          ids: IntArray) {
        for (id in ids) updateOne(context, manager, id)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_CALL_TOGGLE -> {
                if (FeatureToggles.isOn(context, "call_mode")) {
                    CallMode.setEnabled(context, !CallMode.enabled(context))
                }
                updateAll(context)
            }
            ACTION_LIVE_STOP -> {
                // Widget se aik tap band; refresh fail ho to bhi
                // session band hona nahi rukta
                try { LiveSessionService.stop(context) }
                catch (e: Exception) { }
                updateAll(context)
            }
        }
    }

    companion object {
        const val ACTION_CALL_TOGGLE = "os.mahar.ai.WIDGET_CALL_TOGGLE"
        const val ACTION_LIVE_STOP = "os.mahar.ai.WIDGET_LIVE_STOP"

        fun updateAll(ctx: Context) {
            try {
                val manager = AppWidgetManager.getInstance(ctx)
                val ids = manager.getAppWidgetIds(
                    ComponentName(ctx, MaharWidget::class.java))
                for (id in ids) updateOne(ctx, manager, id)
            } catch (e: Exception) { }
        }

        private fun updateOne(ctx: Context, manager: AppWidgetManager,
                              id: Int) {
            val views = RemoteViews(ctx.packageName, R.layout.widget_mahar)
            val callOn = CallMode.enabled(ctx)
            val reminders = Reminders.pendingCount(ctx)
            views.setTextViewText(R.id.widget_call,
                if (callOn) "📞 Call: ON" else "📞 Call: OFF")
            views.setTextViewText(R.id.widget_reminders,
                if (reminders > 0) "⏰ $reminders reminder"
                else "⏰ Koi reminder nahi")
            val openApp = PendingIntent.getActivity(ctx, 7301,
                Intent(ctx, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(R.id.widget_mic, openApp)
            views.setOnClickPendingIntent(R.id.widget_root, openApp)
            val toggle = PendingIntent.getBroadcast(ctx, 7302,
                Intent(ctx, MaharWidget::class.java)
                    .setAction(ACTION_CALL_TOGGLE),
                PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(R.id.widget_call, toggle)
            // 🔴 Live Session: live ho to countdown + tap band, warna
            // tap = app khol kar session shuru (mic permission ke liye)
            val live = LiveSessionStatus.snapshot()
            if (LiveSession.isActive(live.state)) {
                views.setTextViewText(R.id.widget_live,
                    if (live.state == LiveState.PAUSED_SENSITIVE)
                        "🔒 LIVE ruka hua — band karo"
                    else "🔴 LIVE " +
                        LiveSession.formatClock(live.remainingMs) +
                        " — band karo")
                val stopLive = PendingIntent.getBroadcast(ctx, 7303,
                    Intent(ctx, MaharWidget::class.java)
                        .setAction(ACTION_LIVE_STOP),
                    PendingIntent.FLAG_UPDATE_CURRENT or
                        PendingIntent.FLAG_IMMUTABLE)
                views.setOnClickPendingIntent(R.id.widget_live, stopLive)
            } else {
                views.setTextViewText(R.id.widget_live, "🔴 Live shuru")
                val startLive = PendingIntent.getActivity(ctx, 7304,
                    Intent(ctx, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .putExtra("live_start", true),
                    PendingIntent.FLAG_UPDATE_CURRENT or
                        PendingIntent.FLAG_IMMUTABLE)
                views.setOnClickPendingIntent(R.id.widget_live, startLive)
            }
            manager.updateAppWidget(id, views)
        }
    }
}

/**
 * Backup/restore: chats + memory + settings + reminders + expenses.
 * API keys KABHI plain nahi jatin — ya shamil hi nahi, ya user ke
 * password se AES-GCM encrypted.
 */
object Backup {

    fun exportJson(ctx: Context, password: String?): String {
        val root = JSONObject()
        root.put("app", "Mahar AI")
        root.put("version", 2)
        root.put("time", System.currentTimeMillis())
        val chats = JSONArray()
        for (chat in Prefs.loadChats(ctx)) {
            val msgs = JSONArray()
            for (m in chat.msgs) msgs.put(JSONObject().put("role", m.role)
                .put("text", m.text).put("time", m.ts))
            chats.put(JSONObject().put("title", chat.title)
                .put("msgs", msgs))
        }
        root.put("chats", chats)
        root.put("memories", JSONArray(Prefs.memories(ctx)))
        // Seekhi hui baatein + tareeqay bhi backup me — update/restore par na khoyen
        root.put("lessons", JSONArray(Lessons.lessons(ctx)))
        val learnedArr = JSONArray()
        for (l in Lessons.learned(ctx))
            learnedArr.put(Lessons.learnedToJson(l))
        root.put("learned", learnedArr)
        // Aik Baar Seekho skills bhi backup me (PC format, merge-safe)
        try {
            root.put("learned_skills",
                JSONObject(Seekho.exportJson(ctx)).optJSONArray("skills"))
        } catch (e: Exception) { }
        root.put("user_name", Prefs.userName(ctx))
        val reminders = JSONArray()
        for (r in Reminders.all(ctx)) reminders.put(JSONObject()
            .put("text", r.text).put("time", r.time)
            .put("repeat", r.repeat))
        root.put("reminders", reminders)
        val expenses = JSONArray()
        for (e in Expenses.all(ctx)) expenses.put(JSONObject()
            .put("amount", e.amount).put("cat", e.category)
            .put("note", e.note).put("time", e.time))
        root.put("expenses", expenses)
        if (!password.isNullOrBlank()) {
            val keys = JSONObject()
            for (provider in Prefs.PROVIDERS) {
                val key = Prefs.apiKey(ctx, provider)
                if (key.isNotBlank()) keys.put(provider, key)
            }
            root.put("keys_encrypted", encrypt(keys.toString(), password))
        }
        return root.toString(2)
    }

    /**
     * PC se seekha hua mobile me: mahar-learned-skills/1 ya PC backup
     * (mahar-ai-backup/1) — MERGE hota hai, purana kuch delete nahi.
     */
    fun importPc(ctx: Context, root: JSONObject): String? {
        val format = root.optString("format")
        val skillsArr = when {
            format == "mahar-learned-skills/1" -> root.optJSONArray("skills")
            format == "mahar-ai-backup/1" ->
                root.optJSONArray("learned_skills")
            root.has("skills") && root.has("memory") ->
                root.optJSONArray("skills") // training backup shakl
            else -> null
        }
        if (skillsArr == null && format != "mahar-ai-backup/1" &&
            !root.has("memory")) return null
        var skillMsg = ""
        if (skillsArr != null) {
            val wrapped = JSONObject()
                .put("format", "mahar-learned-skills/1")
                .put("skills", skillsArr)
            skillMsg = Seekho.importJson(ctx, wrapped.toString()).message
        }
        // PC memory: lessons + pasand/rules merge (delete kabhi nahi)
        var lessonCount = 0
        val mem = root.optJSONObject("memory")
        if (mem != null) {
            val lessonsIn = mutableListOf<String>()
            val la = mem.optJSONArray("lessons")
            if (la != null) for (i in 0 until la.length()) {
                val l = Seekho.scrub(la.optString(i)).trim()
                if (l.isNotBlank()) lessonsIn.add(l)
            }
            if (lessonsIn.isNotEmpty()) {
                Lessons.importMerge(ctx, lessonsIn, emptyList())
                lessonCount = lessonsIn.size
            }
            for (section in listOf("preferences", "confirmation_rules")) {
                val obj = mem.optJSONObject(section) ?: continue
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = Seekho.scrub(obj.optString(k)).trim()
                    if (v.isNotBlank()) Prefs.addMemory(ctx,
                        if (section == "confirmation_rules")
                            "Rule ($k): $v" else "Pasand ($k): $v")
                }
            }
        }
        // PC chats bhi merge (id se duplicate nahi)
        var chatCount = 0
        val chatsArr = root.optJSONArray("chats")
        if (chatsArr != null) {
            val chats = Prefs.loadChats(ctx)
            val have = chats.map { it.id }.toSet()
            for (i in 0 until chatsArr.length()) {
                val co = chatsArr.optJSONObject(i) ?: continue
                val cid = co.optString("id")
                if (cid.isNotBlank() && cid in have) continue
                val msgs = mutableListOf<Prefs.Msg>()
                val ma = co.optJSONArray("msgs")
                    ?: co.optJSONArray("messages")
                if (ma != null) for (j in 0 until ma.length()) {
                    val mo = ma.optJSONObject(j) ?: continue
                    msgs.add(Prefs.Msg(mo.optString("role"),
                        mo.optString("text"), mo.optLong("time")))
                }
                if (msgs.isNotEmpty()) {
                    chats.add(Prefs.Chat(
                        cid.ifBlank {
                            System.currentTimeMillis().toString() + "_pc" + i },
                        co.optString("title", "PC chat"), msgs,
                        System.currentTimeMillis()))
                    chatCount++
                }
            }
            if (chatCount > 0) Prefs.saveChats(ctx, chats)
        }
        return "PC se seekha hua mobile me aa gaya ✅ " +
            listOf(skillMsg,
                if (lessonCount > 0) "$lessonCount lessons merge huay" else "",
                if (chatCount > 0) "$chatCount chats aayin" else "")
                .filter { it.isNotBlank() }.joinToString(" · ") +
            ". Purana kuch delete nahi hua."
    }

    fun importJson(ctx: Context, raw: String, password: String?): String {
        val root = JSONObject(raw)
        // PC formats pehle (skills/lessons backup)
        importPc(ctx, root)?.let { return it }
        if (root.optString("app") != "Mahar AI")
            return "Ye Mahar AI ki backup file nahi lagti."
        var chatCount = 0
        val chatsArr = root.optJSONArray("chats")
        if (chatsArr != null) {
            val chats = Prefs.loadChats(ctx)
            for (i in 0 until chatsArr.length()) {
                val co = chatsArr.optJSONObject(i) ?: continue
                val msgs = mutableListOf<Prefs.Msg>()
                val ma = co.optJSONArray("msgs")
                if (ma != null) for (j in 0 until ma.length()) {
                    val mo = ma.optJSONObject(j) ?: continue
                    msgs.add(Prefs.Msg(mo.optString("role"),
                        mo.optString("text"), mo.optLong("time")))
                }
                chats.add(Prefs.Chat(
                    System.currentTimeMillis().toString() + "_" + i,
                    co.optString("title", "Chat"), msgs,
                    System.currentTimeMillis()))
                chatCount++
            }
            Prefs.saveChats(ctx, chats)
        }
        val memArr = root.optJSONArray("memories")
        if (memArr != null) {
            val memories = Prefs.memories(ctx)
            for (i in 0 until memArr.length()) {
                val m = memArr.optString(i)
                if (m.isNotBlank() && m !in memories) memories.add(m)
            }
            Prefs.saveMemories(ctx, memories)
        }
        val lessonsArr = root.optJSONArray("lessons")
        val learnedArr = root.optJSONArray("learned")
        if (lessonsArr != null || learnedArr != null) {
            val lessonsIn = mutableListOf<String>()
            if (lessonsArr != null) for (i in 0 until lessonsArr.length())
                lessonsIn.add(lessonsArr.optString(i))
            val learnedIn = mutableListOf<Lessons.Learned>()
            if (learnedArr != null) for (i in 0 until learnedArr.length()) {
                val o = learnedArr.optJSONObject(i) ?: continue
                // Purana backup (sirf k/c/s/ts) bhi chal jata hai
                learnedIn.add(Lessons.learnedFromJson(o))
            }
            Lessons.importMerge(ctx, lessonsIn, learnedIn)
        }
        // Seekhi skills (Aik Baar Seekho) merge — purani rehti hain
        root.optJSONArray("learned_skills")?.let { arr ->
            try {
                Seekho.importJson(ctx, JSONObject()
                    .put("format", "mahar-learned-skills/1")
                    .put("skills", arr).toString())
            } catch (e: Exception) { }
        }
        root.optString("user_name").takeIf { it.isNotBlank() }
            ?.let { Prefs.setUserName(ctx, it) }
        val remArr = root.optJSONArray("reminders")
        if (remArr != null) for (i in 0 until remArr.length()) {
            val o = remArr.optJSONObject(i) ?: continue
            if (o.optLong("time") > System.currentTimeMillis()) {
                Reminders.add(ctx, o.optString("text"), o.optLong("time"),
                    o.optString("repeat", "none"))
            }
        }
        val expArr = root.optJSONArray("expenses")
        if (expArr != null) for (i in 0 until expArr.length()) {
            val o = expArr.optJSONObject(i) ?: continue
            Expenses.add(ctx, o.optInt("amount"),
                o.optString("cat", "Deegar"), o.optString("note"))
        }
        var keysNote = ""
        val encrypted = root.optString("keys_encrypted")
        if (encrypted.isNotBlank()) {
            if (password.isNullOrBlank()) {
                keysNote = " API keys encrypted hain — password do ge to " +
                    "wo bhi wapas aa jayengi."
            } else {
                try {
                    val keys = JSONObject(decrypt(encrypted, password))
                    for (provider in Prefs.PROVIDERS) {
                        val key = keys.optString(provider)
                        if (key.isNotBlank()) Prefs.setApiKey(ctx, provider, key)
                    }
                    keysNote = " API keys bhi restore ho gayin 🔑"
                } catch (e: Exception) {
                    keysNote = " Password ghalat lagta hai — keys restore " +
                        "nahi huin, baaki sab ho gaya."
                }
            }
        }
        return "Backup restore ho gaya ✅ $chatCount chats wapas aayin." +
            keysNote
    }

    private fun deriveKey(password: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, 120000, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
    }

    fun encrypt(plain: String, password: String): String {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(password, salt),
            GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return listOf(salt, iv, encrypted).joinToString(":") {
            Base64.encodeToString(it, Base64.NO_WRAP)
        }
    }

    fun decrypt(packed: String, password: String): String {
        val parts = packed.split(":")
        require(parts.size == 3) { "format" }
        val salt = Base64.decode(parts[0], Base64.NO_WRAP)
        val iv = Base64.decode(parts[1], Base64.NO_WRAP)
        val data = Base64.decode(parts[2], Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, deriveKey(password, salt),
            GCMParameterSpec(128, iv))
        return String(cipher.doFinal(data), Charsets.UTF_8)
    }
}
